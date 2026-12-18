package juloo.keyboard2.voice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Background downloader for whisper model packs. Models are streamed to a
    private `.part` file, verified with SHA-256, and atomically installed. One
    download per model id may run at a time. The singleton survives activity
    recreation; no downloads are started automatically. */
public final class WhisperModelDownloader
{
  public interface Listener
  {
    void on_whisper_download_progress(String modelId, int percent);
    void on_whisper_download_finished(String modelId, boolean success,
        String message);
  }

  private static final long MIN_FREE_BYTES_MARGIN = 16L * 1024L * 1024L;
  private static final int BUFFER_SIZE = 64 * 1024;

  private static final WhisperModelDownloader INSTANCE =
    new WhisperModelDownloader();

  private final Object _lock = new Object();
  private final List<Listener> _listeners = new ArrayList<Listener>();
  private final Map<String, DownloadTask> _tasks =
    new HashMap<String, DownloadTask>();
  private final Map<String, Integer> _progress = new HashMap<String, Integer>();
  private final Handler _main_handler = new Handler(Looper.getMainLooper());

  private WhisperModelDownloader() {}

  public static WhisperModelDownloader get()
  {
    return INSTANCE;
  }

  public void add_listener(Listener listener)
  {
    if (listener == null)
      return;
    List<String> active = new ArrayList<String>();
    Map<String, Integer> progress = new HashMap<String, Integer>();
    synchronized (_lock)
    {
      if (!_listeners.contains(listener))
        _listeners.add(listener);
      for (String id : _tasks.keySet())
      {
        active.add(id);
        progress.put(id, _progress.containsKey(id) ? _progress.get(id) : 0);
      }
    }
    for (String id : active)
    {
      final Listener l = listener;
      final String model_id = id;
      final int percent = progress.get(id);
      _main_handler.post(new Runnable() {
        public void run()
        {
          try
          {
            l.on_whisper_download_progress(model_id, percent);
          }
          catch (RuntimeException _e)
          {
            // A dead UI listener must not break the downloader.
          }
        }
      });
    }
  }

  public void remove_listener(Listener listener)
  {
    if (listener == null)
      return;
    synchronized (_lock)
    {
      _listeners.remove(listener);
    }
  }

  public boolean is_downloading(String modelId)
  {
    if (modelId == null)
      return false;
    synchronized (_lock)
    {
      return _tasks.containsKey(modelId);
    }
  }

  public int progress(String modelId)
  {
    if (modelId == null)
      return 0;
    synchronized (_lock)
    {
      Integer value = _progress.get(modelId);
      return value == null ? 0 : value.intValue();
    }
  }

  public void download(Context context, String modelId)
  {
    if (context == null || modelId == null)
      return;
    final Context app = context.getApplicationContext();
    final WhisperModels.Model model = WhisperModels.find(modelId);
    if (model == null)
    {
      notify_finished(modelId, false, "Unknown model");
      return;
    }
    if (WhisperModelStore.isInstalled(app, modelId))
    {
      notify_finished(modelId, true, null);
      return;
    }

    DownloadTask task = new DownloadTask(app, model);
    synchronized (_lock)
    {
      if (_tasks.containsKey(modelId))
        return;
      _tasks.put(modelId, task);
      _progress.put(modelId, 0);
    }
    Thread thread = new Thread(task, "WhisperModelDownloader-" + modelId);
    thread.setDaemon(true);
    thread.start();
  }

  public void cancel(String modelId)
  {
    if (modelId == null)
      return;
    DownloadTask task;
    synchronized (_lock)
    {
      task = _tasks.get(modelId);
    }
    if (task != null)
    {
      task.cancelled.set(true);
      HttpURLConnection connection = task.connection;
      if (connection != null)
      {
        try
        {
          connection.disconnect();
        }
        catch (RuntimeException _e)
        {
          // Best effort; the worker will also see the cancelled flag.
        }
      }
    }
  }

  private void update_progress(final String modelId, final int percent)
  {
    synchronized (_lock)
    {
      _progress.put(modelId, percent);
    }
    notify_progress(modelId, percent);
  }

  private void notify_progress(final String modelId, final int percent)
  {
    final List<Listener> listeners = listeners_snapshot();
    if (listeners.isEmpty())
      return;
    _main_handler.post(new Runnable() {
      public void run()
      {
        for (Listener l : listeners)
        {
          try
          {
            l.on_whisper_download_progress(modelId, percent);
          }
          catch (RuntimeException _e)
          {
            // Ignore a listener that went away.
          }
        }
      }
    });
  }

  private void notify_finished(final String modelId, final boolean success,
      final String message)
  {
    final List<Listener> listeners = listeners_snapshot();
    _main_handler.post(new Runnable() {
      public void run()
      {
        for (Listener l : listeners)
        {
          try
          {
            l.on_whisper_download_finished(modelId, success, message);
          }
          catch (RuntimeException _e)
          {
            // Ignore a listener that went away.
          }
        }
      }
    });
  }

  private List<Listener> listeners_snapshot()
  {
    synchronized (_lock)
    {
      return new ArrayList<Listener>(_listeners);
    }
  }

  private void finish_task(String modelId, boolean success, String message)
  {
    synchronized (_lock)
    {
      _tasks.remove(modelId);
      _progress.remove(modelId);
    }
    notify_finished(modelId, success, message);
  }

  private static final class CancelledException extends IOException
  {
    CancelledException()
    {
      super("Cancelled");
    }
  }

  private final class DownloadTask implements Runnable
  {
    final Context app;
    final WhisperModels.Model model;
    final AtomicBoolean cancelled = new AtomicBoolean(false);
    volatile HttpURLConnection connection;

    DownloadTask(Context app, WhisperModels.Model model)
    {
      this.app = app;
      this.model = model;
    }

    public void run()
    {
      File dir = WhisperModelStore.directory(app);
      File final_file = WhisperModelStore.file(app, model.id);
      File part = new File(dir, model.id + ".part");
      boolean success = false;
      String message = null;
      InputStream input = null;
      FileOutputStream output = null;

      try
      {
        if (cancelled.get())
          throw new CancelledException();
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory())
          throw new IOException("Could not create model directory");

        StatFs stat = new StatFs(dir.getAbsolutePath());
        long available = stat.getAvailableBytes();
        if (available < model.sizeBytes + MIN_FREE_BYTES_MARGIN)
          throw new IOException("Not enough free storage for this language pack");

        if (part.exists() && !part.delete())
          throw new IOException("Could not clear temporary model file");

        URL url = new URL(model.url);
        HttpURLConnection con = (HttpURLConnection) url.openConnection();
        connection = con;
        con.setConnectTimeout(15000);
        con.setReadTimeout(60000);
        con.setInstanceFollowRedirects(true);
        con.setRequestProperty("Accept-Encoding", "identity");
        con.setRequestProperty("User-Agent", "UnexpectedKeyboardPlus/1.1");

        int code = con.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK)
          throw new IOException("Server returned HTTP " + code);
        if (cancelled.get())
          throw new CancelledException();

        long contentLength = -1;
        String contentLengthHeader = con.getHeaderField("Content-Length");
        if (contentLengthHeader != null)
        {
          try
          {
            contentLength = Long.parseLong(contentLengthHeader.trim());
          }
          catch (NumberFormatException _e)
          {
            contentLength = -1;
          }
        }
        if (contentLength < 0 && con.getContentLength() >= 0)
          contentLength = con.getContentLength();
        if (contentLength >= 0 && contentLength != model.sizeBytes)
          throw new IOException("Unexpected model file size from server");

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        input = con.getInputStream();
        output = new FileOutputStream(part);
        byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0;
        int lastPercent = -1;
        while (true)
        {
          if (cancelled.get())
            throw new CancelledException();
          int read = input.read(buffer);
          if (read < 0)
            break;
          if (read == 0)
            continue;
          output.write(buffer, 0, read);
          digest.update(buffer, 0, read);
          total += read;
          if (total > model.sizeBytes)
            throw new IOException("Downloaded file is larger than expected");
          int percent = (int) Math.min(100L, (total * 100L) / model.sizeBytes);
          if (percent != lastPercent)
          {
            lastPercent = percent;
            update_progress(model.id, percent);
          }
        }
        output.flush();
        output.close();
        output = null;
        input.close();
        input = null;

        if (cancelled.get())
          throw new CancelledException();
        if (total != model.sizeBytes)
          throw new IOException("Download incomplete (" + total + " of "
              + model.sizeBytes + " bytes)");

        String got = hex(digest.digest());
        if (!got.equalsIgnoreCase(model.sha256))
          throw new IOException("Model checksum mismatch");
        if (cancelled.get())
          throw new CancelledException();

        if (final_file.exists() && !final_file.delete())
          throw new IOException("Could not replace existing model file");
        if (!part.renameTo(final_file))
          throw new IOException("Could not install model file");

        update_progress(model.id, 100);
        success = true;
      }
      catch (CancelledException e)
      {
        message = "Cancelled";
      }
      catch (Exception e)
      {
        if (cancelled.get())
          message = "Cancelled";
        else
          message = e.getMessage() == null ? "Download failed" : e.getMessage();
      }
      finally
      {
        if (output != null)
        {
          try
          {
            output.close();
          }
          catch (IOException _e)
          {
            // Ignore close failures; temp file is removed below.
          }
        }
        if (input != null)
        {
          try
          {
            input.close();
          }
          catch (IOException _e)
          {
            // Ignore close failures.
          }
        }
        if (connection != null)
        {
          try
          {
            connection.disconnect();
          }
          catch (RuntimeException _e)
          {
            // Ignore disconnect failures.
          }
        }
        if (!success)
        {
          //noinspection ResultOfMethodCallIgnored
          part.delete();
        }
        finish_task(model.id, success, success ? null : message);
      }
    }
  }

  private static String hex(byte[] bytes)
  {
    char[] digits = "0123456789abcdef".toCharArray();
    char[] out = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++)
    {
      int v = bytes[i] & 0xFF;
      out[i * 2] = digits[v >>> 4];
      out[i * 2 + 1] = digits[v & 0x0F];
    }
    return new String(out);
  }
}
