package juloo.keyboard2.prefs;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import juloo.keyboard2.R;

/** Shared UI/format helpers for SlideBarPreference and IntSlideBarPreference. */
final class SliderDialogHelper
{
  private SliderDialogHelper() {}

  /**
   * Extracts the unit suffix after the first value conversion specifier.
   * For example "%s%%" -> "%", "%sdp" -> "dp", "%sms" -> "ms",
   * "(%.2fx)" -> "x", "%s" -> "".
   */
  static String unit_from_summary(String summary)
  {
    if (summary == null)
      return "";
    int i = 0;
    int len = summary.length();
    while (i < len)
    {
      if (summary.charAt(i) != '%')
      {
        i++;
        continue;
      }
      if (i + 1 < len && summary.charAt(i + 1) == '%')
      {
        // Escaped percent, not a value conversion.
        i += 2;
        continue;
      }
      int j = parse_conversion_end(summary, i);
      if (j > 0)
      {
        String suffix = summary.substring(j).replace("%%", "%").trim();
        while (suffix.endsWith(")") || suffix.endsWith("]")
            || suffix.endsWith("}"))
          suffix = suffix.substring(0, suffix.length() - 1).trim();
        return suffix;
      }
      i++;
    }
    return "";
  }

  /**
   * Returns the index just after the conversion specifier starting at [start],
   * or -1 if it is not a valid value conversion.
   */
  private static int parse_conversion_end(String summary, int start)
  {
    int len = summary.length();
    int j = start + 1;
    if (j >= len)
      return -1;

    // Optional argument index: digits followed by '$'.
    int index_start = j;
    while (j < len && Character.isDigit(summary.charAt(j)))
      j++;
    if (j > index_start && j < len && summary.charAt(j) == '$')
      j++;
    else
      j = index_start;

    // Optional flags.
    while (j < len && "-+ #0,(<".indexOf(summary.charAt(j)) >= 0)
      j++;

    // Optional width.
    while (j < len && Character.isDigit(summary.charAt(j)))
      j++;

    // Optional precision.
    if (j < len && summary.charAt(j) == '.')
    {
      j++;
      while (j < len && Character.isDigit(summary.charAt(j)))
        j++;
    }

    if (j >= len)
      return -1;
    char conversion = summary.charAt(j);
    if (conversion == 'n')
      return -1;
    if (!Character.isLetter(conversion))
      return -1;
    return j + 1;
  }

  /**
   * Builds the horizontal input container: EditText taking the remaining
   * width, with an optional right-aligned unit label.
   */
  static LinearLayout create_input_row(Context context, EditText edit,
      String unit)
  {
    LinearLayout row = new LinearLayout(context);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setAddStatesFromChildren(true);
    row.setBackgroundResource(R.drawable.bg_input);

    LinearLayout.LayoutParams edit_params = new LinearLayout.LayoutParams(
        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    row.addView(edit, edit_params);

    TextView unit_view = new TextView(context);
    unit_view.setText(unit == null ? "" : unit);
    unit_view.setTextColor(
        context.getResources().getColor(R.color.ui_text_secondary));
    unit_view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
    unit_view.setFocusable(false);
    unit_view.setClickable(false);
    unit_view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    unit_view.setPadding(0, 0, dp(context, 14), 0);
    if (unit == null || unit.length() == 0)
      unit_view.setVisibility(View.GONE);
    else
      unit_view.setVisibility(View.VISIBLE);
    LinearLayout.LayoutParams unit_params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT);
    row.addView(unit_view, unit_params);
    return row;
  }

  private static int dp(Context context, int value)
  {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }
}
