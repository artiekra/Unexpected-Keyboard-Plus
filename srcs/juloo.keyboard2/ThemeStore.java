package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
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
    list.add(white());
    list.add(dark());
    list.add(black());
    _builtins = list;
    return _builtins;
  }

  static ThemePalette white()
  {
    return new ThemePalette("white", null, true, R.style.White,
        0xFFD3D5D8, 0xFFFFFFFF, 0xFFDDE1E5, 0xFFF3F4F6, 0xFFFAFAFA,
        0xFF1F2328, 0xFF1F2328, 0xFF1A73E8, 0xFF188038, 0xFF6E747C,
        0xFFE3E5E8, 0xFFE3E5E8, 0xFFCFD2D6, 0xFFCFD2D6,
        0x1F000000, 1.5f,
        0.75f, 0.75f, 0.75f, 0.75f,
        0.25f, 0.5f,
        0xFFD3D5D8, true,
        0xFFD3D5D8, 0xFF1F2328, 0xFFD3D5D8, 0xFF1F2328,
        0xFFFFFFFF, 0xFFD3D5D8, 10f);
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

  static ThemePalette black()
  {
    return new ThemePalette("black", null, true, R.style.Black,
        0xFF000000, 0xFF101114, 0xFF24272C, 0xFF0A0B0D, 0xFF121316,
        0xFFFFFFFF, 0xFFFFFFFF, 0xFF8AB4F8, 0xFF81C995, 0xFF8C9198,
        0xFF1F2226, 0xFF1F2226, 0xFF000000, 0xFF000000,
        0x00000000, 0f,
        0.75f, 0.75f, 0.75f, 0.75f,
        0.25f, 0.5f,
        0xFF000000, false,
        0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF,
        0xFF101114, 0xFF000000, 10f);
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
      case "white": return white();
      case "dark": return dark();
      case "black": return black();
      default: return null;
    }
  }

  /**
   * Resolves a stored theme value ("white", "dark", "black", "custom:<id>").
   * If themeValue is null, reads the "theme" preference. Unknown or missing
   * values fall back to the built-in White theme.
   */
  public static ThemePalette resolve(SharedPreferences prefs, String themeValue)
  {
    if (themeValue == null && prefs != null)
    {
      try
      {
        themeValue = prefs.getString(PREF_KEY, "white");
      }
      catch (Exception _e)
      {
        themeValue = "white";
      }
    }
    if (themeValue == null)
      themeValue = "white";
    ThemePalette builtin = builtin_by_id(themeValue);
    if (builtin != null)
      return builtin;
    if (themeValue.startsWith("custom:") && prefs != null)
    {
      for (ThemePalette p : loadCustom(prefs))
      {
        if (themeValue.equals(p.id))
          return p;
      }
    }
    return white();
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

  /** Removes a custom theme; if it was selected, switches back to White. */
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
      String selected = prefs.getString(PREF_KEY, "white");
      if (id.equals(selected))
        prefs.edit().putString(PREF_KEY, "white").apply();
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
      palette = white();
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
      palette = white();
    if (palette.isBuiltIn)
    {
      switch (palette.id)
      {
        case "dark": return context.getString(R.string.pref_theme_e_dark);
        case "black": return context.getString(R.string.pref_theme_e_black);
        default: return context.getString(R.string.pref_theme_e_white);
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
