package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Loads, saves and resolves built-in and custom keyboard themes. */
public final class ThemeStore
{
  public static final String PREF_KEY = "theme";
  public static final String PREF_CUSTOM = "custom_themes";
  public static final String SYSTEM_THEME_ID = "system";

  private static final String[] COLOR_KEYS = {
    "keyboard", "key", "pressed", "action", "space", "border", "label",
    "secondary", "accent"
  };

  private static List<ThemePalette> _builtins = null;

  private ThemeStore() {}

  public static synchronized List<ThemePalette> builtinThemes(Context context)
  {
    return new ArrayList<ThemePalette>(getBuiltins());
  }

  private static synchronized List<ThemePalette> getBuiltins()
  {
    if (_builtins != null)
      return _builtins;
    List<ThemePalette> list = new ArrayList<ThemePalette>();
    list.add(clean_minimal_light());
    list.add(warm_paper_light());
    list.add(true_black_oled());
    list.add(warm_charcoal_dark());
    list.add(dark());
    _builtins = list;
    return _builtins;
  }

  static ThemePalette clean_minimal_light()
  {
    return ThemePalette.builtin("clean_minimal_light",
        R.style.CleanMinimalLight, new int[] {
          0xFFE8ECF1, 0xFFFFFFFF, 0xFFDCE3EC, 0xFFDFE4EC, 0xFFFFFFFF,
          0xFFE8ECF1, 0xFF1B1F26, 0xFF7D8696, 0xFF4F6EF7
        });
  }

  static ThemePalette warm_paper_light()
  {
    return ThemePalette.builtin("warm_paper_light",
        R.style.WarmPaperLight, new int[] {
          0xFFECE7DF, 0xFFFBF9F5, 0xFFE2DBD1, 0xFFE5DFD6, 0xFFFBF9F5,
          0xFFECE7DF, 0xFF2B2623, 0xFF837A72, 0xFF7C62B8
        });
  }

  static ThemePalette true_black_oled()
  {
    return ThemePalette.builtin("true_black_oled",
        R.style.TrueBlackOled, new int[] {
          0xFF000000, 0xFF212125, 0xFF32323A, 0xFF141416, 0xFF212125,
          0xFF000000, 0xFFF2F2F7, 0xFF6A6A73, 0xFF7AA2F7
        });
  }

  static ThemePalette warm_charcoal_dark()
  {
    return ThemePalette.builtin("warm_charcoal_dark",
        R.style.WarmCharcoalDark, new int[] {
          0xFF181615, 0xFF262220, 0xFF38322F, 0xFF1F1C1B, 0xFF262220,
          0xFF181615, 0xFFEDE7E0, 0xFF7E7670, 0xFFA48FD8
        });
  }

  static ThemePalette dark()
  {
    return new ThemePalette("dark", null, true, R.style.Dark,
        0xFF111316, 0xFF23262B, 0xFF3A3F47, 0xFF1B1E22, 0xFF202328,
        0xFFF5F6F8, 0xFFF5F6F8, 0xFF8AB4F8, 0xFF81C995, 0xFF9AA1AA,
        0xFF31353C, 0xFF31353C, 0xFF0B0C0E, 0xFF0B0C0E,
        0x55000000, 2f,
        0.75f, 0.75f, 0.75f, 0.75f,
        0.25f, 0.5f,
        0xFF111316, false,
        0xFF111316, 0xFFF5F6F8, 0xFF111316, 0xFFF5F6F8,
        0xFF23262B, 0xFF111316, 10f);
  }

  public static List<ThemePalette> loadCustom(SharedPreferences prefs)
  {
    List<ThemePalette> result = new ArrayList<ThemePalette>();
    if (prefs == null)
      return result;
    String raw;
    try
    {
      raw = prefs.getString(PREF_CUSTOM, null);
    }
    catch (Exception _e)
    {
      return result;
    }
    if (raw == null)
      return result;
    try
    {
      JSONArray arr = new JSONArray(raw);
      for (int i = 0; i < arr.length(); i++)
      {
        try
        {
          JSONObject obj = arr.optJSONObject(i);
          if (obj == null)
            continue;
          String id = obj.optString("id", "");
          String name = obj.optString("name", "").trim();
          if (id.length() == 0 || !id.startsWith("custom:")
              || name.length() == 0)
            continue;
          int[] colors = new int[ThemePalette.CUSTOM_COLOR_COUNT];
          boolean valid = true;
          for (int j = 0; j < colors.length; j++)
          {
            Integer c = parse_color(obj.optString(COLOR_KEYS[j], ""));
            if (c == null)
            {
              valid = false;
              break;
            }
            colors[j] = c.intValue();
          }
          if (!valid)
            continue;
          result.add(ThemePalette.custom(id, name, colors));
        }
        catch (Exception _e)
        {
          // Skip malformed entries, keep the remaining valid themes.
        }
      }
    }
    catch (JSONException _e)
    {
      // Corrupt or malformed JSON is treated as no custom themes.
    }
    catch (Exception _e)
    {
    }
    return result;
  }

  public static void saveCustom(SharedPreferences prefs, List<ThemePalette> themes)
  {
    if (prefs == null)
      return;
    JSONArray arr = new JSONArray();
    if (themes != null)
    {
      for (ThemePalette p : themes)
      {
        if (p == null || p.isBuiltIn)
          continue;
        try
        {
          JSONObject obj = new JSONObject();
          obj.put("id", p.id);
          obj.put("name", p.name == null ? "" : p.name);
          int[] colors = seedColors(p);
          for (int i = 0; i < colors.length; i++)
            obj.put(COLOR_KEYS[i], color_string(colors[i]));
          arr.put(obj);
        }
        catch (JSONException _e)
        {
        }
      }
    }
    prefs.edit().putString(PREF_CUSTOM, arr.toString()).apply();
  }

  /** Loads all custom themes, then appends the built-in themes. */
  public static List<ThemePalette> allThemes(SharedPreferences prefs,
      Context context)
  {
    List<ThemePalette> list = new ArrayList<ThemePalette>();
    list.addAll(loadCustom(prefs));
    list.addAll(builtinThemes(context));
    return list;
  }

  static ThemePalette builtin_by_id(String id)
  {
    if (id == null)
      return null;
    switch (id)
    {
      case "clean_minimal_light": return clean_minimal_light();
      case "warm_paper_light": return warm_paper_light();
      case "true_black_oled": return true_black_oled();
      case "warm_charcoal_dark": return warm_charcoal_dark();
      case "dark": return dark();
      default: return null;
    }
  }

  /**
   * Returns the normalized stored theme preference. Missing, empty or
   * malformed values default to the system theme. Legacy "white" and "black"
   * map to their built-in replacements. Known built-ins, "system" and
   * "custom:<id>" are preserved.
   */
  public static String selectedId(SharedPreferences prefs)
  {
    String value = null;
    if (prefs != null)
    {
      try
      {
        value = prefs.getString(PREF_KEY, null);
      }
      catch (Exception _e)
      {
        value = null;
      }
    }
    return normalize_theme_id(value);
  }

  private static String normalize_theme_id(String value)
  {
    if (value == null || value.length() == 0)
      return SYSTEM_THEME_ID;
    if ("white".equals(value))
      return "clean_minimal_light";
    if ("black".equals(value))
      return "true_black_oled";
    switch (value)
    {
      case SYSTEM_THEME_ID:
      case "clean_minimal_light":
      case "warm_paper_light":
      case "true_black_oled":
      case "warm_charcoal_dark":
      case "dark":
        return value;
      default:
        if (value.startsWith("custom:") && value.length() > "custom:".length())
          return value;
        return SYSTEM_THEME_ID;
    }
  }

  private static boolean is_night_mode(Resources res)
  {
    try
    {
      if (res == null)
        res = Resources.getSystem();
      if (res == null)
        return false;
      return (res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
    }
    catch (Exception _e)
    {
      return false;
    }
  }

  /**
   * Resolves a stored theme value ("system", "clean_minimal_light",
   * "warm_paper_light", "true_black_oled", "warm_charcoal_dark", "dark",
   * "custom:<id>"). Legacy "white" maps to Clean Minimal Light and legacy
   * "black" maps to True Black OLED. If themeValue is null, reads the "theme"
   * preference. "system" follows the device light/dark mode using the
   * supplied Resources (or system resources when null).
   */
  public static ThemePalette resolve(Resources res, SharedPreferences prefs,
      String themeValue)
  {
    String id = themeValue == null ? selectedId(prefs)
      : normalize_theme_id(themeValue);
    if (SYSTEM_THEME_ID.equals(id))
      return is_night_mode(res) ? dark() : clean_minimal_light();
    ThemePalette builtin = builtin_by_id(id);
    if (builtin != null)
      return builtin;
    if (id.startsWith("custom:") && prefs != null)
    {
      try
      {
        for (ThemePalette p : loadCustom(prefs))
        {
          if (id.equals(p.id))
            return p;
        }
      }
      catch (Exception _e)
      {
      }
    }
    return clean_minimal_light();
  }

  public static ThemePalette resolve(SharedPreferences prefs, String themeValue)
  {
    return resolve(null, prefs, themeValue);
  }

  public static void selectSystem(SharedPreferences prefs)
  {
    if (prefs == null)
      return;
    prefs.edit().putString(PREF_KEY, SYSTEM_THEME_ID).apply();
  }

  public static String newCustomId()
  {
    return "custom:" + UUID.randomUUID().toString().replace("-", "");
  }

  public static ThemePalette createCustom(String id, String name, int[] colors)
  {
    if (id == null || id.length() == 0)
      id = newCustomId();
    else if (!id.startsWith("custom:"))
      id = "custom:" + id;
    if (name == null)
      name = "";
    return ThemePalette.custom(id, name.trim(), colors);
  }

  public static ThemePalette createCustom(String name, int[] colors)
  {
    return createCustom(newCustomId(), name, colors);
  }

  public static void saveCustom(SharedPreferences prefs, ThemePalette palette)
  {
    upsertCustom(prefs, palette);
  }

  /** Adds a custom theme at the top, or updates it in place. */
  public static void upsertCustom(SharedPreferences prefs, ThemePalette palette)
  {
    if (prefs == null || palette == null || palette.isBuiltIn)
      return;
    List<ThemePalette> list = loadCustom(prefs);
    boolean replaced = false;
    for (int i = 0; i < list.size(); i++)
    {
      if (list.get(i).id.equals(palette.id))
      {
        list.set(i, palette);
        replaced = true;
        break;
      }
    }
    if (!replaced)
      list.add(0, palette);
    saveCustom(prefs, list);
  }

  /** Removes a custom theme; if selected, switches to the system theme. */
  public static boolean deleteCustom(SharedPreferences prefs, String id)
  {
    if (prefs == null || id == null)
      return false;
    List<ThemePalette> list = loadCustom(prefs);
    boolean removed = false;
    for (int i = list.size() - 1; i >= 0; i--)
    {
      if (list.get(i).id.equals(id))
      {
        list.remove(i);
        removed = true;
      }
    }
    if (removed)
    {
      saveCustom(prefs, list);
      String selected = selectedId(prefs);
      if (id.equals(selected))
        prefs.edit().putString(PREF_KEY, SYSTEM_THEME_ID).apply();
    }
    return removed;
  }

  public static void selectTheme(SharedPreferences prefs, ThemePalette palette)
  {
    if (prefs == null || palette == null)
      return;
    prefs.edit().putString(PREF_KEY, palette.id).apply();
  }

  /** Maps an active palette back to the 9 editable custom color slots. */
  public static int[] seedColors(ThemePalette palette)
  {
    if (palette == null)
      palette = clean_minimal_light();
    return new int[] {
      palette.colorKeyboard,
      palette.colorKey,
      palette.colorKeyActivated,
      palette.colorKeyAction,
      palette.colorKeySpaceBar,
      palette.keyBorderColorLeft,
      palette.colorLabel,
      palette.colorSubLabel,
      palette.colorLabelActivated
    };
  }

  public static CharSequence displayName(Context context, ThemePalette palette)
  {
    if (palette == null)
      palette = clean_minimal_light();
    if (palette.isBuiltIn)
    {
      switch (palette.id)
      {
        case "clean_minimal_light":
          return context.getString(R.string.pref_theme_e_clean_minimal_light);
        case "warm_paper_light":
          return context.getString(R.string.pref_theme_e_warm_paper_light);
        case "true_black_oled":
          return context.getString(R.string.pref_theme_e_true_black_oled);
        case "warm_charcoal_dark":
          return context.getString(R.string.pref_theme_e_warm_charcoal_dark);
        case "dark":
          return context.getString(R.string.pref_theme_e_dark);
        default:
          return context.getString(R.string.pref_theme_e_clean_minimal_light);
      }
    }
    if (palette.name != null && palette.name.length() > 0)
      return palette.name;
    return context.getString(R.string.theme_default_name);
  }

  public static String signature(ThemePalette palette)
  {
    return palette == null ? "" : palette.signature();
  }

  public static String color_string(int color)
  {
    return String.format(Locale.US, "#%06X", color & 0x00FFFFFF);
  }

  /**
   * Parses "#RRGGBB" (leading '#' optional) and returns an opaque color, or
   * null on malformed input.
   */
  public static Integer parse_color(String text)
  {
    if (text == null)
      return null;
    String s = text.trim();
    if (s.startsWith("#"))
      s = s.substring(1);
    if (s.length() != 6)
      return null;
    try
    {
      return Integer.valueOf(0xFF000000 | Integer.parseInt(s, 16));
    }
    catch (NumberFormatException _e)
    {
      return null;
    }
  }
}
