package juloo.keyboard2.voice;

import android.content.SharedPreferences;

/** Shared preference keys and accessors for the voice input feature. */
public final class VoiceSettings
{
  public static final String PREF_ENGINE = "voice_input_engine";
  public static final String PREF_MODEL = "voice_model_id";
  public static final String PREF_LANGUAGE = "voice_language";
  public static final String ENGINE_SYSTEM = "system";
  public static final String ENGINE_WHISPER = "whisper";
  public static final String LANGUAGE_AUTO = "auto";
  public static final String DEFAULT_MODEL = "tiny_q5_1";

  private VoiceSettings() {}

  public static String engine(SharedPreferences prefs)
  {
    if (prefs == null)
      return ENGINE_SYSTEM;
    String value = prefs.getString(PREF_ENGINE, ENGINE_SYSTEM);
    return ENGINE_WHISPER.equals(value) ? ENGINE_WHISPER : ENGINE_SYSTEM;
  }

  public static boolean usesWhisper(SharedPreferences prefs)
  {
    return ENGINE_WHISPER.equals(engine(prefs));
  }

  public static String modelId(SharedPreferences prefs)
  {
    if (prefs == null)
      return DEFAULT_MODEL;
    String value = prefs.getString(PREF_MODEL, DEFAULT_MODEL);
    if (value == null || value.length() == 0)
      return DEFAULT_MODEL;
    return value;
  }

  public static String language(SharedPreferences prefs)
  {
    if (prefs == null)
      return LANGUAGE_AUTO;
    String value = prefs.getString(PREF_LANGUAGE, LANGUAGE_AUTO);
    if (value == null || value.length() == 0)
      return LANGUAGE_AUTO;
    return value;
  }
}
