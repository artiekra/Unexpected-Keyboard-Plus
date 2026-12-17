package juloo.keyboard2;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;

/** Compact hex + RGB slider color picker dialog. */
final class ColorPickerDialog
{
  interface Listener
  {
    void on_color(int color);
  }

  private ColorPickerDialog() {}

  static void show(Context context, int initial_color,
      final Listener listener)
  {
    final View content = LayoutInflater.from(context).inflate(
        R.layout.dialog_color_picker, null);
    final Controller ctrl = new Controller(context, content, initial_color);
    final AlertDialog dialog = new AlertDialog.Builder(context)
      .setTitle(R.string.theme_picker_title)
      .setView(content)
      .setPositiveButton(android.R.string.ok, null)
      .setNegativeButton(android.R.string.cancel, null)
      .create();
    dialog.setOnShowListener(new DialogInterface.OnShowListener()
    {
      public void onShow(DialogInterface _d)
      {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
          .setOnClickListener(new View.OnClickListener()
          {
            public void onClick(View _v)
            {
              Integer parsed = ThemeStore.parse_color(
                  ctrl._hex.getText().toString());
              if (parsed == null)
              {
                ctrl._hex.setError(context.getString(
                      R.string.theme_invalid_hex));
                return;
              }
              ctrl._hex.setError(null);
              listener.on_color(parsed.intValue());
              dialog.dismiss();
            }
          });
      }
    });
    dialog.show();
  }

  private static class Controller
  {
    final Context _context;
    final EditText _hex;
    final View _preview;
    final SeekBar _red;
    final SeekBar _green;
    final SeekBar _blue;
    final TextView _red_value;
    final TextView _green_value;
    final TextView _blue_value;
    int _color;
    boolean _updating = false;

    Controller(Context context, View content, int initial_color)
    {
      _context = context;
      _hex = (EditText)content.findViewById(R.id.color_picker_hex);
      _preview = content.findViewById(R.id.color_picker_preview);
      _red = (SeekBar)content.findViewById(R.id.color_picker_red_seek);
      _green = (SeekBar)content.findViewById(R.id.color_picker_green_seek);
      _blue = (SeekBar)content.findViewById(R.id.color_picker_blue_seek);
      _red_value = (TextView)content.findViewById(R.id.color_picker_red_value);
      _green_value = (TextView)content.findViewById(R.id.color_picker_green_value);
      _blue_value = (TextView)content.findViewById(R.id.color_picker_blue_value);
      _color = 0xFF000000 | (initial_color & 0x00FFFFFF);
      _red.setMax(255);
      _green.setMax(255);
      _blue.setMax(255);
      _updating = true;
      apply_color_to_views(true);
      _updating = false;

      SeekBar.OnSeekBarChangeListener listener =
        new SeekBar.OnSeekBarChangeListener()
        {
          public void onProgressChanged(SeekBar seekBar, int progress,
              boolean fromUser)
          {
            if (_updating)
              return;
            _color = 0xFF000000 | (_red.getProgress() << 16)
              | (_green.getProgress() << 8) | _blue.getProgress();
            _updating = true;
            apply_color_to_views(true);
            _updating = false;
          }
          public void onStartTrackingTouch(SeekBar seekBar) {}
          public void onStopTrackingTouch(SeekBar seekBar) {}
        };
      _red.setOnSeekBarChangeListener(listener);
      _green.setOnSeekBarChangeListener(listener);
      _blue.setOnSeekBarChangeListener(listener);
      _hex.addTextChangedListener(new TextWatcher()
      {
        public void beforeTextChanged(CharSequence s, int start, int count,
            int after) {}
        public void onTextChanged(CharSequence s, int start, int before,
            int count) {}
        public void afterTextChanged(Editable s)
        {
          if (_updating)
            return;
          Integer parsed = ThemeStore.parse_color(s.toString());
          if (parsed == null)
            return;
          _color = parsed.intValue();
          _hex.setError(null);
          _updating = true;
          apply_color_to_views(false);
          _updating = false;
        }
      });
    }

    private void apply_color_to_views(boolean update_hex)
    {
      int r = (_color >> 16) & 0xFF;
      int g = (_color >> 8) & 0xFF;
      int b = _color & 0xFF;
      _red.setProgress(r);
      _green.setProgress(g);
      _blue.setProgress(b);
      _red_value.setText(Integer.toString(r));
      _green_value.setText(Integer.toString(g));
      _blue_value.setText(Integer.toString(b));
      GradientDrawable d = new GradientDrawable();
      d.setShape(GradientDrawable.RECTANGLE);
      d.setColor(_color);
      d.setCornerRadius(dp(12f));
      d.setStroke(Math.max(1, dp(1f)),
          _context.getResources().getColor(R.color.ui_border));
      _preview.setBackground(d);
      if (update_hex)
      {
        String text = ThemeStore.color_string(_color);
        if (!text.equals(_hex.getText().toString()))
        {
          _hex.setText(text);
          _hex.setSelection(_hex.getText().length());
        }
      }
    }

    private int dp(float value)
    {
      return Math.round(value
          * _context.getResources().getDisplayMetrics().density);
    }
  }
}
