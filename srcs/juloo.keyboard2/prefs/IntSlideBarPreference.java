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
import java.math.BigInteger;
import java.util.regex.Pattern;

/*
 ** IntSlideBarPreference
 ** -
 ** Open a dialog showing a seekbar and a numeric input field
 ** -
 ** xml attrs:
 **   android:defaultValue  Default value (int)
 **   min                   min value (int)
 **   max                   max value (int)
 ** -
 ** Summary field allow to show the current value using %s flag
 */
public class IntSlideBarPreference extends DialogPreference
  implements SeekBar.OnSeekBarChangeListener
{
  private static final Pattern INTEGER_INPUT = Pattern.compile("[+-]?[0-9]+");

  private LinearLayout _layout;
  private TextView _textView;
  private EditText _valueEdit;
  private SeekBar _seekBar;

  private int _min;
  private int _max;
  private int _value;
  private boolean _updating = false;

  private String _initialSummary;

  public IntSlideBarPreference(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    CharSequence summary = getSummary();
    _initialSummary = (summary != null) ? summary.toString() : "%s";
    _textView = new TextView(context);
    _textView.setPadding(48, 40, 48, 40);
    _seekBar = new SeekBar(context);
    _seekBar.setOnSeekBarChangeListener(this);
    _min = attrs.getAttributeIntValue(null, "min", 0);
    _max = attrs.getAttributeIntValue(null, "max", 0);
    if (_max < _min)
      _max = _min;
    _value = _min;
    _seekBar.setMax(_max - _min);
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
        BigInteger parsed = parse_integer(s.toString());
        if (parsed == null)
          return;
        if (parsed.compareTo(BigInteger.valueOf(_min)) < 0
            || parsed.compareTo(BigInteger.valueOf(_max)) > 0)
          return;
        _value = parsed.intValue();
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
    int input_type = InputType.TYPE_CLASS_NUMBER;
    if (_min < 0)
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
    _valueEdit.setText(Integer.toString(_value));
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
    int value;

    if (restorePersistedValue)
      value = getPersistedInt(_min);
    else
    {
      value = (Integer)defaultValue;
      persistInt(value);
    }
    _value = clamp_value(value);
    sync_controls();
    updateText();
  }

  @Override
  protected Object onGetDefaultValue(TypedArray a, int index)
  {
    return (a.getInt(index, _min));
  }

  @Override
  protected void onDialogClosed(boolean positiveResult)
  {
    if (positiveResult)
    {
      BigInteger parsed = parse_integer(_valueEdit.getText().toString());
      _value = (parsed == null) ? clamp_value(_value) : clamp_integer(parsed);
      persistInt(_value);
    }
    else
      _value = clamp_value(getPersistedInt(_min));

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
    _valueEdit.setText(Integer.toString(_value));
    _valueEdit.setSelection(_valueEdit.getText().length());
    _updating = false;
  }

  private void updateText()
  {
    String f = String.format(_initialSummary, _value);

    _textView.setText(f);
    setSummary(f);
  }

  private int clamp_value(int value)
  {
    if (value < _min)
      return _min;
    if (value > _max)
      return _max;
    return value;
  }

  private int clamp_integer(BigInteger parsed)
  {
    if (parsed.compareTo(BigInteger.valueOf(_min)) < 0)
      return _min;
    if (parsed.compareTo(BigInteger.valueOf(_max)) > 0)
      return _max;
    return parsed.intValue();
  }

  private int progress_of_value(int value)
  {
    int progress = clamp_value(value) - _min;
    int max_progress = _max - _min;
    if (progress < 0)
      return 0;
    if (progress > max_progress)
      return max_progress;
    return progress;
  }

  private int value_of_progress(int progress)
  {
    if (progress < 0)
      progress = 0;
    int max_progress = _max - _min;
    if (progress > max_progress)
      progress = max_progress;
    return clamp_value(_min + progress);
  }

  private static BigInteger parse_integer(String text)
  {
    if (text == null)
      return null;
    String s = text.trim();
    if (!INTEGER_INPUT.matcher(s).matches())
      return null;
    try
    {
      return new BigInteger(s);
    }
    catch (NumberFormatException _e)
    {
      return null;
    }
  }

  private static int dp(Context context, int value)
  {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }
}
