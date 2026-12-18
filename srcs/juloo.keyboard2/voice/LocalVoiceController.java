package juloo.keyboard2.voice;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import juloo.keyboard2.R;

/** Owns local (whisper.cpp) voice capture, model lifetime, and the in-keyboard
    voice pane. All public methods and UI callbacks run on the main thread;
    AudioRecord and native inference run on background threads. */
public final class LocalVoiceController
{
  public interface Host
  {
    Context getContext();
    void showVoiceView(View view);
    void restoreKeyboardView();
    InputConnection getCurrentInputConnection();
    void insertVoiceText(String text);
    void openVoiceModels();
    void openAppSettings();
    void styleVoicePane(View pane);
    void applyVoiceBottomMargin(View pane);
  }

  private static final String TAG = "LocalVoice";
  private static final int SAMPLE_RATE = 16000;
  private static final int MAX_SAMPLES = SAMPLE_RATE * 60;
  private static final int INITIAL_SILENCE_SAMPLES = SAMPLE_RATE * 8;
  private static final int SILENCE_SAMPLES_AFTER_SPEECH = (SAMPLE_RATE * 7) / 2;
  private static final int MIN_TRANSCRIBE_SAMPLES = SAMPLE_RATE / 10;
  private static final float SPEECH_RMS_THRESHOLD = 0.015f;

  private final Host _host;
  private final Context _context;
  private final Handler _main = new Handler(Looper.getMainLooper());
  private final ExecutorService _worker;
  private final Object _worker_lock = new Object();

  // Worker-thread-only native model cache.
  private long _worker_handle = 0;
  private String _worker_model_id = null;

  private View _pane;
  private TextView _title;
  private TextView _status;
  private ProgressBar _progress;
  private Button _stop_button;
  private Button _cancel_button;
  private Button _action_button;
  private boolean _pane_visible = false;

  private long _next_session_id = 1;
  private Session _active_session = null;
  private String _configured_model_id = null;

  private final Runnable _progress_poller = new Runnable()
  {
    public void run()
    {
      Session session = _active_session;
      if (session == null || !session.transcribing)
        return;
      long handle = session.native_handle;
      int percent = 0;
      if (handle != 0)
      {
        try
        {
          percent = WhisperNative.progress(handle);
        }
        catch (LinkageError _e)
        {
          percent = 0;
        }
      }
      if (_active_session != session || !session.transcribing)
        return;
      if (_progress != null)
        _progress.setProgress(percent);
      if (_status != null)
        _status.setText("Transcribing... " + percent + "%");
      _main.postDelayed(this, 100);
    }
  };

  public LocalVoiceController(Host host)
  {
    _host = host;
    _context = host.getContext();
    _worker = Executors.newSingleThreadExecutor(new ThreadFactory() {
      public Thread newThread(Runnable r)
      {
        Thread t = new Thread(r, "WhisperWorker");
        t.setDaemon(true);
        return t;
      }
    });
  }

  private static final class Session
  {
    final long id;
    final String model_id;
    final String language;
    final AtomicBoolean cancelled = new AtomicBoolean(false);
    volatile long native_handle = 0;
    volatile RecorderThread recorder = null;
    volatile boolean listening = false;
    volatile boolean transcribing = false;

    Session(long id, String model_id, String language)
    {
      this.id = id;
      this.model_id = model_id;
      this.language = language;
    }
  }

  private static final class FloatBuffer
  {
    float[] data;
    int length;

    FloatBuffer(int initial_capacity)
    {
      data = new float[Math.max(1024, initial_capacity)];
    }

    void add(float value)
    {
      if (length == data.length)
      {
        int next = data.length + (data.length >> 1) + 1;
        if (next > MAX_SAMPLES)
          next = MAX_SAMPLES;
        if (next <= length)
          return;
        float[] grown = new float[next];
        System.arraycopy(data, 0, grown, 0, length);
        data = grown;
      }
      data[length++] = value;
    }

    float[] toArray()
    {
      float[] out = new float[length];
      System.arraycopy(data, 0, out, 0, length);
      return out;
    }
  }

  private final class RecorderThread extends Thread
  {
    final Session session;
    volatile boolean stop_requested = false;
    volatile AudioRecord audio_record = null;

    RecorderThread(Session session)
    {
      super("WhisperRecorder-" + session.id);
      this.session = session;
      setDaemon(true);
    }

    void requestStop()
    {
      stop_requested = true;
    }

    public void run()
    {
      AudioRecord record = null;
      boolean started = false;
      String error = null;
      boolean timed_out_no_speech = false;
      boolean speech_seen = false;
      FloatBuffer samples = new FloatBuffer(SAMPLE_RATE * 4);
      try
      {
        int min_buffer = AudioRecord.getMinBufferSize(SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min_buffer <= 0)
          throw new IOException("Microphone buffer is unavailable");
        int record_buffer = Math.max(min_buffer, SAMPLE_RATE * 2 / 5);

        try
        {
          record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
              SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT, record_buffer);
        }
        catch (IllegalArgumentException _e)
        {
          record = new AudioRecord(MediaRecorder.AudioSource.MIC,
              SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT, record_buffer);
        }
        if (record.getState() != AudioRecord.STATE_INITIALIZED)
          throw new IOException("Microphone could not be initialized");

        record.startRecording();
        started = true;
        audio_record = record;

        short[] read_buffer = new short[1600]; // 100 ms at 16 kHz
        long total = 0;
        long silence_samples = 0;
        while (!stop_requested && !session.cancelled.get())
        {
          int read = record.read(read_buffer, 0, read_buffer.length);
          if (read < 0)
          {
            if (!stop_requested && !session.cancelled.get())
              error = "Microphone read error";
            break;
          }
          if (read == 0)
            continue;

          double sum_sq = 0;
          for (int i = 0; i < read; i++)
          {
            float value = read_buffer[i] / 32768.0f;
            samples.add(value);
            sum_sq += value * value;
          }
          total += read;
          double rms = Math.sqrt(sum_sq / read);
          int level = (int) Math.min(100L, Math.round(rms * 1000.0));
          boolean voiced = rms >= SPEECH_RMS_THRESHOLD;

          if (voiced)
          {
            speech_seen = true;
            silence_samples = 0;
          }
          else if (speech_seen)
          {
            silence_samples += read;
          }

          final long elapsed = total;
          final int ui_level = level;
          post(new Runnable() {
            public void run()
            {
              update_listening_ui(session, elapsed, ui_level);
            }
          });

          if (stop_requested || session.cancelled.get())
            break;
          if (total >= MAX_SAMPLES)
            break;
          if (!speech_seen && total >= INITIAL_SILENCE_SAMPLES)
          {
            timed_out_no_speech = true;
            break;
          }
          if (speech_seen && silence_samples >= SILENCE_SAMPLES_AFTER_SPEECH)
            break;
        }
      }
      catch (SecurityException e)
      {
        if (!session.cancelled.get())
          error = "Microphone permission is required";
      }
      catch (Exception e)
      {
        if (!session.cancelled.get() && !stop_requested)
          error = e.getMessage() == null ? "Microphone error" : e.getMessage();
      }
      finally
      {
        if (record != null)
        {
          if (started)
          {
            try
            {
              record.stop();
            }
            catch (Exception _e)
            {
              // Ignore stop failures while releasing.
            }
          }
          try
          {
            record.release();
          }
          catch (Exception _e)
          {
            // Ignore release failures.
          }
        }
        audio_record = null;
        final float[] captured = samples.toArray();
        final String final_error = error;
        final boolean final_timed_out = timed_out_no_speech;
        final boolean final_cancelled = session.cancelled.get();
        post(new Runnable() {
          public void run()
          {
            on_recording_finished(session, captured, final_error,
                final_timed_out, final_cancelled);
          }
        });
      }
    }
  }

  public boolean is_active()
  {
    return _active_session != null;
  }

  public void start(SharedPreferences prefs)
  {
    if (!VoiceSettings.usesWhisper(prefs))
      return;
    if (_active_session != null)
      cancel_active();
    if (_pane_visible)
      restore_keyboard();

    if (!is_user_unlocked())
    {
      show_message("Local voice typing",
          "Unlock this device to use on-device voice typing.",
          "Close", null);
      return;
    }

    String model_id = VoiceSettings.modelId(prefs);
    _configured_model_id = model_id;
    WhisperModels.Model model = WhisperModels.find(model_id);
    if (model == null || !WhisperModelStore.isInstalled(_context, model_id))
    {
      show_no_model();
      return;
    }

    if (!has_mic_permission())
    {
      request_mic_permission();
      return;
    }

    String language = normalize_language(VoiceSettings.language(prefs),
        model.englishOnly);
    Session session = new Session(_next_session_id++, model_id, language);
    _active_session = session;
    show_pane();
    show_loading(session);
    load_model_and_start_recording(session);
  }

  public void cancel()
  {
    cancel_active();
    if (_pane_visible)
      restore_keyboard();
  }

  public void on_prefs_changed(SharedPreferences prefs)
  {
    String engine = VoiceSettings.engine(prefs);
    String model_id = VoiceSettings.modelId(prefs);
    if (_active_session != null)
      cancel_active();
    if (_pane_visible)
      restore_keyboard();
    if (!VoiceSettings.ENGINE_WHISPER.equals(engine)
        || !model_id.equals(_configured_model_id))
    {
      _configured_model_id = model_id;
      unload_model_async();
    }
  }

  public void on_destroy()
  {
    cancel_active();
    unload_model_async();
    try
    {
      _worker.shutdown();
    }
    catch (RuntimeException _e)
    {
      // Ignore shutdown races.
    }
  }

  private boolean is_user_unlocked()
  {
    if (Build.VERSION.SDK_INT < 24)
      return true;
    try
    {
      UserManager um = (UserManager) _context.getSystemService(
          Context.USER_SERVICE);
      return um == null || um.isUserUnlocked();
    }
    catch (RuntimeException _e)
    {
      return false;
    }
  }

  private boolean has_mic_permission()
  {
    if (Build.VERSION.SDK_INT < 23)
      return true;
    return _context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED;
  }

  private void request_mic_permission()
  {
    try
    {
      Intent intent = new Intent(_context, VoicePermissionActivity.class);
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
          | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
      _context.startActivity(intent);
    }
    catch (Exception _e)
    {
      show_message("Microphone permission required",
          "Allow microphone access in Android settings to use voice typing.",
          "Open settings", new Runnable() {
            public void run()
            {
              _host.openAppSettings();
            }
          });
    }
  }

  private void load_model_and_start_recording(final Session session)
  {
    submit_worker(new Runnable() {
      public void run()
      {
        String error = null;
        long handle = 0;
        try
        {
          if (_worker_handle != 0 && session.model_id.equals(_worker_model_id))
          {
            handle = _worker_handle;
          }
          else
          {
            release_worker_model();
            File model_file = WhisperModelStore.file(_context, session.model_id);
            if (!model_file.isFile())
              throw new IOException("Language pack file is missing");
            handle = WhisperNative.init(model_file.getAbsolutePath(),
                preferred_threads());
            if (handle == 0)
              throw new IOException("Could not load language pack");
            _worker_handle = handle;
            _worker_model_id = session.model_id;
          }
        }
        catch (LinkageError e)
        {
          error = "On-device voice is not available on this device";
        }
        catch (Exception e)
        {
          error = e.getMessage() == null ? "Could not load language pack"
              : e.getMessage();
        }
        final long loaded_handle = handle;
        final String load_error = error;
        post(new Runnable() {
          public void run()
          {
            on_model_ready(session, loaded_handle, load_error);
          }
        });
      }
    });
  }

  private void on_model_ready(final Session session, final long handle,
      final String error)
  {
    if (_active_session != session || session.cancelled.get())
      return;
    if (error != null)
    {
      _active_session = null;
      show_message("On-device voice unavailable", error, "Close", null);
      return;
    }
    session.native_handle = handle;
    start_recording(session);
  }

  private void start_recording(final Session session)
  {
    if (_active_session != session || session.cancelled.get())
      return;
    show_listening(session);
    RecorderThread recorder = new RecorderThread(session);
    session.recorder = recorder;
    session.listening = true;
    recorder.start();
  }

  private void on_recording_finished(final Session session,
      final float[] samples, final String error, final boolean timed_out,
      final boolean cancelled)
  {
    if (_active_session != session || session.cancelled.get())
      return;
    session.listening = false;
    session.recorder = null;
    if (cancelled)
      return;
    if (error != null)
    {
      _active_session = null;
      show_message("Voice typing error", error, "Close", null);
      return;
    }
    if (timed_out || samples == null || samples.length < MIN_TRANSCRIBE_SAMPLES)
    {
      _active_session = null;
      show_message("No speech detected",
          "Try again and speak after the listening prompt.",
          "Close", null);
      return;
    }
    start_transcription(session, samples);
  }

  private void start_transcription(final Session session,
      final float[] samples)
  {
    session.transcribing = true;
    show_transcribing(session);
    _main.removeCallbacks(_progress_poller);
    _main.postDelayed(_progress_poller, 100);

    submit_worker(new Runnable() {
      public void run()
      {
        String text = "";
        String error = null;
        int result = 0;
        try
        {
          long handle = session.native_handle;
          if (handle == 0)
            throw new IOException("Language pack is not loaded");
          result = WhisperNative.transcribe(handle, samples, session.language,
              false, false);
          if (result == 0)
          {
            int count = WhisperNative.segmentCount(handle);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < count; i++)
            {
              String segment = WhisperNative.segmentText(handle, i);
              if (segment != null)
                sb.append(segment);
            }
            text = sb.toString().trim();
            if (text.length() == 0)
              error = "__EMPTY__";
          }
          else if (result == -4)
          {
            // Cancelled.
          }
          else if (result == -5)
          {
            error = "The recording was too short.";
          }
          else
          {
            error = "Transcription failed.";
          }
        }
        catch (LinkageError e)
        {
          error = "On-device voice is not available on this device";
        }
        catch (Exception e)
        {
          error = e.getMessage() == null ? "Transcription failed."
              : e.getMessage();
        }
        final String final_text = text;
        final String final_error = error;
        final int final_result = result;
        post(new Runnable() {
          public void run()
          {
            on_transcription_finished(session, final_text, final_error,
                final_result);
          }
        });
      }
    });
  }

  private void on_transcription_finished(final Session session,
      final String text, final String error, final int result)
  {
    session.transcribing = false;
    _main.removeCallbacks(_progress_poller);
    if (_active_session != session || session.cancelled.get())
      return;
    if (result == -4)
      return;
    if ("__EMPTY__".equals(error))
    {
      _active_session = null;
      show_message("No speech recognized",
          "Try speaking again or close this panel.",
          "Close", null);
      return;
    }
    if (error != null)
    {
      _active_session = null;
      show_message("Voice typing error", error, "Close", null);
      return;
    }
    String trimmed = text == null ? "" : text.trim();
    if (trimmed.length() == 0)
    {
      _active_session = null;
      show_message("No speech recognized",
          "Try speaking again or close this panel.",
          "Close", null);
      return;
    }
    InputConnection connection = _host.getCurrentInputConnection();
    if (connection == null)
    {
      _active_session = null;
      show_message("Voice typing error",
          "The text field is no longer active.", "Close", null);
      return;
    }
    _active_session = null;
    _host.insertVoiceText(trimmed);
    restore_keyboard();
  }

  private void cancel_active()
  {
    Session session = _active_session;
    if (session == null)
      return;
    _active_session = null;
    session.cancelled.set(true);
    if (session.recorder != null)
      session.recorder.requestStop();
    long handle = session.native_handle;
    if (handle != 0)
    {
      try
      {
        WhisperNative.cancel(handle);
      }
      catch (LinkageError _e)
      {
        // Nothing to cancel if native code is unavailable.
      }
    }
    _main.removeCallbacks(_progress_poller);
  }

  private void unload_model_async()
  {
    submit_worker(new Runnable() {
      public void run()
      {
        release_worker_model();
      }
    });
  }

  private void release_worker_model()
  {
    if (_worker_handle == 0)
      return;
    try
    {
      WhisperNative.free(_worker_handle);
    }
    catch (LinkageError _e)
    {
      // The library may never have loaded.
    }
    _worker_handle = 0;
    _worker_model_id = null;
  }

  private void submit_worker(Runnable runnable)
  {
    try
    {
      _worker.execute(runnable);
    }
    catch (RejectedExecutionException _e)
    {
      // Controller is being destroyed.
    }
  }

  private static int preferred_threads()
  {
    int cores = Runtime.getRuntime().availableProcessors();
    if (cores <= 2)
      return 1;
    return Math.min(4, cores - 1);
  }

  private static String normalize_language(String language,
      boolean english_only)
  {
    if (english_only)
      return "en";
    if (language == null)
      return null;
    String value = language.trim().toLowerCase(Locale.ROOT);
    if (value.length() == 0 || "auto".equals(value))
      return null;
    int sep = value.indexOf('-');
    int us = value.indexOf('_');
    if (us >= 0 && (sep < 0 || us < sep))
      sep = us;
    if (sep > 0)
      value = value.substring(0, sep);
    if ("iw".equals(value))
      return "he";
    if ("in".equals(value))
      return "id";
    if ("ji".equals(value))
      return "yi";
    if ("fil".equals(value))
      return "tl";
    return value;
  }

  private void post(Runnable runnable)
  {
    _main.post(runnable);
  }

  private void ensure_pane()
  {
    if (_pane != null)
      return;
    _pane = View.inflate(_context, R.layout.voice_pane, null);
    _title = (TextView) _pane.findViewById(R.id.voice_title);
    _status = (TextView) _pane.findViewById(R.id.voice_status);
    _progress = (ProgressBar) _pane.findViewById(R.id.voice_progress);
    _stop_button = (Button) _pane.findViewById(R.id.voice_stop_button);
    _cancel_button = (Button) _pane.findViewById(R.id.voice_cancel_button);
    _action_button = (Button) _pane.findViewById(R.id.voice_action_button);
    if (_stop_button != null)
    {
      _stop_button.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v)
        {
          stop_recording();
        }
      });
    }
    if (_cancel_button != null)
    {
      _cancel_button.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v)
        {
          cancel();
        }
      });
    }
  }

  private void show_pane()
  {
    ensure_pane();
    if (_pane == null)
      return;
    _host.styleVoicePane(_pane);
    _host.applyVoiceBottomMargin(_pane);
    if (_pane_visible)
      return;
    _pane_visible = true;
    _host.showVoiceView(_pane);
  }

  private void restore_keyboard()
  {
    if (!_pane_visible)
      return;
    _pane_visible = false;
    _host.restoreKeyboardView();
  }

  private void show_no_model()
  {
    show_message("Local voice typing",
        "No language pack installed. Download one to use on-device voice typing.",
        "Download language packs", new Runnable() {
          public void run()
          {
            restore_keyboard();
            _host.openVoiceModels();
          }
        });
  }

  private void show_message(String title, String status, String action_label,
      final Runnable action)
  {
    show_pane();
    if (_title != null)
      _title.setText(title);
    if (_status != null)
      _status.setText(status);
    if (_progress != null)
      _progress.setVisibility(View.GONE);
    if (_stop_button != null)
      _stop_button.setVisibility(View.GONE);
    if (_cancel_button != null)
      _cancel_button.setVisibility(View.GONE);
    if (_action_button != null)
    {
      _action_button.setVisibility(View.VISIBLE);
      _action_button.setText(action_label == null ? "Close" : action_label);
      _action_button.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v)
        {
          if (action != null)
            action.run();
          else
            cancel();
        }
      });
    }
  }

  private void show_loading(final Session session)
  {
    show_pane();
    if (_title != null)
      _title.setText("Loading language pack...");
    if (_status != null)
      _status.setText("Preparing on-device speech engine");
    if (_progress != null)
    {
      _progress.setVisibility(View.GONE);
      _progress.setProgress(0);
    }
    if (_stop_button != null)
      _stop_button.setVisibility(View.GONE);
    if (_cancel_button != null)
      _cancel_button.setVisibility(View.VISIBLE);
    if (_action_button != null)
      _action_button.setVisibility(View.GONE);
  }

  private void show_listening(final Session session)
  {
    show_pane();
    if (_title != null)
      _title.setText("Listening...");
    if (_status != null)
      _status.setText("Speak now");
    if (_progress != null)
    {
      _progress.setVisibility(View.VISIBLE);
      _progress.setProgress(0);
    }
    if (_stop_button != null)
    {
      _stop_button.setVisibility(View.VISIBLE);
      _stop_button.setEnabled(true);
    }
    if (_cancel_button != null)
      _cancel_button.setVisibility(View.VISIBLE);
    if (_action_button != null)
      _action_button.setVisibility(View.GONE);
  }

  private void update_listening_ui(Session session, long elapsed_samples,
      int level)
  {
    if (_active_session != session || session.cancelled.get()
        || !session.listening)
      return;
    if (_title != null)
      _title.setText("Listening...");
    if (_status != null)
    {
      long seconds = elapsed_samples / SAMPLE_RATE;
      _status.setText(String.format(Locale.US, "%d:%02d  -  Level %d%%",
          seconds / 60, seconds % 60, level));
    }
    if (_progress != null)
    {
      _progress.setVisibility(View.VISIBLE);
      _progress.setProgress(level);
    }
  }

  private void show_transcribing(final Session session)
  {
    if (_title != null)
      _title.setText("Transcribing...");
    if (_status != null)
      _status.setText("Working on-device");
    if (_progress != null)
    {
      _progress.setVisibility(View.VISIBLE);
      _progress.setProgress(0);
    }
    if (_stop_button != null)
      _stop_button.setVisibility(View.GONE);
    if (_cancel_button != null)
      _cancel_button.setVisibility(View.VISIBLE);
    if (_action_button != null)
      _action_button.setVisibility(View.GONE);
  }

  private void stop_recording()
  {
    Session session = _active_session;
    if (session == null || !session.listening)
      return;
    if (_stop_button != null)
      _stop_button.setEnabled(false);
    if (_status != null)
      _status.setText("Finishing recording...");
    RecorderThread recorder = session.recorder;
    if (recorder != null)
      recorder.requestStop();
  }
}
