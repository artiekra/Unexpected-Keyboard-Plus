package juloo.keyboard2;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Applies a ThemePalette to programmatically inflated keyboard surfaces. */
public final class KeyboardPaletteStyler
{
  private KeyboardPaletteStyler() {}

  /** Subtle vertical separator color for the flat suggestion strip. */
  public static int suggestion_divider_color(ThemePalette palette)
  {
    int color = palette.colorSubLabel;
    int alpha = Math.round(255 * 0.4f);
    return (color & 0x00FFFFFF) | (alpha << 24);
  }

  public static void style_emoji_pane(ViewGroup pane, ThemePalette palette)
  {
    if (pane == null || palette == null)
      return;
    pane.setBackgroundColor(palette.colorKeyboard);
    View grid_view = pane.findViewById(R.id.emoji_grid);
    if (grid_view instanceof EmojiGridView)
    {
      EmojiGridView grid = (EmojiGridView)grid_view;
      grid.setBackgroundColor(palette.colorKeyboard);
      grid.set_emoji_color(palette.emojiColor);
    }
    View bar_view = pane.findViewById(R.id.emoji_group_bar);
    if (bar_view instanceof ViewGroup)
    {
      ViewGroup bar = (ViewGroup)bar_view;
      for (int i = 0; i < bar.getChildCount(); i++)
      {
        View child = bar.getChildAt(i);
        if (child instanceof Button)
        {
          Button b = (Button)child;
          b.setBackgroundColor(palette.emojiButtonBg);
          b.setTextColor(palette.emojiKeyText);
        }
      }
    }
    View bottom = pane.findViewById(R.id.emoji_bottom_keyboard);
    if (bottom != null)
      bottom.setBackgroundColor(palette.emojiKeyBg);
  }

  public static void style_clipboard_pane(ViewGroup pane, ThemePalette palette)
  {
    if (pane == null || palette == null)
      return;
    pane.setBackgroundColor(palette.colorKeyboard);
    View history_heading = pane.findViewById(R.id.clipboard_history_heading);
    if (history_heading instanceof TextView)
      ((TextView)history_heading).setTextColor(palette.colorSubLabel);
    View pin_heading = pane.findViewById(R.id.clipboard_pin_heading);
    if (pin_heading instanceof TextView)
      ((TextView)pin_heading).setTextColor(palette.colorSubLabel);
    View history_view = pane.findViewById(R.id.clipboard_history_view);
    if (history_view instanceof ListView)
      style_clipboard_list((ListView)history_view, palette);
    View pin_view = pane.findViewById(R.id.clipboard_pin_view);
    if (pin_view instanceof ListView)
      style_clipboard_list((ListView)pin_view, palette);
    View bottom = pane.findViewById(R.id.clipboard_bottom_keyboard);
    if (bottom != null)
      bottom.setBackgroundColor(palette.colorKeyboard);
  }

  private static void style_clipboard_list(ListView list, ThemePalette palette)
  {
    list.setDivider(new ColorDrawable(palette.clipboardDividerColor));
    list.setDividerHeight(1);
  }

  public static void style_clipboard_history_row(View row, ThemePalette palette)
  {
    if (row == null || palette == null)
      return;
    style_clipboard_row_background(row, palette);
    TextView text = (TextView)row.findViewById(R.id.clipboard_entry_text);
    if (text != null)
      text.setTextColor(palette.colorLabel);
    tint_clipboard_button(row.findViewById(R.id.clipboard_entry_paste),
        palette.colorLabel);
    tint_clipboard_button(row.findViewById(R.id.clipboard_entry_addpin),
        palette.colorLabel);
  }

  public static void style_clipboard_pin_row(View row, ThemePalette palette)
  {
    if (row == null || palette == null)
      return;
    style_clipboard_row_background(row, palette);
    TextView text = (TextView)row.findViewById(R.id.clipboard_pin_text);
    if (text != null)
      text.setTextColor(palette.colorLabel);
    tint_clipboard_button(row.findViewById(R.id.clipboard_pin_paste),
        palette.colorLabel);
    tint_clipboard_button(row.findViewById(R.id.clipboard_pin_remove),
        palette.colorLabel);
  }

  private static void style_clipboard_row_background(View row,
      ThemePalette palette)
  {
    Context ctx = row.getContext();
    GradientDrawable shape = new GradientDrawable();
    shape.setShape(GradientDrawable.RECTANGLE);
    shape.setColor(palette.colorKey);
    shape.setCornerRadius(dp(ctx, 12f));
    Drawable inset = new InsetDrawable(shape, dp(ctx, 8), dp(ctx, 4),
        dp(ctx, 8), dp(ctx, 4));
    row.setBackground(inset);
  }

  private static void tint_clipboard_button(View view, int color)
  {
    if (view == null)
      return;
    view.setBackgroundTintList(ColorStateList.valueOf(color));
  }

  /** Applies the active keyboard palette to the in-keyboard voice pane. */
  public static void style_voice_pane(View pane, Config config)
  {
    if (pane == null || config == null || config.themePalette == null)
      return;
    ThemePalette palette = config.themePalette;

    ColorDrawable background = new ColorDrawable(palette.colorKeyboard);
    background.setAlpha(config.keyboardOpacity);
    pane.setBackground(background);

    View title = pane.findViewById(R.id.voice_title);
    if (title instanceof TextView)
      ((TextView) title).setTextColor(palette.colorLabel);
    View status = pane.findViewById(R.id.voice_status);
    if (status instanceof TextView)
      ((TextView) status).setTextColor(palette.colorSubLabel);

    View progress = pane.findViewById(R.id.voice_progress);
    if (progress instanceof ProgressBar)
    {
      ProgressBar bar = (ProgressBar) progress;
      bar.setProgressTintList(
          ColorStateList.valueOf(palette.colorLabelActivated));
      bar.setProgressBackgroundTintList(
          ColorStateList.valueOf(with_alpha(palette.colorSubLabel, 0x40)));
    }

    style_voice_keycap(pane.findViewById(R.id.voice_stop_button), config);
    style_voice_keycap(pane.findViewById(R.id.voice_cancel_button), config);
  }

  private static void style_voice_keycap(View view, Config config)
  {
    if (!(view instanceof Button) || config.themePalette == null)
      return;
    Button button = (Button) view;
    ThemePalette palette = config.themePalette;
    Context context = button.getContext();

    int radius = Math.round(config.customBorderRadius * dp(context, 44f));
    int stroke = Math.max(0, Math.round(config.customBorderLineWidth));

    StateListDrawable states = new StateListDrawable();
    states.addState(new int[] { android.R.attr.state_pressed },
        keycap_drawable(palette.colorKeyActivated,
            palette.keyBorderColorLeft, config.keyActivatedOpacity,
            stroke, radius));
    states.addState(new int[] {},
        keycap_drawable(palette.colorKey, palette.keyBorderColorLeft,
            config.keyOpacity, stroke, radius));

    button.setBackground(states);
    button.setBackgroundTintList(null);
    button.setTextColor(with_alpha(palette.colorLabel,
        config.labelBrightness));
    button.setTextSize(13f);
    button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    button.setAllCaps(false);
    button.setGravity(Gravity.CENTER);
    button.setIncludeFontPadding(false);
    button.setPadding(0, 0, 0, 0);
    button.setMinWidth(0);
    button.setMinimumWidth(0);
    button.setMinHeight(0);
    button.setMinimumHeight(0);
    button.setStateListAnimator(null);
  }

  private static GradientDrawable keycap_drawable(int fill_color,
      int border_color, int opacity, int stroke, int radius)
  {
    GradientDrawable shape = new GradientDrawable();
    shape.setShape(GradientDrawable.RECTANGLE);
    shape.setColor(with_alpha(fill_color, opacity));
    shape.setCornerRadius(radius);
    if (stroke > 0)
      shape.setStroke(stroke, with_alpha(border_color, opacity));
    return shape;
  }

  private static int with_alpha(int color, int alpha)
  {
    int a = Math.max(0, Math.min(255, alpha));
    return (color & 0x00FFFFFF) | (a << 24);
  }

  public static int dp(Context context, float value)
  {
    return Math.round(value
        * context.getResources().getDisplayMetrics().density);
  }
}
