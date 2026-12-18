package juloo.keyboard2;

import android.content.Context;
import android.graphics.Color;

/** Immutable description of a keyboard theme palette. */
public final class ThemePalette
{
  public static final int COLOR_KEYBOARD = 0;
  public static final int COLOR_KEY = 1;
  public static final int COLOR_KEY_PRESSED = 2;
  public static final int COLOR_KEY_ACTION = 3;
  public static final int COLOR_KEY_SPACE = 4;
  public static final int COLOR_KEY_BORDER = 5;
  public static final int COLOR_LABEL_PRIMARY = 6;
  public static final int COLOR_LABEL_SECONDARY = 7;
  public static final int COLOR_ACCENT = 8;
  public static final int CUSTOM_COLOR_COUNT = 9;

  public final String id;
  /** Custom theme name. Null for built-in themes. */
  public final String name;
  public final boolean isBuiltIn;
  public final int baseStyleRes;

  public final int colorKeyboard;
  public final int colorKey;
  public final int colorKeyActivated;
  public final int colorKeyAction;
  public final int colorKeySpaceBar;
  public final int colorLabel;
  public final int colorLabelPressed;
  public final int colorLabelActivated;
  public final int colorLabelLocked;
  public final int colorSubLabel;
  public final int keyBorderColorLeft;
  public final int keyBorderColorTop;
  public final int keyBorderColorRight;
  public final int keyBorderColorBottom;
  public final int keyShadowColor;
  public final float keyShadowOffsetDp;
  public final float keyBorderWidthDp;
  public final float keyBorderWidthActivatedDp;
  public final float keyBorderWidthActionDp;
  public final float keyBorderWidthSpaceBarDp;
  public final float secondaryDimming;
  public final float greyedDimming;
  public final int colorNavBar;
  public final boolean isLightNavBar;
  public final int emojiButtonBg;
  public final int emojiColor;
  public final int emojiKeyBg;
  public final int emojiKeyText;
  public final int clipboardDividerColor;
  public final int suggestionsBackground;
  public final float suggestionsBorderRadiusDp;

  ThemePalette(String id, String name, boolean isBuiltIn, int baseStyleRes,
      int colorKeyboard, int colorKey, int colorKeyActivated,
      int colorKeyAction, int colorKeySpaceBar, int colorLabel,
      int colorLabelPressed, int colorLabelActivated, int colorLabelLocked,
      int colorSubLabel, int keyBorderColorLeft, int keyBorderColorTop,
      int keyBorderColorRight, int keyBorderColorBottom, int keyShadowColor,
      float keyShadowOffsetDp, float keyBorderWidthDp,
      float keyBorderWidthActivatedDp, float keyBorderWidthActionDp,
      float keyBorderWidthSpaceBarDp, float secondaryDimming,
      float greyedDimming, int colorNavBar, boolean isLightNavBar,
      int emojiButtonBg, int emojiColor, int emojiKeyBg, int emojiKeyText,
      int clipboardDividerColor, int suggestionsBackground,
      float suggestionsBorderRadiusDp)
  {
    this.id = id;
    this.name = name;
    this.isBuiltIn = isBuiltIn;
    this.baseStyleRes = baseStyleRes;
    this.colorKeyboard = colorKeyboard;
    this.colorKey = colorKey;
    this.colorKeyActivated = colorKeyActivated;
    this.colorKeyAction = colorKeyAction;
    this.colorKeySpaceBar = colorKeySpaceBar;
    this.colorLabel = colorLabel;
    this.colorLabelPressed = colorLabelPressed;
    this.colorLabelActivated = colorLabelActivated;
    this.colorLabelLocked = colorLabelLocked;
    this.colorSubLabel = colorSubLabel;
    this.keyBorderColorLeft = keyBorderColorLeft;
    this.keyBorderColorTop = keyBorderColorTop;
    this.keyBorderColorRight = keyBorderColorRight;
    this.keyBorderColorBottom = keyBorderColorBottom;
    this.keyShadowColor = keyShadowColor;
    this.keyShadowOffsetDp = keyShadowOffsetDp;
    this.keyBorderWidthDp = keyBorderWidthDp;
    this.keyBorderWidthActivatedDp = keyBorderWidthActivatedDp;
    this.keyBorderWidthActionDp = keyBorderWidthActionDp;
    this.keyBorderWidthSpaceBarDp = keyBorderWidthSpaceBarDp;
    this.secondaryDimming = secondaryDimming;
    this.greyedDimming = greyedDimming;
    this.colorNavBar = colorNavBar;
    this.isLightNavBar = isLightNavBar;
    this.emojiButtonBg = emojiButtonBg;
    this.emojiColor = emojiColor;
    this.emojiKeyBg = emojiKeyBg;
    this.emojiKeyText = emojiKeyText;
    this.clipboardDividerColor = clipboardDividerColor;
    this.suggestionsBackground = suggestionsBackground;
    this.suggestionsBorderRadiusDp = suggestionsBorderRadiusDp;
  }

  /**
   * Builds a custom palette from the 9 configurable colors. Order follows
   * the COLOR_* constants: keyboard, key, pressed, action, space, border,
   * primary label, secondary label, accent.
   */
  public static ThemePalette custom(String id, String name, int[] colors)
  {
    return from_colors(id, name, false, R.style.CleanMinimalLight, colors);
  }

  /** Builds a built-in palette using the same derivation rules as custom. */
  static ThemePalette builtin(String id, int base_style_res, int[] colors)
  {
    return from_colors(id, null, true, base_style_res, colors);
  }

  private static ThemePalette from_colors(String id, String name,
      boolean is_built_in, int base_style_res, int[] colors)
  {
    if (colors == null || colors.length < CUSTOM_COLOR_COUNT)
      throw new IllegalArgumentException("A theme needs 9 colors");
    int[] c = new int[CUSTOM_COLOR_COUNT];
    for (int i = 0; i < c.length; i++)
      c[i] = opaque(colors[i]);
    int keyboard = c[COLOR_KEYBOARD];
    int key = c[COLOR_KEY];
    int pressed = c[COLOR_KEY_PRESSED];
    int action = c[COLOR_KEY_ACTION];
    int space = c[COLOR_KEY_SPACE];
    int border = c[COLOR_KEY_BORDER];
    int label = c[COLOR_LABEL_PRIMARY];
    int sublabel = c[COLOR_LABEL_SECONDARY];
    int accent = c[COLOR_ACCENT];
    boolean pure_black = (keyboard & 0x00FFFFFF) == 0;
    boolean light = luminance(keyboard) > 0.55f;
    int shadow_color = pure_black ? 0x00000000 : (light ? 0x1F000000 : 0x55000000);
    float shadow_offset = pure_black ? 0f : (light ? 1.5f : 2f);
    return new ThemePalette(id, name, is_built_in, base_style_res,
        keyboard, key, pressed, action, space,
        label, label, accent, accent, sublabel,
        border, border, border, border,
        shadow_color, shadow_offset,
        0.75f, 0.75f, 0.75f, 0.75f,
        0.25f, 0.5f,
        keyboard, light,
        keyboard, label, keyboard, label,
        key, keyboard, 10f);
  }

  /** Human-readable name using built-in resources or custom name. */
  public CharSequence displayName(Context context)
  {
    return ThemeStore.displayName(context, this);
  }

  static int opaque(int color)
  {
    return 0xFF000000 | (color & 0x00FFFFFF);
  }

  static float luminance(int color)
  {
    float r = Color.red(color) / 255f;
    float g = Color.green(color) / 255f;
    float b = Color.blue(color) / 255f;
    return 0.2126f * r + 0.7152f * g + 0.0722f * b;
  }

  /** Stable content signature used to detect palette changes at runtime. */
  public String signature()
  {
    StringBuilder b = new StringBuilder();
    b.append(id).append('|').append(name).append('|').append(isBuiltIn)
      .append('|').append(baseStyleRes)
      .append('|').append(colorKeyboard).append(',').append(colorKey)
      .append(',').append(colorKeyActivated).append(',').append(colorKeyAction)
      .append(',').append(colorKeySpaceBar).append(',').append(colorLabel)
      .append(',').append(colorLabelPressed).append(',')
      .append(colorLabelActivated).append(',').append(colorLabelLocked)
      .append(',').append(colorSubLabel)
      .append(',').append(keyBorderColorLeft).append(',')
      .append(keyBorderColorTop).append(',').append(keyBorderColorRight)
      .append(',').append(keyBorderColorBottom).append(',')
      .append(keyShadowColor).append(',').append(Float.toString(keyShadowOffsetDp))
      .append(',').append(Float.toString(keyBorderWidthDp))
      .append(',').append(Float.toString(keyBorderWidthActivatedDp))
      .append(',').append(Float.toString(keyBorderWidthActionDp))
      .append(',').append(Float.toString(keyBorderWidthSpaceBarDp))
      .append(',').append(Float.toString(secondaryDimming))
      .append(',').append(Float.toString(greyedDimming))
      .append(',').append(colorNavBar).append(',').append(isLightNavBar)
      .append(',').append(emojiButtonBg).append(',').append(emojiColor)
      .append(',').append(emojiKeyBg).append(',').append(emojiKeyText)
      .append(',').append(clipboardDividerColor).append(',')
      .append(suggestionsBackground).append(',')
      .append(Float.toString(suggestionsBorderRadiusDp));
    return b.toString();
  }

  @Override public String toString()
  {
    return "ThemePalette(" + id + ", " + name + ")";
  }
}
