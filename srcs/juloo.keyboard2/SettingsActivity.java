package juloo.keyboard2;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.Window;
import android.widget.ListView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.util.List;
import java.util.Locale;
import juloo.keyboard2.dict.DictionaryDownloader;
import juloo.keyboard2.dict.DictionaryMapping;
import juloo.keyboard2.voice.VoiceSettings;
import juloo.keyboard2.voice.WhisperModelStore;
import juloo.keyboard2.voice.WhisperModels;

public class SettingsActivity extends PreferenceActivity
{
  static final String EXTRA_SCREEN = "settings_screen";
  static final String SCREEN_ROOT = "root";
  static final String SCREEN_LAYOUT = "layout";
  static final String SCREEN_SUGGESTIONS = "suggestions";
  static final String SCREEN_TYPING = "typing";
  static final String SCREEN_VOICE_TYPING = "voice_typing";
  static final String SCREEN_BEHAVIOR = "behavior";
  static final String SCREEN_STYLE = "style";
  static final String SCREEN_STYLE_ADVANCED = "style_advanced";
  static final String SCREEN_MARGIN_BOTTOM = "margin_bottom";
  static final String SCREEN_KEYBOARD_HEIGHT = "keyboard_height";
  static final String SCREEN_HORIZONTAL_MARGIN = "horizontal_margin";
  static final String SCREEN_EXTRA_KEYS = "extra_keys";
  static final String SCREEN_CLIPBOARD = "clipboard";

  private String _screen = SCREEN_ROOT;

  @Override
  public void onCreate(Bundle savedInstanceState)
  {
    // Hide the framework ActionBar without changing the activity theme.
    requestWindowFeature(Window.FEATURE_NO_TITLE);
    super.onCreate(savedInstanceState);
    // The preferences can't be read when in direct-boot mode. Avoid crashing
    // and don't allow changing the settings.
    // Run the config migration on this prefs as it might be different from the
    // one used by the keyboard, which have been migrated.
    try
    {
      Config.migrate(getPreferenceManager().getSharedPreferences());
    }
    catch (Exception _e) { fallbackEncrypted(); return; }

    String screen = getIntent().getStringExtra(EXTRA_SCREEN);
    if (screen == null)
      screen = SCREEN_ROOT;
    _screen = screen;
    int title = screen_title(screen);
    setTitle(title);
    setContentView(R.layout.settings_activity);
    TextView title_view = (TextView)findViewById(R.id.settings_title);
    if (title_view != null)
      title_view.setText(title);
    addPreferencesFromResource(screen_xml(screen));

    ListView list = getListView();
    if (list != null)
    {
      list.setDivider(null);
      list.setDividerHeight(0);
      list.setSelector(R.drawable.pref_list_selector);
      list.setDrawSelectorOnTop(true);
    }

    update_foldable_preferences();
    update_theme_summary();
    update_voice_summary();
    if (Build.VERSION.SDK_INT >= 33)
      BackCallbackRegistration.register(this);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    update_theme_summary();
    update_voice_summary();
  }

  private void update_theme_summary()
  {
    if (!SCREEN_STYLE.equals(_screen))
      return;
    Preference pref = findPreference("nav_themes");
    if (pref == null)
      return;
    try
    {
      SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
      String selected = ThemeStore.selectedId(prefs);
      ThemePalette palette = ThemeStore.resolve(getResources(), prefs, null);
      if (ThemeStore.SYSTEM_THEME_ID.equals(selected))
        pref.setSummary(getString(R.string.pref_theme_system_summary,
              ThemeStore.displayName(this, palette)));
      else
        pref.setSummary(ThemeStore.displayName(this, palette));
    }
    catch (Exception _e)
    {
      pref.setSummary(R.string.pref_theme_e_clean_minimal_light);
    }
  }

  private void update_voice_summary()
  {
    if (!SCREEN_VOICE_TYPING.equals(_screen))
      return;
    try
    {
      SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
      WhisperModels.Model selected = WhisperModels.find(VoiceSettings.modelId(prefs));
      Preference models_pref = findPreference("voice_models");
      if (models_pref != null)
      {
        int installed_count = 0;
        for (WhisperModels.Model model : WhisperModels.all())
        {
          if (WhisperModelStore.isInstalled(this, model.id))
            installed_count++;
        }
        if (installed_count == 0)
        {
          models_pref.setSummary(R.string.pref_voice_models_summary_none);
        }
        else if (selected != null && WhisperModelStore.isInstalled(this, selected.id))
        {
          long size = WhisperModelStore.installedSize(this, selected.id);
          if (size <= 0)
            size = selected.sizeBytes;
          models_pref.setSummary(getString(R.string.pref_voice_models_summary_installed,
                installed_count, selected.label, VoiceModelsActivity.format_size(size)));
        }
        else
        {
          String selected_label = (selected != null) ? selected.label
            : String.valueOf(VoiceSettings.modelId(prefs));
          models_pref.setSummary(getString(R.string.pref_voice_models_summary_missing,
                selected_label, installed_count));
        }
      }
      Preference language_pref = findPreference("voice_language");
      if (language_pref instanceof ListPreference)
      {
        ListPreference lp = (ListPreference)language_pref;
        if (selected != null && selected.englishOnly)
        {
          lp.setSummary(R.string.pref_voice_language_forced_en);
        }
        else
        {
          String language = VoiceSettings.language(prefs);
          CharSequence[] entries = lp.getEntries();
          CharSequence[] values = lp.getEntryValues();
          CharSequence summary = null;
          if (entries != null && values != null)
          {
            int count = Math.min(entries.length, values.length);
            for (int i = 0; i < count; i++)
            {
              if (String.valueOf(values[i]).equals(language))
              {
                summary = entries[i];
                break;
              }
            }
          }
          if (summary != null)
            lp.setSummary(summary);
          else
            lp.setSummary(R.string.pref_voice_language_e_auto);
        }
      }
    }
    catch (Exception _e)
    {
      // Preferences may be unavailable during direct boot.
    }
  }

  private void update_foldable_preferences()
  {
    boolean foldableDevice = FoldStateTracker.isFoldableDevice(this);
    String[] keys = new String[] {
      "margin_bottom_portrait_unfolded",
      "margin_bottom_landscape_unfolded",
      "horizontal_margin_portrait_unfolded",
      "horizontal_margin_landscape_unfolded",
      "keyboard_height_unfolded",
      "keyboard_height_landscape_unfolded",
    };
    for (String key : keys)
    {
      Preference pref = findPreference(key);
      if (pref != null)
        pref.setEnabled(foldableDevice);
    }
  }

  private static int screen_xml(String screen)
  {
    switch (screen)
    {
      case SCREEN_LAYOUT: return R.xml.settings_layout;
      case SCREEN_SUGGESTIONS: return R.xml.settings_suggestions;
      case SCREEN_TYPING: return R.xml.settings_typing;
      case SCREEN_VOICE_TYPING: return R.xml.settings_voice_typing;
      case SCREEN_BEHAVIOR: return R.xml.settings_behavior;
      case SCREEN_STYLE: return R.xml.settings_style;
      case SCREEN_STYLE_ADVANCED: return R.xml.settings_style_advanced;
      case SCREEN_MARGIN_BOTTOM: return R.xml.settings_margin_bottom;
      case SCREEN_KEYBOARD_HEIGHT: return R.xml.settings_keyboard_height;
      case SCREEN_HORIZONTAL_MARGIN: return R.xml.settings_horizontal_margin;
      case SCREEN_EXTRA_KEYS: return R.xml.settings_extra_keys;
      case SCREEN_CLIPBOARD: return R.xml.settings_clipboard;
      default: return R.xml.settings;
    }
  }

  private static int screen_title(String screen)
  {
    switch (screen)
    {
      case SCREEN_LAYOUT: return R.string.pref_category_layout;
      case SCREEN_SUGGESTIONS: return R.string.pref_category_suggestions;
      case SCREEN_TYPING: return R.string.pref_category_typing;
      case SCREEN_VOICE_TYPING: return R.string.pref_category_voice;
      case SCREEN_BEHAVIOR: return R.string.pref_category_behavior;
      case SCREEN_STYLE: return R.string.pref_category_style;
      case SCREEN_STYLE_ADVANCED: return R.string.pref_style_advanced_title;
      case SCREEN_MARGIN_BOTTOM: return R.string.pref_margin_bottom_title;
      case SCREEN_KEYBOARD_HEIGHT: return R.string.pref_keyboard_height_title;
      case SCREEN_HORIZONTAL_MARGIN: return R.string.pref_horizontal_margin_title;
      case SCREEN_EXTRA_KEYS: return R.string.pref_extra_keys_title;
      case SCREEN_CLIPBOARD: return R.string.pref_category_clipboard;
      default: return R.string.settings_title;
    }
  }

  @Override
  public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen,
      Preference preference)
  {
    String key = preference.getKey();
    if ("nav_themes".equals(key))
    {
      open_themes();
      return true;
    }
    if ("voice_models".equals(key))
    {
      open_voice_models();
      return true;
    }
    if (key != null && key.startsWith("nav_") && key.length() > 4)
    {
      open_screen(key.substring(4));
      return true;
    }
    return super.onPreferenceTreeClick(preferenceScreen, preference);
  }

  private void open_themes()
  {
    startActivity(new Intent(this, ThemesActivity.class));
    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
  }

  private void open_voice_models()
  {
    startActivity(new Intent(this, VoiceModelsActivity.class));
    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
  }

  private void open_screen(String screen)
  {
    Intent intent = new Intent(this, SettingsActivity.class);
    intent.putExtra(EXTRA_SCREEN, screen);
    startActivity(intent);
    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
  }

  @Override
  public void onBackPressed()
  {
    go_back();
  }

  /** Back button in the in-layout header. */
  public void goBack(View _btn)
  {
    go_back();
  }

  private void go_back()
  {
    finish();
    overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
  }

  void fallbackEncrypted()
  {
    // Can't communicate with the user here.
    finish();
  }

  protected void onStop()
  {
    SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
    DirectBootAwarePreferences
      .copy_preferences_to_protected_storage(this, prefs);
    super.onStop();
    auto_download_dictionaries(prefs);
  }

  /** Start downloading the dictionaries matching the configured layouts so
      they are ready when the keyboard opens. */
  private void auto_download_dictionaries(SharedPreferences prefs)
  {
    try
    {
      DeviceLocales locales = DeviceLocales.load(this);
      List<String> dicts = DictionaryMapping.find_all_dictionaries(
          getResources(), prefs, locales.default_, Locale.getDefault());
      for (String dict_name : dicts)
        DictionaryDownloader.ensure_installed(this, dict_name, null);
    }
    catch (Exception e)
    {
      Logs.exn("SettingsActivity: dictionary preload", e);
    }
  }

  /** Isolated so API 33+ types are only loaded on compatible devices. */
  private static class BackCallbackRegistration
  {
    static void register(final SettingsActivity activity)
    {
      activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
          OnBackInvokedDispatcher.PRIORITY_DEFAULT,
          new OnBackInvokedCallback()
          {
            public void onBackInvoked()
            {
              activity.go_back();
            }
          });
    }
  }
}
