package juloo.keyboard2;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public class ThemeEditorActivity extends ThemeUiActivity
{
  static final String EXTRA_THEME_ID = "theme_id";

  private static final int[] COLOR_LABEL_RES = {
    R.string.theme_color_keyboard,
    R.string.theme_color_key,
    R.string.theme_color_pressed,
    R.string.theme_color_action,
    R.string.theme_color_space,
    R.string.theme_color_border,
    R.string.theme_color_label,
    R.string.theme_color_sublabel,
    R.string.theme_color_accent,
  };

  private SharedPreferences _prefs;
  private EditText _name_edit;
  private LinearLayout _colors_layout;
  private LayoutInflater _inflater;
  private boolean _is_edit;
  private String _theme_id;
  private int[] _colors = new int[ThemePalette.CUSTOM_COLOR_COUNT];

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    try
    {
      _prefs = PreferenceManager.getDefaultSharedPreferences(this);
    }
    catch (Exception _e)
    {
      finish();
      return;
    }
    _inflater = LayoutInflater.from(this);
    String edit_id = getIntent().getStringExtra(EXTRA_THEME_ID);
    ThemePalette existing = null;
    if (edit_id != null)
    {
      for (ThemePalette p : ThemeStore.loadCustom(_prefs))
      {
        if (edit_id.equals(p.id))
        {
          existing = p;
          break;
        }
      }
    }
    _is_edit = existing != null;
    if (_is_edit)
    {
      _theme_id = existing.id;
      _colors = ThemeStore.seedColors(existing);
    }
    else
    {
      _theme_id = ThemeStore.newCustomId();
      _colors = ThemeStore.seedColors(ThemeStore.resolve(_prefs, null));
    }
    setContentView(R.layout.theme_editor);
    int title_res = _is_edit ? R.string.theme_edit_title
      : R.string.theme_new_title;
    setTitle(title_res);
    ((TextView)findViewById(R.id.theme_editor_title)).setText(title_res);

    _name_edit = (EditText)findViewById(R.id.theme_name_input);
    _name_edit.setFilters(new InputFilter[] {
      new InputFilter.LengthFilter(60)
    });
    if (_is_edit)
    {
      _name_edit.setText(existing.name);
      _name_edit.setSelection(_name_edit.getText().length());
    }
    else
      _name_edit.setText(R.string.theme_default_name);
    _colors_layout = (LinearLayout)findViewById(R.id.theme_colors_container);
    build_color_rows();
  }

  private void build_color_rows()
  {
    for (int i = 0; i < _colors.length; i++)
    {
      final int index = i;
      View row = _inflater.inflate(R.layout.theme_color_row,
          _colors_layout, false);
      TextView label = (TextView)row.findViewById(R.id.theme_color_label);
      label.setText(COLOR_LABEL_RES[i]);
      row.setOnClickListener(new View.OnClickListener()
      {
        public void onClick(View _v)
        {
          show_color_picker(index);
        }
      });
      _colors_layout.addView(row);
      update_color_row(i);
    }
  }

  private void update_color_row(int index)
  {
    View row = _colors_layout.getChildAt(index);
    if (row == null)
      return;
    TextView hex = (TextView)row.findViewById(R.id.theme_color_hex);
    hex.setText(ThemeStore.color_string(_colors[index]));
    View swatch = row.findViewById(R.id.theme_color_swatch);
    set_swatch_color(swatch, _colors[index]);
  }

  private void set_swatch_color(View swatch, int color)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.RECTANGLE);
    d.setColor(color);
    d.setCornerRadius(dp(8f));
    d.setStroke(Math.max(1, dp(1f)),
        getResources().getColor(R.color.ui_border));
    swatch.setBackground(d);
  }

  private int dp(float value)
  {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private void show_color_picker(final int index)
  {
    ColorPickerDialog.show(this, _colors[index],
        new ColorPickerDialog.Listener()
        {
          public void on_color(int color)
          {
            _colors[index] = color;
            update_color_row(index);
          }
        });
  }

  public void saveTheme(View _btn)
  {
    if (_prefs == null)
      return;
    String name = _name_edit.getText().toString().trim();
    if (name.length() == 0)
    {
      _name_edit.setError(getString(R.string.theme_name_required));
      _name_edit.requestFocus();
      return;
    }
    _name_edit.setError(null);
    boolean was_selected = _theme_id.equals(
        _prefs.getString(ThemeStore.PREF_KEY, "clean_minimal_light"));
    ThemePalette palette = ThemeStore.createCustom(_theme_id, name, _colors);
    ThemeStore.upsertCustom(_prefs, palette);
    if (!_is_edit || was_selected)
      ThemeStore.selectTheme(_prefs, palette);
    copy_prefs();
    go_back();
  }

  private void copy_prefs()
  {
    if (_prefs == null)
      return;
    try
    {
      DirectBootAwarePreferences.copy_preferences_to_protected_storage(this,
          _prefs);
    }
    catch (Exception _e)
    {
    }
  }

  @Override
  protected void onStop()
  {
    copy_prefs();
    super.onStop();
  }
}
