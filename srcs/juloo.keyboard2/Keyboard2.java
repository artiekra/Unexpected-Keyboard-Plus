package juloo.keyboard2;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.IBinder;
import android.text.InputType;
import android.util.Log;
import android.util.LogPrinter;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import juloo.cdict.Cdict;
import juloo.keyboard2.dict.Dictionaries;
import juloo.keyboard2.dict.DictionaryDownloader;
import juloo.keyboard2.dict.DictionaryMapping;
import juloo.keyboard2.dict.SupportedDictionaries;
import juloo.keyboard2.prefs.LayoutsPreference;
import juloo.keyboard2.suggestions.CandidatesView;
import juloo.keyboard2.suggestions.Suggestions;
import juloo.keyboard2.voice.LocalVoiceController;
import juloo.keyboard2.voice.VoiceSettings;

public class Keyboard2 extends InputMethodService
  implements SharedPreferences.OnSharedPreferenceChangeListener
{
  /** The view containing the keyboard and candidates view. */
  private ViewGroup _keyboard_container_view;
  private Keyboard2View _keyboard_layout_view;
  private CandidatesView _candidates_view;
  private Suggestions _suggestions;
  private KeyEventHandler _keyeventhandler;
  private LocalVoiceController _localVoice;
  private int _voice_bottom_inset = 0;
  /** If not 'null', the layout to use instead of [_config.current_layout]. */
  private KeyboardData _currentSpecialLayout;
  /** Layout associated with the currently selected locale. Not 'null'. */
  private KeyboardData _localeTextLayout;
  /** Installed and current locales. */
  private Dictionaries _dictionaries;
  private SharedPreferences _prefs;
  private boolean _destroyed = false;
  private ViewGroup _emojiPane = null;
  private ViewGroup _clipboard_pane = null;
  private Handler _handler;

  private Config _config;

  private final DictionaryDownloader.Listener _dictionary_listener =
    new DictionaryDownloader.Listener()
    {
      public void on_dictionary_ready(String _dict_name)
      {
        if (_destroyed || _config == null || _dictionaries == null)
          return;
        // The download just finished; do not immediately restart a failed
        // optional bigram download from inside this callback.
        refresh_current_dictionary(false);
        if (_candidates_view != null)
          refresh_candidates_view();
      }
    };

  private FoldStateTracker _foldStateTracker;

  /** Layout currently visible before it has been modified. */
  KeyboardData current_layout_unmodified()
  {
    if (_currentSpecialLayout != null)
      return _currentSpecialLayout;
    KeyboardData layout = null;
    int layout_i = _config.get_current_layout();
    if (layout_i >= _config.layouts.size())
      layout_i = 0;
    if (layout_i < _config.layouts.size())
      layout = _config.layouts.get(layout_i);
    if (layout == null)
      layout = _localeTextLayout;
    return layout;
  }

  /** Layout currently visible. */
  KeyboardData current_layout()
  {
    if (_currentSpecialLayout != null)
      return _currentSpecialLayout;
    return LayoutModifier.modify_layout(current_layout_unmodified());
  }

  void setTextLayout(int l)
  {
    _config.set_current_layout(l);
    _currentSpecialLayout = null;
    // The active dictionary depends on the current layout.
    refresh_current_dictionary();
    refresh_candidates_view();
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  void incrTextLayout(int delta)
  {
    int s = _config.layouts.size();
    setTextLayout((_config.get_current_layout() + delta + s) % s);
  }

  void setSpecialLayout(KeyboardData l)
  {
    _currentSpecialLayout = l;
    _keyboard_layout_view.setKeyboard(l);
  }

  KeyboardData loadLayout(int layout_id)
  {
    return KeyboardData.load(getResources(), layout_id);
  }

  /** Load a layout that contains a numpad. */
  KeyboardData loadNumpad(int layout_id)
  {
    return LayoutModifier.modify_numpad(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  KeyboardData loadNumericLayout()
  {
    return loadNumpad(_config.orientation_landscape ?
        R.xml.numeric_landscape : R.xml.numeric);
  }

  KeyboardData loadPinentry(int layout_id)
  {
    return LayoutModifier.modify_pinentry(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    _prefs = DirectBootAwarePreferences.get_shared_preferences(this);
    _handler = new Handler(getMainLooper());
    _foldStateTracker = new FoldStateTracker(this);
    _dictionaries = Dictionaries.instance(this);
    Config.initGlobalConfig(_prefs, getResources(),
        _foldStateTracker.isUnfolded(), _dictionaries);
    _config = Config.globalConfig();
    Receiver recvr = this.new Receiver();
    _suggestions = new Suggestions(recvr, _config);
    _keyeventhandler = new KeyEventHandler(_config, recvr, _suggestions);
    KeyValue.Stateful._handler = recvr;
    _config.handler = _keyeventhandler;
    _localVoice = createLocalVoiceController();
    _prefs.registerOnSharedPreferenceChangeListener(this);
    Logs.set_debug_logs(getResources().getBoolean(R.bool.debug_logs));
    refreshSubtypeImm();
    create_keyboard_view();
    refresh_current_dictionary();
    ClipboardHistoryService.on_startup(this, _keyeventhandler);
    _foldStateTracker.setChangedCallback(() -> { refresh_config(); });
  }

  @Override
  public void onDestroy() {
    _destroyed = true;
    if (_localVoice != null)
      _localVoice.on_destroy();
    super.onDestroy();

    _foldStateTracker.close();
  }

  private LocalVoiceController createLocalVoiceController()
  {
    return new LocalVoiceController(new LocalVoiceController.Host()
    {
      public Context getContext()
      {
        return Keyboard2.this;
      }

      public void showVoiceView(View view)
      {
        setInputView(view);
      }

      public void restoreKeyboardView()
      {
        if (_keyboard_container_view != null)
          setInputView(_keyboard_container_view);
      }

      public InputConnection getCurrentInputConnection()
      {
        return Keyboard2.this.getCurrentInputConnection();
      }

      public void insertVoiceText(String text)
      {
        if (_keyeventhandler != null)
          _keyeventhandler.send_text(text);
      }

      public void openVoiceModels()
      {
        try
        {
          Intent intent = new Intent();
          intent.setClassName(Keyboard2.this,
              "juloo.keyboard2.VoiceModelsActivity");
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          startActivity(intent);
        }
        catch (Exception e)
        {
          Toast.makeText(Keyboard2.this,
              "Could not open language packs", Toast.LENGTH_SHORT).show();
        }
      }

      public void openAppSettings()
      {
        try
        {
          Intent intent = new Intent(
              android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              android.net.Uri.fromParts("package", getPackageName(), null));
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          startActivity(intent);
        }
        catch (Exception _e)
        {
          // Nothing else to open.
        }
      }

      public void styleVoicePane(View pane)
      {
        KeyboardPaletteStyler.style_voice_pane(pane, _config);
      }

      public void applyVoiceBottomMargin(View pane)
      {
        apply_voice_bottom_margin(pane);
      }
    });
  }

  private void apply_voice_bottom_margin(final View pane)
  {
    final int base_key = R.id.voice_pane_root;
    Object stored = pane.getTag(base_key);
    final int base_padding;
    if (stored instanceof Integer)
      base_padding = (Integer) stored;
    else
    {
      base_padding = pane.getPaddingBottom();
      pane.setTag(base_key, base_padding);
    }

    int bottom = base_padding + Math.round(_config.margin_bottom)
        + _voice_bottom_inset;
    pane.setPadding(pane.getPaddingLeft(), pane.getPaddingTop(),
        pane.getPaddingRight(), bottom);

    if (VERSION.SDK_INT >= 35)
    {
      pane.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener()
      {
        public WindowInsets onApplyWindowInsets(View v, WindowInsets wi)
        {
          int inset_types = WindowInsets.Type.systemBars()
              | WindowInsets.Type.displayCutout();
          android.graphics.Insets insets = wi.getInsets(inset_types);
          _voice_bottom_inset = insets.bottom;
          Object saved = v.getTag(base_key);
          int base = (saved instanceof Integer) ? (Integer) saved
              : base_padding;
          int inset_bottom = base + Math.round(_config.margin_bottom)
              + insets.bottom;
          v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
              v.getPaddingRight(), inset_bottom);
          return WindowInsets.CONSUMED;
        }
      });
      pane.requestApplyInsets();
    }
    else
    {
      pane.setOnApplyWindowInsetsListener(null);
    }
  }

  private void create_keyboard_view()
  {
    _keyboard_container_view = (ViewGroup)inflate_view(R.layout.keyboard);
    _keyboard_layout_view = (Keyboard2View)_keyboard_container_view.findViewById(R.id.keyboard_view);
    _candidates_view = (CandidatesView)_keyboard_container_view.findViewById(R.id.candidates_view);
    apply_keyboard_background();
    if (_candidates_view != null)
      _candidates_view.apply_palette(_config.themePalette);
  }

  private void apply_keyboard_background()
  {
    ThemePalette palette = _config.themePalette;
    if (_keyboard_container_view == null || palette == null)
      return;
    ColorDrawable bg = new ColorDrawable(palette.colorKeyboard);
    bg.setAlpha(_config.keyboardOpacity);
    _keyboard_container_view.setBackground(bg);
  }

  InputMethodManager get_imm()
  {
    return (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
  }

  private void refreshSubtypeImm()
  {
    _config.shouldOfferVoiceTyping = true;
    KeyboardData default_layout = null;
    _config.device_locales = DeviceLocales.load(this);
    if (_config.device_locales.default_ != null)
    {
      String layout_name = _config.device_locales.default_.default_layout;
      if (layout_name != null)
        default_layout = LayoutsPreference.layout_of_string(getResources(), layout_name);
    }
    _config.extra_keys_subtype = _config.device_locales.extra_keys();
    if (default_layout == null)
      default_layout = loadLayout(R.xml.latn_qwerty_us);
    _localeTextLayout = default_layout;
  }

  private void refresh_current_dictionary()
  {
    refresh_current_dictionary(true);
  }

  private void refresh_current_dictionary(boolean allow_bigram_download)
  {
    DeviceLocales.Loc subtype = _config.device_locales.default_;
    String subtype_dict = (subtype != null) ? subtype.dictionary : null;
    String desired = DictionaryMapping.find_dictionary_for_layout(
        getResources(), _prefs, _config.get_current_layout(), subtype,
        Locale.getDefault());
    String dict_name = null;
    String bigram_for = null;
    if (desired != null && _dictionaries.is_installed(desired))
    {
      if (!desired.equals(_dictionaries.get_selected(_config)))
        _dictionaries.set_selected(_config, desired);
      dict_name = desired;
      if (allow_bigram_download
          && SupportedDictionaries.get(getResources()).has_bigrams(desired)
          && !_dictionaries.is_bigram_installed(desired))
        bigram_for = desired;
    }
    else if (desired != null)
    {
      DictionaryDownloader.ensure_installed(this, desired, _dictionary_listener);
    }
    else
    {
      // No dictionary matches this layout: keep an already selected or
      // current-subtype dictionary if it is available.
      String selected = _dictionaries.get_selected(_config);
      if (selected != null && _dictionaries.is_installed(selected))
        dict_name = selected;
      else if (subtype_dict != null && _dictionaries.is_installed(subtype_dict))
        dict_name = subtype_dict;
    }
    _dictionaries.set_current_dictionary(_config, dict_name);
    if (bigram_for != null)
      DictionaryDownloader.ensure_installed(this, bigram_for, _dictionary_listener);
  }

  private void refresh_candidates_view()
  {
    boolean should_show =
      _config.suggestions_enabled
      && _config.editor_config.should_show_candidates_view
      && !_config.split_layout;
    if (should_show)
    {
      _candidates_view.refresh_config(_config);
      _keyeventhandler.dictionary_changed();
    }
    _candidates_view.set_enabled(should_show);
  }

  /** Might re-create the keyboard view. [_keyboard_layout_view.setKeyboard()] and
      [setInputView()] must be called soon after. */
  private void refresh_config()
  {
    int prev_theme = _config.theme;
    String prev_signature = _config.themeSignature;
    _config.refresh(getResources(), _foldStateTracker.isUnfolded(), _dictionaries);
    // The system voice fallback may have hidden the voice key when no voice
    // IME was installed. Local whisper typing does not depend on a voice IME,
    // so always offer the key while the whisper engine is selected.
    if (VoiceSettings.usesWhisper(Config.globalPrefs()))
      _config.shouldOfferVoiceTyping = true;
    refresh_current_dictionary();
    // Refreshing the theme palette requires re-creating the views
    if (prev_theme != _config.theme || prev_signature == null
        || !prev_signature.equals(_config.themeSignature))
    {
      create_keyboard_view();
      _emojiPane = null;
      _clipboard_pane = null;
      setInputView(_keyboard_container_view);
    }
    apply_keyboard_background();
    _keyboard_layout_view.reset();
    refresh_candidates_view();
  }

  private KeyboardData refresh_special_layout()
  {
    if (_config.editor_config.numeric_layout)
    {
      switch (_config.selected_number_layout)
      {
        case PIN:
          return loadPinentry(_config.orientation_landscape ?
              R.xml.pin_landscape : R.xml.pin);
        case NUMBER:
          return loadNumericLayout();
      }
    }
    return null;
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting)
  {
    if (_localVoice != null)
      _localVoice.cancel();
    _config.editor_config.refresh(info, getResources());
    refresh_config();
    _currentSpecialLayout = refresh_special_layout();
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.started();
    setInputView(_keyboard_container_view);
    Logs.debug_startup_input_view(info, _config);
  }

  @Override
  public void setExtractViewShown(boolean shown){
      super.setExtractViewShown(false);
  }

  @Override
  public void setInputView(View v)
  {
    ViewParent parent = v.getParent();
    if (parent != null && parent instanceof ViewGroup)
      ((ViewGroup)parent).removeView(v);
    super.setInputView(v);
    updateSoftInputWindowLayoutParams();
    v.requestApplyInsets();
  }

  @Override
  public void updateFullscreenMode() {
    super.updateFullscreenMode();
    updateSoftInputWindowLayoutParams();
  }

  private void updateSoftInputWindowLayoutParams() {
    final Window window = getWindow().getWindow();
    // On API >= 35, Keyboard2View behaves as edge-to-edge
    // APIs 30 to 34 have visual artifact when edge-to-edge is enabled
    if (VERSION.SDK_INT >= 35)
    {
      WindowManager.LayoutParams wattrs = window.getAttributes();
      wattrs.layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
      // Allow to draw behind system bars
      wattrs.setFitInsetsTypes(0);
      window.setDecorFitsSystemWindows(false);
    }
    updateLayoutHeightOf(window, ViewGroup.LayoutParams.MATCH_PARENT);
    final View inputArea = window.findViewById(android.R.id.inputArea);

    updateLayoutHeightOf(
            (View) inputArea.getParent(),
            isFullscreenMode()
                    ? ViewGroup.LayoutParams.MATCH_PARENT
                    : ViewGroup.LayoutParams.WRAP_CONTENT);
    updateLayoutGravityOf((View) inputArea.getParent(), Gravity.BOTTOM);

  }

  private static void updateLayoutHeightOf(final Window window, final int layoutHeight) {
    final WindowManager.LayoutParams params = window.getAttributes();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      window.setAttributes(params);
    }
  }

  private static void updateLayoutHeightOf(final View view, final int layoutHeight) {
    final ViewGroup.LayoutParams params = view.getLayoutParams();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      view.setLayoutParams(params);
    }
  }

  private static void updateLayoutGravityOf(final View view, final int layoutGravity) {
    final ViewGroup.LayoutParams lp = view.getLayoutParams();
    if (lp instanceof LinearLayout.LayoutParams) {
      final LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    } else if (lp instanceof FrameLayout.LayoutParams) {
      final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    }
  }

  @Override
  public void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype)
  {
    refreshSubtypeImm();
    refresh_current_dictionary();
    refresh_candidates_view();
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  @Override
  public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd)
  {
    super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
    _keyeventhandler.selection_updated(oldSelStart, newSelStart, newSelEnd);
    if ((oldSelStart == oldSelEnd) != (newSelStart == newSelEnd))
      _keyboard_layout_view.set_selection_state(newSelStart != newSelEnd);
  }

  @Override
  public void onFinishInputView(boolean finishingInput)
  {
    super.onFinishInputView(finishingInput);
    if (_localVoice != null)
      _localVoice.cancel();
    _keyboard_layout_view.reset();
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting)
  {
    super.onStartInput(info, restarting);
    if (_localVoice != null)
      _localVoice.cancel();
  }

  @Override
  public void onFinishInput()
  {
    if (_localVoice != null)
      _localVoice.cancel();
    super.onFinishInput();
  }

  @Override
  public void onSharedPreferenceChanged(SharedPreferences _prefs, String _key)
  {
    if (_localVoice != null)
      _localVoice.on_prefs_changed(_prefs);
    refresh_config();
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  @Override
  public boolean onEvaluateFullscreenMode()
  {
    /* Entirely disable fullscreen mode. */
    return false;
  }

  @Override
  public boolean onEvaluateInputViewShown()
  {
    // Since Android 16, this method returns [false] for unknown reasons.
    if (super.onEvaluateInputViewShown())
      return true;
    if (getResources().getConfiguration().hardKeyboardHidden
        == Configuration.HARDKEYBOARDHIDDEN_NO
        && _config.physical_keyboard_hide)
    {
      Logs.debug("Physical keyboard is present");
      return false;
    }
    return true;
  }

  void start_activity(Class cls)
  {
    Intent intent = new Intent(this, cls);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  /** Not static */
  public class Receiver implements KeyEventHandler.IReceiver,
         KeyValue.Stateful.Symbol_provider
  {
    public void handle_event_key(KeyValue.Event ev)
    {
      switch (ev)
      {
        case CONFIG:
          start_activity(SettingsActivity.class);
          break;

        case SWITCH_TEXT:
          _currentSpecialLayout = null;
          _keyboard_layout_view.setKeyboard(current_layout());
          break;

        case SWITCH_NUMERIC:
          setSpecialLayout(loadNumericLayout());
          break;

        case SWITCH_EMOJI:
          if (_emojiPane == null)
          {
            _emojiPane = (ViewGroup)inflate_view(R.layout.emoji_pane);
            KeyboardPaletteStyler.style_emoji_pane(_emojiPane,
                _config.themePalette);
          }
          setInputView(_emojiPane);
          break;

        case SWITCH_CLIPBOARD:
          if (_clipboard_pane == null)
          {
            _clipboard_pane = (ViewGroup)inflate_view(R.layout.clipboard_pane);
            KeyboardPaletteStyler.style_clipboard_pane(_clipboard_pane,
                _config.themePalette);
          }
          setInputView(_clipboard_pane);
          break;

        case SWITCH_BACK_EMOJI:
        case SWITCH_BACK_CLIPBOARD:
          setInputView(_keyboard_container_view);
          break;

        case CHANGE_METHOD_PICKER:
          get_imm().showInputMethodPicker();
          break;

        case CHANGE_METHOD_PREV:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToLastInputMethod(getConnectionToken());
          else
            switchToPreviousInputMethod();
          break;

        case CHANGE_METHOD_NEXT:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToNextInputMethod(getConnectionToken(), false);
          else
            switchToNextInputMethod(false);
          break;

        case ACTION:
          InputConnection conn = getCurrentInputConnection();
          if (conn != null)
            conn.performEditorAction(_config.editor_config.actionId);
          break;

        case SWITCH_FORWARD:
          incrTextLayout(1);
          break;

        case SWITCH_BACKWARD:
          incrTextLayout(-1);
          break;

        case SWITCH_GREEKMATH:
          setSpecialLayout(loadNumpad(R.xml.greekmath));
          break;

        case CAPS_LOCK:
          set_shift_state(true, true);
          break;

        case SWITCH_VOICE_TYPING:
          if (_localVoice != null
              && VoiceSettings.usesWhisper(Config.globalPrefs()))
          {
            _localVoice.start(Config.globalPrefs());
            break;
          }
          if (!VoiceImeSwitcher.switch_to_voice_ime(Keyboard2.this, get_imm(),
                Config.globalPrefs()))
            _config.shouldOfferVoiceTyping = false;
          break;

        case SWITCH_VOICE_TYPING_CHOOSER:
          VoiceImeSwitcher.choose_voice_ime(Keyboard2.this, get_imm(),
              Config.globalPrefs());
          break;

        case HIDE_SELF:
          Keyboard2.this.requestHideSelf(0);
          break;

        case CHANGE_DICTIONARY:
          // Dictionaries now follow the selected layout automatically.
          break;
      }
    }

    public void set_shift_state(boolean state, boolean lock)
    {
      _keyboard_layout_view.set_shift_state(state, lock);
    }

    public void set_compose_pending(boolean pending)
    {
      _keyboard_layout_view.set_compose_pending(pending);
    }

    public void selection_state_changed(boolean selection_is_ongoing)
    {
      _keyboard_layout_view.set_selection_state(selection_is_ongoing);
    }

    public InputConnection getCurrentInputConnection()
    {
      return Keyboard2.this.getCurrentInputConnection();
    }

    public Handler getHandler()
    {
      return _handler;
    }

    public void set_suggestions(Suggestions suggestions)
    {
      _candidates_view.set_candidates(suggestions);
    }

    public String provide_stateful_key_symbol(KeyValue.Stateful q)
    {
      switch (q)
      {
        case Complete_first: return _suggestions.suggestions[0];
        case Complete_second: return _suggestions.suggestions[1];
        case Complete_third: return _suggestions.suggestions[2];
        case Complete_emoji: return _suggestions.emoji_suggestion;
      }
      return "";
    }

  }

  private IBinder getConnectionToken()
  {
    return getWindow().getWindow().getAttributes().token;
  }

  private View inflate_view(int layout)
  {
    return View.inflate(new ContextThemeWrapper(this, _config.theme), layout, null);
  }
}
