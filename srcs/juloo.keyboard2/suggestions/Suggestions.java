package juloo.keyboard2.suggestions;

import java.util.ArrayList;
import java.util.Locale;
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

  /** Last word and previous word passed to [currently_typed_word]. Stored even
      while disabled so [started] can populate the suggestions immediately. */
  String _last_word = "";
  String _last_previous_word = null;

  /** Current suggestions. The best suggestion is at index [0]. */
  public String[] suggestions = new String[MAX_COUNT];
  /** Number of suggestions at the beginning of the [suggestions] array that
      are not [null]. */
  public int count = 0;
  public String emoji_suggestion = null;
  /** Whether the current suggestions are predictions unrelated to a completable
      typed word, for example the predicted next words shown when no word is
      typed or the fallback words shown when the typed word has no match. Space
      bar autocorrect must not replace the typed word in that case. */
  public boolean is_prediction = false;
  /** Number of suggestions in [suggestions]. */
  public static final int MAX_COUNT = 3;

  /** Cached top frequency words for the current dictionary. */
  Cdict _top_dict = null;
  String[] _top_words = null;

  /** Temporary candidates used when ranking in context. */
  final ArrayList<String> _cand_words = new ArrayList<String>();
  final ArrayList<Integer> _cand_costs = new ArrayList<Integer>();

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
    update_suggestions(_last_word, _last_previous_word);
    _callback.set_suggestions(this);
  }

  public void currently_typed_word(String word)
  {
    currently_typed_word(word, null);
  }

  /** [previous_word] is the word before [word] in the same phrase or [null].
      It is used to rank the suggestions when a bigrams file is installed. */
  public void currently_typed_word(String word, String previous_word)
  {
    _last_word = (word == null) ? "" : word;
    _last_previous_word = previous_word;
    _enabled = _config.editor_config.should_show_candidates_view
      && _config.suggestions_enabled;
    if (!_enabled)
    {
      clear();
      _callback.set_suggestions(this);
      return;
    }
    update_suggestions(_last_word, _last_previous_word);
    _callback.set_suggestions(this);
  }

  void update_suggestions(String word, String previous_word)
  {
    clear();
    Cdict dict = _config.current_dictionary;
    if (dict == null)
      return;
    if (word.length() == 0)
    {
      predict_next_word(dict, previous_word);
      return;
    }
    Bigrams bg = _config.current_bigrams;
    int context = (bg == null) ? -1 : context_index(bg, previous_word);
    if (context >= 0)
    {
      query_suggestions_in_context(word, bg, context);
      if (count > 0)
      {
        is_prediction = false;
        return;
      }
      // Ranking in context might find nothing, for example when the typed
      // word is not in the bigrams file. Clear any partial state before
      // falling back to the full dictionary query.
      clear();
    }
    query_suggestions(word);
  }

  /** Suggest the words that most commonly follow [previous_word] when no word
      is being typed. Falls back to top frequency words without a bigrams
      context. */
  void predict_next_word(Cdict dict, String previous_word)
  {
    Bigrams bg = _config.current_bigrams;
    int context = (bg == null) ? -1 : context_index(bg, previous_word);
    if (context >= 0)
      count = most_likely_next_words(bg, context, suggestions);
    if (count == 0)
      fill_predictions(dict);
    is_prediction = true;
  }

  /** Store the words that most commonly follow the word [context] into
      [dst], most likely first. Return the number of words stored. */
  static int most_likely_next_words(Bigrams bg, int context, String[] dst)
  {
    int max = dst.length;
    if (max == 0)
      return 0;
    int[] best = new int[max]; // Entries, sorted by increasing cost
    int n = 0;
    int end = bg.entries_start(context + 1);
    // The entries are sorted by word index, not by cost.
    for (int e = bg.entries_start(context); e < end; e++)
    {
      int c = bg.entry_cost(e);
      if (n == max && c >= bg.entry_cost(best[max - 1]))
        continue;
      int j = (n < max) ? n++ : max - 1;
      for (; j > 0 && bg.entry_cost(best[j - 1]) > c; j--)
        best[j] = best[j - 1];
      best[j] = e;
    }
    for (int i = 0; i < n; i++)
      dst[i] = bg.word(bg.entry_word(best[i]));
    for (int i = n; i < max; i++)
      dst[i] = null;
    return n;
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

  /** Penalties added to the cost of candidates depending on how they match
      the typed word. The typed word is kept unless another word is much more
      likely after the previous word. */
  static final int PENALTY_TYPED = 0;
  static final int PENALTY_DIACRITICS = 2 * Bigrams.COST_UNIT;
  static final int PENALTY_PREFIX = 3 * Bigrams.COST_UNIT;
  static final int PENALTY_TYPO = 7 * Bigrams.COST_UNIT;

  /** Like [query_suggestions] but rank the candidates by how likely they are
      after the previous word. Words that commonly follow the previous word
      are also suggested if they start like the typed word, even if they
      differ in diacritics, for example "és" for "es". */
  void query_suggestions_in_context(String typed, Bigrams bg, int context)
  {
    Cdict dict = _config.current_dictionary;
    boolean first_char_upper = Character.isUpperCase(typed.charAt(0));
    String word = apply_substitutions(typed);
    String norm = normalize(typed);
    _cand_words.clear();
    _cand_costs.clear();
    Cdict.Result r = dict.find(word);
    if (r.found)
      add_candidate(dict.word(r.index), typed, norm, bg, context);
    for (int s : dict.suffixes(r, CONTEXT_QUERY_COUNT))
      add_candidate(dict.word(s), typed, norm, bg, context);
    if (word.length() >= 3)
      for (int d : dict.distance(word, 1, CONTEXT_QUERY_COUNT))
        add_candidate(dict.word(d), typed, norm, bg, context);
    int end = bg.entries_start(context + 1);
    for (int e = bg.entries_start(context); e < end; e++)
    {
      String w = bg.word(bg.entry_word(e));
      if (normalize(w).startsWith(norm))
        add_candidate(w, typed, norm, bg, context);
    }
    // Select the best candidates. Insertion order breaks ties, which favors
    // the dictionary order.
    int i = 0;
    for (; i < MAX_COUNT && i < _cand_words.size(); i++)
    {
      int best = i;
      for (int j = i + 1; j < _cand_words.size(); j++)
        if (_cand_costs.get(j) < _cand_costs.get(best))
          best = j;
      String w = _cand_words.get(best);
      Integer c = _cand_costs.get(best);
      _cand_words.remove(best);
      _cand_costs.remove(best);
      _cand_words.add(i, w);
      _cand_costs.add(i, c);
      suggestions[i] = w;
    }
    for (int j = i; j < MAX_COUNT; j++)
      suggestions[j] = null;
    if (first_char_upper)
      capitalize_results(suggestions, i);
    emoji_suggestion = query_emoji(word);
    count = i;
    is_prediction = false;
  }

  /** Add a candidate unless already present. Its cost is how unlikely it is
      after the context word plus a penalty depending on how it matches the
      typed word. */
  void add_candidate(String w, String typed, String typed_norm, Bigrams bg,
      int context)
  {
    if (_cand_words.contains(w))
      return;
    String norm = normalize(w);
    int penalty;
    if (w.equalsIgnoreCase(typed))
      penalty = PENALTY_TYPED;
    else if (norm.equals(typed_norm))
      penalty = PENALTY_DIACRITICS;
    else if (norm.startsWith(typed_norm))
      penalty = PENALTY_PREFIX;
    else
      penalty = PENALTY_TYPO;
    _cand_words.add(w);
    _cand_costs.add(bg.cost(context, bg.find(w)) + penalty);
  }

  /** Index of the previous word in [bg] or [-1] if it can't be used as a
      context. */
  static int context_index(Bigrams bg, String prev)
  {
    if (prev == null || prev.length() == 0)
      return -1;
    int i = bg.find(prev);
    if (i < 0)
      i = bg.find(prev.toLowerCase(Locale.ROOT));
    // Elided articles like in "l'any" are not part of the context.
    int apos = prev.indexOf('\'');
    if (i < 0 && apos >= 0 && apos + 1 < prev.length())
      return context_index(bg, prev.substring(apos + 1));
    if (i < 0 || bg.entries_start(i) == bg.entries_start(i + 1))
      return -1;
    return i;
  }

  /** Lowercase and remove diacritics, using the same substitutions as the
      dictionaries. */
  static String normalize(String w)
  {
    return apply_substitutions(w.toLowerCase(Locale.ROOT));
  }

  /** Number of results queried from the dictionary when ranking in
      context. */
  static final int CONTEXT_QUERY_COUNT = 8;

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
  static String apply_substitutions(String w)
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
