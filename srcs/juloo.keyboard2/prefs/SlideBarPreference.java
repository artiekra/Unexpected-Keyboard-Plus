package juloo.keyboard2.prefs;

import android.content.Context;
import android.content.res.TypedArray;
import android.preference.DialogPreference;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import juloo.keyboard2.R;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/*
 ** SideBarPreference
 ** -
 ** Open a dialog showing a seekbar and a numeric input field
 ** -
 ** xml attrs:
 **   android:defaultValue  Default value (float)
 **   min                   min value (float)
 **   max                   max value (float)
 ** -
 ** Summary field allow to show the current value using %f or %s flag
 */
public class SlideBarPreference extends DialogPreference
  implements SeekBar.OnSeekBarChangeListener
{
  private static final int STEPS = 100;
  private static final int MAX_DECIMALS = 6;
  private static final Pattern DECIMAL_INPUT =
    Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

  private LinearLayout _layout;
  private TextView _textView;
  private EditText _valueEdit;
  private SeekBar _seekBar;

  private float _min;
  private float _max;
  private float _value;
  private boolean _updating = false;

  private String _initialSummary;

  public SlideBarPreference(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    CharSequence summary = getSummary();
    _initialSummary = (summary != null) ? summary.toString() : "%s";
    _textView = new TextView(context);
    _textView.setPadding(48, 40, 48, 40);
    _seekBar = new SeekBar(context);
    _seekBar.setOnSeekBarChangeListener(this);
    _seekBar.setMax(STEPS);
    _min = float_of_string(attrs.getAttributeValue(null, "min"));
    _value = _min;
    _max = Math.max(1f, float_of_string(attrs.getAttributeValue(null, "max")));
    _layout = new LinearLayout(getContext());
    _layout.setOrientation(LinearLayout.VERTICAL);
    _layout.addView(_textView);
    _valueEdit = create_value_edit(context);
    LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT);
    int side = dp(context, 16);
    editParams.setMargins(side, dp(context, 4), side, dp(context, 8));
    _layout.addView(_valueEdit, editParams);
    _layout.addView(_seekBar);
    _valueEdit.addTextChangedListener(new TextWatcher()
    {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) {}

      public void afterTextChanged(Editable s)
      {
        if (_updating)
          return;
        BigDecimal parsed = parse_decimal(s.toString());
        if (parsed == null)
          return;
        if (parsed.compareTo(decimal_of_float(_min)) < 0
            || parsed.compareTo(decimal_of_float(_max)) > 0)
          return;
        float value = parsed.floatValue();
        if (Float.isNaN(value) || Float.isInfinite(value))
          return;
        _value = value;
        _updating = true;
        _seekBar.setProgress(progress_of_value(_value));
        _updating = false;
        updateText();
      }
    });
  }

  private EditText create_value_edit(Context context)
  {
    EditText edit = new EditText(context);
    int input_type = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    if (_min < 0f)
      input_type |= InputType.TYPE_NUMBER_FLAG_SIGNED;
    edit.setInputType(input_type);
    edit.setSingleLine(true);
    edit.setImeOptions(EditorInfo.IME_ACTION_DONE);
    edit.setHint(R.string.pref_slider_value_hint);
    edit.setBackgroundResource(R.drawable.bg_input);
    edit.setTextColor(context.getResources().getColor(R.color.ui_text_primary));
    edit.setHintTextColor(context.getResources().getColor(R.color.ui_text_hint));
    edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
    int px = dp(context, 14);
    int py = dp(context, 10);
    edit.setPadding(px, py, px, py);
    return edit;
  }

  @Override
  public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser)
  {
    if (_updating || _valueEdit == null)
      return;
    _value = value_of_progress(progress);
    _updating = true;
    _valueEdit.setText(format_value(_value));
    _valueEdit.setSelection(_valueEdit.getText().length());
    _updating = false;
    updateText();
  }

  @Override
  public void onStartTrackingTouch(SeekBar seekBar)
  {
  }

  @Override
  public void onStopTrackingTouch(SeekBar seekBar)
  {
  }

  @Override
  protected void onSetInitialValue(boolean restorePersistedValue, Object defaultValue)
  {
    if (restorePersistedValue)
      _value = clamp_value(getPersistedFloat(_min));
    else
    {
      _value = clamp_value((Float)defaultValue);
      persistFloat(_value);
    }
    sync_controls();
    updateText();
  }

  @Override
  protected Object onGetDefaultValue(TypedArray a, int index)
  {
    return (a.getFloat(index, _min));
  }

  @Override
  protected void onDialogClosed(boolean positiveResult)
  {
    if (positiveResult)
    {
      BigDecimal parsed = parse_decimal(_valueEdit.getText().toString());
      _value = (parsed == null) ? clamp_value(_value) : clamp_decimal(parsed);
      persistFloat(_value);
    }
    else
      _value = clamp_value(getPersistedFloat(_min));

    sync_controls();
    updateText();
  }

  protected View onCreateDialogView()
  {
    ViewGroup parent = (ViewGroup)_layout.getParent();
    if (parent != null)
      parent.removeView(_layout);
    sync_controls();
    return (_layout);
  }

  private void sync_controls()
  {
    _updating = true;
    _seekBar.setProgress(progress_of_value(_value));
    _valueEdit.setText(format_value(_value));
    _valueEdit.setSelection(_valueEdit.getText().length());
    _updating = false;
  }

  private void updateText()
  {
    String f = String.format(_initialSummary, _value);

    _textView.setText(f);
    setSummary(f);
  }

  private float clamp_value(float value)
  {
    if (Float.isNaN(value))
      return _min;
    if (value < _min)
      return _min;
    if (value > _max)
      return _max;
    return value;
  }

  private float clamp_decimal(BigDecimal parsed)
  {
    BigDecimal min = decimal_of_float(_min);
    BigDecimal max = decimal_of_float(_max);
    if (parsed.compareTo(min) < 0)
      return _min;
    if (parsed.compareTo(max) > 0)
      return _max;
    return clamp_value(parsed.floatValue());
  }

  private float range()
  {
    float range = _max - _min;
    return (range > 0f) ? range : 1f;
  }

  private int progress_of_value(float value)
  {
    int progress = Math.round((clamp_value(value) - _min) * STEPS / range());
    if (progress < 0)
      return 0;
    if (progress > STEPS)
      return STEPS;
    return progress;
  }

  private float value_of_progress(int progress)
  {
    if (progress < 0)
      progress = 0;
    else if (progress > STEPS)
      progress = STEPS;
    return clamp_value(_min + Math.round(progress * range()) / (float)STEPS);
  }

  private static BigDecimal decimal_of_float(float value)
  {
    return new BigDecimal(Float.toString(value));
  }

  private static BigDecimal parse_decimal(String text)
  {
    if (text == null)
      return null;
    String s = text.trim().replace(',', '.');
    if (!DECIMAL_INPUT.matcher(s).matches())
      return null;
    if (s.endsWith("."))
      s = s + "0";
    if (s.startsWith("."))
      s = "0" + s;
    else if (s.startsWith("+."))
      s = "+0" + s.substring(1);
    else if (s.startsWith("-."))
      s = "-0" + s.substring(1);
    try
    {
      return new BigDecimal(s);
    }
    catch (NumberFormatException _e)
    {
      return null;
    }
  }

  private static String format_value(float value)
  {
    if (Float.isNaN(value) || Float.isInfinite(value))
      return "";
    if (value == 0f)
      return "0";
    BigDecimal bd = decimal_of_float(value);
    bd = bd.setScale(MAX_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros();
    String out = bd.toPlainString();
    if (out.equals("-0"))
      out = "0";
    return out;
  }

  private static int dp(Context context, int value)
  {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }

  private static float float_of_string(String str)
  {
    if (str == null)
      return (0f);
    return (Float.parseFloat(str));
  }
}
