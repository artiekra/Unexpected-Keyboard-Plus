package juloo.keyboard2.suggestions;

import android.content.Context;
import android.os.Build.VERSION;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import juloo.keyboard2.Config;
import juloo.keyboard2.KeyboardPaletteStyler;
import juloo.keyboard2.R;
import juloo.keyboard2.ThemePalette;

public class CandidatesView extends LinearLayout
{
  static final int NUM_CANDIDATES = 4;

  /** Candidates currently visible. Entries can be [null] when there are less
      than [NUM_CANDIDATES] suggestions.
      - Entries at indexes [0] to [2] are word suggestions.
      - Entry at index [3] is the emoji suggestion. */
  String[] _items = new String[NUM_CANDIDATES];

  /** Text views showing the candidates in [_items]. Text views visibility is
      set to [GONE] when there are less than [NUM_CANDIDATES] suggestions. */
  TextView[] _item_views = new TextView[NUM_CANDIDATES];

  /** Vertical dividers between the visual slots:
      left, middle, right, emoji. Each divider sits between two adjacent
      slots. */
  View[] _divider_views = new View[3];

  /** Whether the candidates view is allowed to be visible. */
  boolean _enabled = false;

  public CandidatesView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate()
  {
    super.onFinishInflate();
    setup_item_view(0, R.id.candidates_middle);
    setup_item_view(1, R.id.candidates_right);
    setup_item_view(2, R.id.candidates_left);
    setup_item_view(3, R.id.candidates_emoji);
    _divider_views[0] = findViewById(R.id.candidates_divider_left);
    _divider_views[1] = findViewById(R.id.candidates_divider_middle);
    _divider_views[2] = findViewById(R.id.candidates_divider_right);
    for (int i = 0; i < _divider_views.length; i++)
    {
      if (_divider_views[i] != null)
        _divider_views[i].setVisibility(View.GONE);
    }
    Config config = Config.globalConfig();
    if (config != null)
      apply_palette(config.themePalette);
  }

  public void apply_palette(ThemePalette palette)
  {
    if (palette == null)
      return;
    for (int i = 0; i < NUM_CANDIDATES; i++)
    {
      TextView v = _item_views[i];
      if (v == null)
        continue;
      v.setTextColor(palette.colorLabel);
      v.setBackground(null);
    }
    int divider_color =
      KeyboardPaletteStyler.suggestion_divider_color(palette);
    for (int i = 0; i < _divider_views.length; i++)
    {
      if (_divider_views[i] != null)
        _divider_views[i].setBackgroundColor(divider_color);
    }
  }

  /** Enable or disable the candidates view. When disabled, the view is always
      [GONE] regardless of its content. */
  public void set_enabled(boolean enabled)
  {
    _enabled = enabled;
    update_visibility();
  }

  private boolean has_visible_content()
  {
    for (int i = 0; i < _item_views.length; i++)
    {
      TextView v = _item_views[i];
      if (v != null && v.getVisibility() == View.VISIBLE)
        return true;
    }
    return false;
  }

  private void update_visibility()
  {
    if (!_enabled)
    {
      setVisibility(View.GONE);
      return;
    }
    setVisibility(has_visible_content() ? View.VISIBLE : View.GONE);
  }

  private void update_dividers()
  {
    // Visual order is left, middle, right, emoji.
    View[] slots = { _item_views[2], _item_views[0], _item_views[1],
      _item_views[3] };
    for (int i = 0; i < _divider_views.length; i++)
    {
      View divider = _divider_views[i];
      if (divider == null)
        continue;
      boolean visible = slots[i].getVisibility() == View.VISIBLE;
      if (visible)
      {
        visible = false;
        for (int j = i + 1; j < slots.length; j++)
        {
          if (slots[j].getVisibility() == View.VISIBLE)
          {
            visible = true;
            break;
          }
        }
      }
      divider.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
  }

  public void set_candidates(Suggestions s)
  {
    int s_count = Math.min(s.count, Suggestions.MAX_COUNT);
    for (int i = 0; i < Suggestions.MAX_COUNT; i++)
      _items[i] = (i < s_count) ? s.suggestions[i] : null;
    _items[3] = s.emoji_suggestion;
    for (int i = 0; i < _item_views.length; i++)
    {
      TextView v = _item_views[i];
      if (_items[i] != null)
      {
        v.setText(_items[i]);
        v.setVisibility(View.VISIBLE);
      }
      else
      {
        v.setVisibility(View.GONE);
      }
    }
    update_dividers();
    update_visibility();
  }

  void clear_candidates()
  {
    for (int i = 0; i < _item_views.length; i++)
    {
      _items[i] = null;
      _item_views[i].setVisibility(View.GONE);
    }
    update_dividers();
    update_visibility();
  }

  public void refresh_config(Config config)
  {
    clear_candidates();
    set_sizes(config);
    apply_palette(config.themePalette);
    update_visibility();
  }

  /** Set the compact height of the suggestion strip and the text size. */
  void set_sizes(Config config)
  {
    float row_height = config.keyboard_rows_height_pixels
      * (1 - config.key_vertical_margin);
    // Compact strip, close to the keyboard.
    int view_height = Math.max(1, (int)(row_height * 0.78f));
    ViewGroup.LayoutParams p = getLayoutParams();
    p.height = view_height;
    setLayoutParams(p);
    // Match the size of labels on the keyboard.
    float text_size = row_height * config.characterSize * config.labelTextSize;
    for (int i = 0; i < NUM_CANDIDATES; i++)
    {
      TextView v = _item_views[i];
      // Set text size and enable auto size if supported.
      if (VERSION.SDK_INT < 26)
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, text_size);
      else
        v.setAutoSizeTextTypeUniformWithConfiguration(
            (int)(text_size / 2.), (int)text_size, 1, TypedValue.COMPLEX_UNIT_PX);
    }
    int divider_height = Math.max(1, (int)(view_height * 0.65f));
    for (int i = 0; i < _divider_views.length; i++)
    {
      View divider = _divider_views[i];
      if (divider == null)
        continue;
      ViewGroup.LayoutParams dp = divider.getLayoutParams();
      dp.height = divider_height;
      divider.setLayoutParams(dp);
    }
  }

  private void setup_item_view(final int item_index, int item_id)
  {
    TextView v = (TextView)findViewById(item_id);
    v.setOnClickListener(new View.OnClickListener()
        {
          @Override
          public void onClick(View _v)
          {
            String it = _items[item_index];
            if (it != null)
              Config.globalConfig().handler.suggestion_entered(it);
          }
        });
    v.setVisibility(View.GONE);
    _item_views[item_index] = v;
  }

  /** Whether the candidates view should be shown for a given editor. */
  public static boolean should_show(EditorInfo info)
  {
    int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
    int flags = info.inputType & InputType.TYPE_MASK_FLAGS;
    switch (info.inputType & InputType.TYPE_MASK_CLASS)
    {
      case InputType.TYPE_CLASS_TEXT:
        switch (variation)
        {
          case InputType.TYPE_TEXT_VARIATION_PASSWORD:
          case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
          case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            return false;
          default:
            /* Editor requested that we don't show suggestions. Enable
               suggestions anyway when the flags [NO_SUGGESTIONS] and
               [AUTO_CORRECT] are present at the same time. This happens with
               Google Keep. */
            if ((flags &
                  (InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                   | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT))
                == InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
              return false;
            return true;
        }
      case InputType.TYPE_CLASS_NUMBER:
        // Beware of TYPE_NUMBER_VARIATION_PASSWORD
        return false;
      default: return false;
    }
  }
}
