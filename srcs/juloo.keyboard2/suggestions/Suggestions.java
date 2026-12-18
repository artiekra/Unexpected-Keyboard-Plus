package juloo.keyboard2.suggestions;

import java.util.TreeSet;
import juloo.cdict.Cdict;
import juloo.keyboard2.Config;
import juloo.keyboard2.ComposeKey;
import juloo.keyboard2.ComposeKeyData;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.KeyboardData;

/** Keep track of the word being typed and provide suggestions for
    [CandidatesView]. */
public final class Suggestions
{
  Callback _callback;
  Config _config;
  boolean _enabled;

  /** Last word passed to [currently_typed_word]. Stored even while disabled so
      [started] can populate the suggestions immediately. */
  String _last_word = "";

  /** Current suggestions. The best suggestion is at index [0]. */
  public String[] suggestions = new String[MAX_COUNT];
  /** Number of suggestions at the beginning of the [suggestions] array that
      are not [null]. */
  public int count = 0;
  public String emoji_suggestion = null;
  /** Whether the current suggestions are predictions unrelated to a completable
      typed word, for example the top frequency words shown when no word is
      typed or when the typed word has no match. Space bar autocorrect must not
      replace the typed word in that case. */
  public boolean is_prediction = false;
  /** Number of suggestions in [suggestions]. */
  public static final int MAX_COUNT = 3;

  /** Cached top frequency words for the current dictionary. */
  Cdict _top_dict = null;
  String[] _top_words = null;

  public Suggestions(Callback c, Config conf)
  {
    _callback = c;
    _config = conf;
  }

  public void started()
  {
    _enabled = _config.editor_config.should_show_candidates_view
      && _config.suggestions_enabled;
    if (!_enabled)
    {
      clear();
      _callback.set_suggestions(this);
      return;
    }
    update_suggestions(_last_word);
    _callback.set_suggestions(this);
  }

  public void currently_typed_word(String word)
  {
    _last_word = (word == null) ? "" : word;
    _enabled = _config.editor_config.should_show_candidates_view
      && _config.suggestions_enabled;
    if (!_enabled)
    {
      clear();
      _callback.set_suggestions(this);
      return;
    }
    update_suggestions(_last_word);
    _callback.set_suggestions(this);
  }

  void update_suggestions(String word)
  {
    clear();
    Cdict dict = _config.current_dictionary;
    if (dict == null)
      return;
    if (word.length() == 0)
    {
      fill_predictions(dict);
      is_prediction = true;
      return;
    }
    query_suggestions(word);
  }

  void clear()
  {
    count = 0;
    is_prediction = false;
    for (int i = 0; i < MAX_COUNT; i++)
      suggestions[i] = null;
    emoji_suggestion = null;
  }

  int query_suggestions(String word)
  {
    Cdict dict = _config.current_dictionary;
    boolean first_char_upper = Character.isUpperCase(word.charAt(0));
    word = apply_substitutions(word);
    Cdict.Result r = dict.find(word);
    int i = 0;
    if (r.found)
      i = add_suggestion(i, dict.word(r.index));
    int[] suffixes = dict.suffixes(r, MAX_COUNT);
    // Disable distance search for small words
    int[] dist = (word.length() < 3 || i + 1 >= MAX_COUNT) ? NO_RESULTS :
      dict.distance(word, 1, MAX_COUNT);
    for (int j = 0; j < MAX_COUNT && i < MAX_COUNT; j++)
    {
      if (suffixes.length > j)
        i = add_suggestion(i, dict.word(suffixes[j]));
      if (dist.length > j && i < MAX_COUNT)
        i = add_suggestion(i, dict.word(dist[j]));
    }
    if (first_char_upper)
      capitalize_results(suggestions, i);
    count = i;
    emoji_suggestion = query_emoji(word); // word with substitutions applied
    if (count == 0)
    {
      // Never leave the suggestion bar empty on unknown words. These are
      // predictions, not completions of the typed word.
      fill_predictions(dict);
      is_prediction = true;
    }
    else
      is_prediction = false;
    return count;
  }

  int add_suggestion(int i, String s)
  {
    if (i >= MAX_COUNT || s == null || s.length() == 0)
      return i;
    for (int j = 0; j < i; j++)
    {
      if (s.equals(suggestions[j]))
        return i;
    }
    suggestions[i] = s;
    return i + 1;
  }

  void fill_predictions(Cdict dict)
  {
    String[] top = top_words(dict);
    for (int i = 0; i < top.length; i++)
    {
      if (top[i] != null)
        count = add_suggestion(count, top[i]);
    }
  }

  /** Most frequent words in the dictionary. Uses the empty prefix when the
      dictionary supports it, falling back to single character prefixes from
      the active layout for dictionaries that don't. */
  String[] top_words(Cdict dict)
  {
    if (dict == _top_dict && _top_words != null)
      return _top_words;
    String[] res = new String[MAX_COUNT];
    int n = 0;
    int[] indexes = dict.suffixes(dict.find(""), MAX_COUNT);
    for (int i = 0; i < indexes.length && n < MAX_COUNT; i++)
      n = add_unique(res, n, dict.word(indexes[i]));
    if (n == 0)
      n = fallback_top_words(dict, res);
    _top_dict = dict;
    _top_words = res;
    return res;
  }

  int fallback_top_words(Cdict dict, String[] dst)
  {
    int[] best = new int[MAX_COUNT];
    int n = 0;
    for (char c : probe_chars())
    {
      String prefix = String.valueOf(c);
      Cdict.Result r = dict.find(prefix);
      if (r.found)
        n = insert_by_freq(dict, best, n, r.index);
      int[] indexes = dict.suffixes(r, MAX_COUNT);
      for (int i = 0; i < indexes.length; i++)
        n = insert_by_freq(dict, best, n, indexes[i]);
    }
    int out = 0;
    for (int i = 0; i < n && out < MAX_COUNT; i++)
      out = add_unique(dst, out, dict.word(best[i]));
    return out;
  }

  /** Collect single character prefixes from the active layout in a
      deterministic order. Falls back to the Latin alphabet. */
  char[] probe_chars()
  {
    TreeSet<Character> chars = new TreeSet<Character>();
    if (_config.layouts != null)
    {
      int layout_index = _config.get_current_layout();
      if (layout_index >= 0 && layout_index < _config.layouts.size())
      {
        KeyboardData layout = _config.layouts.get(layout_index);
        if (layout != null)
        {
          for (KeyValue kv : layout.getKeys().keySet())
          {
            if (kv.getKind() != KeyValue.Kind.Char)
              continue;
            char c = kv.getChar();
            if (Character.isLetterOrDigit(c))
            {
              chars.add(Character.toLowerCase(c));
              chars.add(c);
            }
          }
        }
      }
    }
    if (chars.isEmpty())
    {
      for (char c = 'a'; c <= 'z'; c++)
        chars.add(c);
    }
    char[] res = new char[chars.size()];
    int i = 0;
    for (Character c : chars)
      res[i++] = c.charValue();
    return res;
  }

  static int insert_by_freq(Cdict dict, int[] best, int n, int index)
  {
    for (int i = 0; i < n; i++)
    {
      if (best[i] == index)
        return n;
    }
    int freq = dict.freq(index);
    int pos = n;
    for (int i = 0; i < n; i++)
    {
      if (freq > dict.freq(best[i]))
      {
        pos = i;
        break;
      }
    }
    if (n < MAX_COUNT)
    {
      for (int i = n; i > pos; i--)
        best[i] = best[i - 1];
      best[pos] = index;
      return n + 1;
    }
    if (pos < MAX_COUNT)
    {
      for (int i = MAX_COUNT - 1; i > pos; i--)
        best[i] = best[i - 1];
      best[pos] = index;
    }
    return n;
  }

  static int add_unique(String[] dst, int n, String s)
  {
    if (n >= MAX_COUNT || s == null || s.length() == 0)
      return n;
    for (int i = 0; i < n; i++)
    {
      if (s.equals(dst[i]))
        return n;
    }
    dst[n] = s;
    return n + 1;
  }

  static void capitalize_results(String[] s, int count)
  {
    for (int i = 0; i < count; i++)
      s[i] = s[i].substring(0, 1).toUpperCase() + s[i].substring(1);
  }

  String query_emoji(String word)
  {
    Cdict dict = _config.emoji_dictionary;
    // Disable emoji suggestion for short words
    if (dict == null || word.length() < 3)
      return null;
    Cdict.Result r = dict.find(word);
    if (r.found)
      return dict.word(r.index);
    int[] s = dict.suffixes(r, 1);
    if (s.length > 0)
      return dict.word(s[0]);
    return null;
  }

  /** Apply the same substitutions that were used when building the
      dictionaries to find word aliases. This catches missing diacritics for
      example. */
  String apply_substitutions(String w)
  {
    StringBuilder b = new StringBuilder(w);
    int len = w.length();
    for (int i = 0; i < len; i++)
    {
      char r =
        ComposeKey.transform_char(ComposeKeyData.substitutions, b.charAt(i));
      if (r != 0) b.setCharAt(i, r);
    }
    return b.toString();
  }

  static final int[] NO_RESULTS = new int[0];

  public static interface Callback
  {
    public void set_suggestions(Suggestions suggestions);
  }
}
