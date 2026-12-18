package juloo.keyboard2.prefs;

import android.content.Context;
import android.preference.ListPreference;
import android.util.AttributeSet;
import juloo.keyboard2.voice.VoiceSettings;

/** Voice engine selector that keeps dependent preferences disabled whenever
    the voice key itself is disabled or the selected engine is not Whisper. */
public class VoiceEnginePreference extends ListPreference
{
  public VoiceEnginePreference(Context context)
  {
    super(context);
  }

  public VoiceEnginePreference(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  public VoiceEnginePreference(Context context, AttributeSet attrs,
      int defStyleAttr)
  {
    super(context, attrs, defStyleAttr);
  }

  @Override
  public boolean shouldDisableDependents()
  {
    return !isEnabled()
      || !VoiceSettings.ENGINE_WHISPER.equals(getValue());
  }

  @Override
  public void setValue(String value)
  {
    super.setValue(value);
    notifyDependencyChange(shouldDisableDependents());
  }

  @Override
  protected void onAttachedToActivity()
  {
    super.onAttachedToActivity();
    // Dependents may attach before or after this preference; notify now as
    // well as letting their registration query shouldDisableDependents().
    notifyDependencyChange(shouldDisableDependents());
  }
}
