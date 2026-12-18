package juloo.keyboard2;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import juloo.keyboard2.voice.VoiceSettings;
import juloo.keyboard2.voice.WhisperModelDownloader;
import juloo.keyboard2.voice.WhisperModelStore;
import juloo.keyboard2.voice.WhisperModels;

/** Manage downloaded Whisper language packs. */
public class VoiceModelsActivity extends ThemeUiActivity
{
  private SharedPreferences _prefs;
  private LinearLayout _list;
  private LayoutInflater _inflater;
  private WhisperModelDownloader _downloader;
  private boolean _listener_attached = false;
  private final Map<String, String> _errors = new HashMap<String, String>();
  private final Set<String> _cancelled = new HashSet<String>();

  private final WhisperModelDownloader.Listener _download_listener =
    new WhisperModelDownloader.Listener()
    {
      @Override
      public void on_whisper_download_progress(String modelId, int percent)
      {
        if (!_listener_attached || isFinishing() || isDestroyed())
          return;
        _errors.remove(modelId);
        update_model_progress(modelId, percent);
      }

      @Override
      public void on_whisper_download_finished(String modelId, boolean success,
          String message)
      {
        if (!_listener_attached || isFinishing() || isDestroyed())
          return;
        if (success)
        {
          _errors.remove(modelId);
          _cancelled.remove(modelId);
          if (_prefs != null
              && !WhisperModelStore.isInstalled(VoiceModelsActivity.this,
                  VoiceSettings.modelId(_prefs)))
          {
            _prefs.edit().putString(VoiceSettings.PREF_MODEL, modelId).apply();
            copy_prefs();
          }
          refresh_list();
          Toast.makeText(VoiceModelsActivity.this,
              getString(R.string.voice_model_downloaded, model_label(modelId)),
              Toast.LENGTH_SHORT).show();
          return;
        }
        boolean cancelled = _cancelled.remove(modelId);
        if (cancelled)
        {
          _errors.remove(modelId);
          refresh_list();
        }
        else
        {
          _errors.put(modelId, (message != null) ? message : "");
          refresh_list();
          Toast.makeText(VoiceModelsActivity.this,
              failure_message(message), Toast.LENGTH_LONG).show();
        }
      }
    };

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    try
    {
      _prefs = PreferenceManager.getDefaultSharedPreferences(this);
    }
    catch (Exception _e)
    {
      finish();
      return;
    }
    _inflater = LayoutInflater.from(this);
    _downloader = WhisperModelDownloader.get();
    setContentView(R.layout.voice_models_activity);
    setTitle(R.string.pref_voice_models_title);
    _list = (LinearLayout)findViewById(R.id.voice_models_list);
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    if (_prefs != null && _downloader != null && !_listener_attached)
    {
      _downloader.add_listener(_download_listener);
      _listener_attached = true;
    }
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    refresh_list();
  }

  @Override
  protected void onStop()
  {
    if (_listener_attached && _downloader != null)
    {
      _downloader.remove_listener(_download_listener);
      _listener_attached = false;
    }
    copy_prefs();
    super.onStop();
  }

  @Override
  protected void onDestroy()
  {
    if (_listener_attached && _downloader != null)
    {
      _downloader.remove_listener(_download_listener);
      _listener_attached = false;
    }
    super.onDestroy();
  }

  private void refresh_list()
  {
    if (_list == null || _prefs == null)
      return;
    _list.removeAllViews();
    String selected_id = VoiceSettings.modelId(_prefs);
    List<WhisperModels.Model> models = WhisperModels.all();
    if (models == null || models.isEmpty())
    {
      TextView empty = new TextView(this);
      empty.setText(R.string.voice_models_empty);
      empty.setTextColor(getResources().getColor(R.color.ui_text_secondary));
      empty.setTextSize(15f);
      int pad = dp(20);
      empty.setPadding(pad, dp(16), pad, pad);
      _list.addView(empty);
      return;
    }
    for (WhisperModels.Model model : models)
      add_model_row(model, selected_id);
  }

  private void add_model_row(final WhisperModels.Model model,
      String selected_id)
  {
    View row = _inflater.inflate(R.layout.voice_model_row, _list, false);
    row.setTag(model.id);

    TextView label = (TextView)row.findViewById(R.id.voice_model_label);
    TextView summary = (TextView)row.findViewById(R.id.voice_model_summary);
    TextView meta = (TextView)row.findViewById(R.id.voice_model_meta);
    TextView status = (TextView)row.findViewById(R.id.voice_model_status);
    ImageView selected = (ImageView)row.findViewById(R.id.voice_model_selected);
    final ProgressBar progress =
      (ProgressBar)row.findViewById(R.id.voice_model_progress);
    final Button action = (Button)row.findViewById(R.id.voice_model_action);
    final Button delete = (Button)row.findViewById(R.id.voice_model_delete);

    label.setText(model.label);
    summary.setText(model.summary);
    meta.setText(model.englishOnly
        ? getString(R.string.voice_model_meta_english_only,
            format_size(model.sizeBytes))
        : format_size(model.sizeBytes));

    final boolean installed = WhisperModelStore.isInstalled(this, model.id);
    final boolean downloading = is_downloading(model.id);
    final boolean is_selected = installed && model.id.equals(selected_id);

    selected.setVisibility(is_selected ? View.VISIBLE : View.GONE);
    label.setTextColor(getResources().getColor(is_selected
        ? R.color.ui_accent_text : R.color.ui_text_primary));

    if (downloading)
    {
      int percent = clamp_progress(progress_of(model.id));
      status.setText(getString(R.string.voice_model_status_downloading,
          percent));
      status.setTextColor(getResources().getColor(R.color.ui_accent_text));
      progress.setVisibility(View.VISIBLE);
      progress.setProgress(percent);
      action.setText(R.string.voice_model_action_cancel);
      action.setEnabled(true);
      action.setAlpha(1f);
      delete.setVisibility(View.GONE);
    }
    else if (installed)
    {
      status.setText(R.string.voice_model_status_installed);
      status.setTextColor(getResources().getColor(R.color.ui_accent_text));
      progress.setVisibility(View.GONE);
      action.setText(is_selected ? R.string.voice_model_action_selected
          : R.string.voice_model_action_use);
      action.setEnabled(!is_selected);
      action.setAlpha(is_selected ? 0.6f : 1f);
      delete.setVisibility(View.VISIBLE);
    }
    else if (_errors.containsKey(model.id))
    {
      String error = _errors.get(model.id);
      status.setText((error == null || error.trim().isEmpty())
          ? getString(R.string.voice_model_status_failed)
          : getString(R.string.voice_model_status_failed_detail, error));
      status.setTextColor(getResources().getColor(R.color.ui_text_secondary));
      progress.setVisibility(View.GONE);
      action.setText(R.string.voice_model_action_download);
      action.setEnabled(true);
      action.setAlpha(1f);
      delete.setVisibility(View.GONE);
    }
    else
    {
      status.setText(R.string.voice_model_status_not_installed);
      status.setTextColor(getResources().getColor(R.color.ui_text_secondary));
      progress.setVisibility(View.GONE);
      action.setText(R.string.voice_model_action_download);
      action.setEnabled(true);
      action.setAlpha(1f);
      delete.setVisibility(View.GONE);
    }

    action.setOnClickListener(new View.OnClickListener()
    {
      @Override
      public void onClick(View _v)
      {
        if (is_downloading(model.id))
          cancel_download(model.id);
        else if (WhisperModelStore.isInstalled(VoiceModelsActivity.this,
              model.id))
          select_model(model.id);
        else
          start_download(model.id);
      }
    });
    delete.setOnClickListener(new View.OnClickListener()
    {
      @Override
      public void onClick(View _v)
      {
        delete_model(model.id);
      }
    });
    row.setOnClickListener(new View.OnClickListener()
    {
      @Override
      public void onClick(View _v)
      {
        if (!is_downloading(model.id)
            && WhisperModelStore.isInstalled(VoiceModelsActivity.this,
                model.id)
            && _prefs != null
            && !model.id.equals(VoiceSettings.modelId(_prefs)))
          select_model(model.id);
      }
    });
    _list.addView(row);
  }

  private void update_model_progress(String model_id, int percent)
  {
    if (_list == null)
      return;
    View row = find_row(model_id);
    if (row == null)
    {
      refresh_list();
      return;
    }
    int pct = clamp_progress(percent);
    TextView status = (TextView)row.findViewById(R.id.voice_model_status);
    ProgressBar progress =
      (ProgressBar)row.findViewById(R.id.voice_model_progress);
    Button action = (Button)row.findViewById(R.id.voice_model_action);
    View delete = row.findViewById(R.id.voice_model_delete);
    status.setText(getString(R.string.voice_model_status_downloading, pct));
    status.setTextColor(getResources().getColor(R.color.ui_accent_text));
    progress.setVisibility(View.VISIBLE);
    progress.setProgress(pct);
    action.setText(R.string.voice_model_action_cancel);
    action.setEnabled(true);
    action.setAlpha(1f);
    delete.setVisibility(View.GONE);
  }

  private View find_row(String model_id)
  {
    for (int i = 0; i < _list.getChildCount(); i++)
    {
      View child = _list.getChildAt(i);
      Object tag = child.getTag();
      if (tag != null && tag.equals(model_id))
        return child;
    }
    return null;
  }

  private void start_download(String model_id)
  {
    if (_downloader == null || _prefs == null)
      return;
    _errors.remove(model_id);
    _cancelled.remove(model_id);
    _downloader.download(this, model_id);
    refresh_list();
  }

  private void cancel_download(String model_id)
  {
    if (_downloader == null)
      return;
    _cancelled.add(model_id);
    _downloader.cancel(model_id);
    _errors.remove(model_id);
    refresh_list();
  }

  private void select_model(String model_id)
  {
    if (_prefs == null)
      return;
    _prefs.edit().putString(VoiceSettings.PREF_MODEL, model_id).apply();
    copy_prefs();
    refresh_list();
  }

  private void delete_model(String model_id)
  {
    if (_prefs == null)
      return;
    String selected_id = VoiceSettings.modelId(_prefs);
    WhisperModelStore.delete(this, model_id);
    _errors.remove(model_id);
    _cancelled.remove(model_id);
    if (model_id.equals(selected_id))
    {
      String replacement = null;
      for (WhisperModels.Model model : WhisperModels.all())
      {
        if (!model.id.equals(model_id)
            && WhisperModelStore.isInstalled(this, model.id))
        {
          replacement = model.id;
          break;
        }
      }
      if (replacement != null)
      {
        _prefs.edit().putString(VoiceSettings.PREF_MODEL, replacement).apply();
        copy_prefs();
      }
    }
    refresh_list();
  }

  private boolean is_downloading(String model_id)
  {
    return _downloader != null && _downloader.is_downloading(model_id);
  }

  private int progress_of(String model_id)
  {
    return (_downloader != null) ? _downloader.progress(model_id) : 0;
  }

  private void copy_prefs()
  {
    if (_prefs == null)
      return;
    try
    {
      DirectBootAwarePreferences.copy_preferences_to_protected_storage(this,
          _prefs);
    }
    catch (Exception _e)
    {
    }
  }

  private String model_label(String model_id)
  {
    WhisperModels.Model model = WhisperModels.find(model_id);
    return (model != null) ? model.label : model_id;
  }

  private String failure_message(String message)
  {
    if (message == null || message.trim().isEmpty())
      return getString(R.string.voice_model_download_failed_generic);
    return getString(R.string.voice_model_download_failed, message);
  }

  private static int clamp_progress(int percent)
  {
    if (percent < 0)
      return 0;
    if (percent > 100)
      return 100;
    return percent;
  }

  static String format_size(long bytes)
  {
    return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
  }

  private int dp(int value)
  {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }
}
