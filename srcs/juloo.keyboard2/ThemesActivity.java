package juloo.keyboard2;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

public class ThemesActivity extends ThemeUiActivity
{
  private SharedPreferences _prefs;
  private LinearLayout _list;
  private LayoutInflater _inflater;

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
    setContentView(R.layout.themes_activity);
    _list = (LinearLayout)findViewById(R.id.theme_list);
    _inflater = LayoutInflater.from(this);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    refresh_list();
  }

  public void addTheme(View _btn)
  {
    if (_prefs == null)
      return;
    open_screen(new Intent(this, ThemeEditorActivity.class));
  }

  private void refresh_list()
  {
    if (_list == null || _prefs == null)
      return;
    _list.removeAllViews();
    String selected_id = ThemeStore.selectedId(_prefs);
    List<ThemePalette> custom = ThemeStore.loadCustom(_prefs);
    if (!custom.isEmpty())
    {
      add_section(R.string.theme_section_custom);
      for (ThemePalette p : custom)
        add_card(p, selected_id);
    }
    add_section(R.string.theme_section_builtin);
    add_system_card(selected_id);
    for (ThemePalette p : ThemeStore.builtinThemes(this))
      add_card(p, selected_id);
  }

  private void add_section(int title_res)
  {
    TextView section = (TextView)_inflater.inflate(R.layout.theme_section, _list,
        false);
    section.setText(title_res);
    _list.addView(section);
  }

  private void add_system_card(String selected_id)
  {
    View card = _inflater.inflate(R.layout.theme_system_card, _list, false);
    ImageView check = (ImageView)card.findViewById(R.id.theme_selected);
    boolean is_selected = ThemeStore.SYSTEM_THEME_ID.equals(selected_id);
    check.setVisibility(is_selected ? View.VISIBLE : View.GONE);
    card.setOnClickListener(new View.OnClickListener()
    {
      public void onClick(View _v)
      {
        select_system();
      }
    });
    _list.addView(card);
  }

  private void select_system()
  {
    ThemeStore.selectSystem(_prefs);
    copy_prefs();
    refresh_list();
  }

  private void add_card(final ThemePalette palette, final String selected_id)
  {
    View card = _inflater.inflate(R.layout.theme_card, _list, false);
    ThemePreviewView preview =
      (ThemePreviewView)card.findViewById(R.id.theme_preview);
    preview.setPalette(palette);
    TextView name = (TextView)card.findViewById(R.id.theme_name);
    name.setText(ThemeStore.displayName(this, palette));
    ImageView check = (ImageView)card.findViewById(R.id.theme_selected);
    boolean is_selected = palette.id.equals(selected_id);
    check.setVisibility(is_selected ? View.VISIBLE : View.GONE);
    ImageButton edit = (ImageButton)card.findViewById(R.id.theme_edit);
    ImageButton delete = (ImageButton)card.findViewById(R.id.theme_delete);
    if (palette.isBuiltIn)
    {
      edit.setVisibility(View.GONE);
      delete.setVisibility(View.GONE);
    }
    else
    {
      edit.setVisibility(View.VISIBLE);
      delete.setVisibility(View.VISIBLE);
      edit.setOnClickListener(new View.OnClickListener()
      {
        public void onClick(View _v)
        {
          Intent intent = new Intent(ThemesActivity.this,
              ThemeEditorActivity.class);
          intent.putExtra(ThemeEditorActivity.EXTRA_THEME_ID, palette.id);
          open_screen(intent);
        }
      });
      delete.setOnClickListener(new View.OnClickListener()
      {
        public void onClick(View _v)
        {
          confirm_delete(palette);
        }
      });
    }
    card.setOnClickListener(new View.OnClickListener()
    {
      public void onClick(View _v)
      {
        select_theme(palette);
      }
    });
    _list.addView(card);
  }

  private void select_theme(ThemePalette palette)
  {
    ThemeStore.selectTheme(_prefs, palette);
    copy_prefs();
    refresh_list();
  }

  private void confirm_delete(final ThemePalette palette)
  {
    new AlertDialog.Builder(this)
      .setTitle(R.string.theme_delete_title)
      .setMessage(getString(R.string.theme_delete_message,
            ThemeStore.displayName(this, palette)))
      .setPositiveButton(R.string.theme_delete_confirm,
          new DialogInterface.OnClickListener()
          {
            public void onClick(DialogInterface _dialog, int _which)
            {
              delete_theme(palette);
            }
          })
      .setNegativeButton(android.R.string.cancel, null)
      .show();
  }

  private void delete_theme(ThemePalette palette)
  {
    ThemeStore.deleteCustom(_prefs, palette.id);
    copy_prefs();
    refresh_list();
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
