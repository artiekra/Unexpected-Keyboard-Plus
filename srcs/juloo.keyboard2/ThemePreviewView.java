package juloo.keyboard2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/** Draws a small grid of keys to preview a ThemePalette. */
public class ThemePreviewView extends View
{
  private ThemePalette _palette;
  private final Paint _paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint _text_paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF _rect = new RectF();

  public ThemePreviewView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  public void setPalette(ThemePalette palette)
  {
    _palette = palette;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas)
  {
    super.onDraw(canvas);
    if (_palette == null || getWidth() <= 0 || getHeight() <= 0)
      return;
    ThemePalette p = _palette;
    float w = getWidth();
    float h = getHeight();
    float radius = dp(12f);
    _paint.setStyle(Paint.Style.FILL);
    _paint.setColor(p.colorKeyboard);
    _paint.setAlpha(255);
    _rect.set(0, 0, w, h);
    canvas.drawRoundRect(_rect, radius, radius, _paint);

    float pad_x = dp(10f);
    float pad_y = dp(8f);
    float gap = dp(4f);
    float row_h = (h - 2 * pad_y - 2 * gap) / 3f;
    float col_w = (w - 2 * pad_x - 3 * gap) / 4f;
    if (row_h <= 0 || col_w <= 0)
      return;

    float y = pad_y;
    String[] top = {"Q", "W", "E", "R"};
    for (int i = 0; i < top.length; i++)
    {
      draw_key(canvas, pad_x + i * (col_w + gap), y, col_w, row_h,
          p.colorKey, p.colorLabel, top[i], "" + (i + 1));
    }
    // Row 2: normal, pressed, action, normal.
    y += row_h + gap;
    draw_key(canvas, pad_x, y, col_w, row_h, p.colorKey,
        p.colorLabel, "A", "a");
    draw_key(canvas, pad_x + (col_w + gap), y, col_w, row_h,
        p.colorKeyActivated, p.colorLabelActivated, "S", "s");
    draw_key(canvas, pad_x + 2 * (col_w + gap), y, col_w, row_h,
        p.colorKeyAction, p.colorLabel, "D", "d");
    draw_key(canvas, pad_x + 3 * (col_w + gap), y, col_w, row_h,
        p.colorKey, p.colorLabel, "F", "f");
    // Row 3: two keys and a space bar over the last two columns.
    y += row_h + gap;
    draw_key(canvas, pad_x, y, col_w, row_h, p.colorKey,
        p.colorLabel, "Z", "z");
    draw_key(canvas, pad_x + col_w + gap, y, col_w, row_h,
        p.colorKey, p.colorLabel, "X", "x");
    draw_key(canvas, pad_x + 2 * (col_w + gap), y,
        col_w * 2 + gap, row_h, p.colorKeySpaceBar, p.colorLabel, "", "");
  }

  private void draw_key(Canvas canvas, float x, float y, float w, float h,
      int fill, int label_color, String label, String sublabel)
  {
    ThemePalette p = _palette;
    float density = getResources().getDisplayMetrics().density;
    float radius = Math.min(dp(8f), Math.min(w, h) * 0.28f);
    float stroke = p.keyBorderWidthDp * density;
    if (stroke <= 0f)
      stroke = 1f;
    _paint.setStyle(Paint.Style.FILL);
    _paint.setColor(fill);
    _paint.setAlpha(255);
    _rect.set(x, y, x + w, y + h);
    canvas.drawRoundRect(_rect, radius, radius, _paint);
    _paint.setStyle(Paint.Style.STROKE);
    _paint.setStrokeWidth(stroke);
    _paint.setColor(p.keyBorderColorLeft);
    float inset = stroke / 2f;
    _rect.set(x + inset, y + inset, x + w - inset, y + h - inset);
    canvas.drawRoundRect(_rect, radius, radius, _paint);

    // Main label.
    float text_size = Math.min(w, h) * 0.34f;
    _text_paint.setTypeface(Typeface.DEFAULT_BOLD);
    _text_paint.setTextAlign(Paint.Align.CENTER);
    _text_paint.setTextSize(text_size);
    _text_paint.setColor(label_color);
    _text_paint.setAlpha(255);
    if (label != null && label.length() > 0)
      canvas.drawText(label, x + w / 2f, y + h / 2f + text_size * 0.35f,
          _text_paint);

    // Secondary corner label.
    if (sublabel != null && sublabel.length() > 0)
    {
      float sub_size = Math.max(text_size * 0.55f, dp(6f));
      float pad = dp(3f);
      _text_paint.setTypeface(Typeface.DEFAULT);
      _text_paint.setTextAlign(Paint.Align.RIGHT);
      _text_paint.setTextSize(sub_size);
      _text_paint.setColor(p.colorSubLabel);
      canvas.drawText(sublabel, x + w - pad, y + pad + sub_size,
          _text_paint);
    }
  }

  private float dp(float value)
  {
    return value * getResources().getDisplayMetrics().density;
  }
}
