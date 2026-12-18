package juloo.keyboard2.dict;

import android.content.res.Resources;
import android.util.Base64;
import java.util.Arrays;
import juloo.keyboard2.R;

/** Access arrays in [dictionaries.xml] and [bigrams.xml]. */
public class SupportedDictionaries
{
  public static final String UPSTREAM_REPO_URL =
    "https://raw.githubusercontent.com/Julow/Unexpected-Keyboard-dictionaries/refs/heads/main";
  public static final String PEGOKU_REPO_URL =
    "https://raw.githubusercontent.com/Pegoku/Unexpected-Keyboard-dictionaries/refs/heads/main";

  public String[] locales;
  public String[] names;

  Resources _res;
  // Computed on demand
  int[] _sizes = null;
  String[] _sha256 = null;
  String[] _bigram_locales = null;
  int[] _bigram_sizes = null;
  String[] _bigram_sha256 = null;

  SupportedDictionaries(Resources res)
  {
    locales = res.getStringArray(R.array.dictionaries_locale);
    names = res.getStringArray(R.array.dictionaries_name);
    _res = res;
  }

  public static SupportedDictionaries get(Resources res)
  {
    if (_cached == null)
      _cached = new SupportedDictionaries(res);
    return _cached;
  }
  static SupportedDictionaries _cached = null;

  /** Find the index for a given dictionary name. Return [-1] if not found. */
  public int find(String dict_name)
  {
    if (dict_name == null)
      return -1;
    int i = Arrays.binarySearch(locales, dict_name);
    return (i < 0) ? -1 : i;
  }

  public int length() { return locales.length; }

  public String dict_name(int i) { return locales[i]; }
  public String display_name(int i) { return names[i]; }
  public int size(int i) { return get_sizes()[i]; }

  public String get_display_name(String dict_name)
  {
    int i = find(dict_name);
    return (i >= 0) ? names[i] : dict_name;
  }

  /** Base URL of the repository hosting [dict_name]. Dictionaries with bigram
      metadata come from the Pegoku fork, the others from upstream. */
  public String repo_url(String dict_name)
  {
    return has_bigrams(dict_name) ? PEGOKU_REPO_URL : UPSTREAM_REPO_URL;
  }

  /** SHA-256 hash of the dictionary in binary format. Return [null] if not
      found. */
  public byte[] get_sha256(String dict_name)
  {
    int i = find(dict_name);
    if (i < 0)
      return null;
    return Base64.decode(get_sha256s()[i], Base64.DEFAULT);
  }

  /** Whether [dict_name] has a matching bigram model. */
  public boolean has_bigrams(String dict_name)
  {
    return find_bigram(dict_name) >= 0;
  }

  /** Compressed size of the bigram model, or [-1] if none. */
  public int bigrams_size(String dict_name)
  {
    int i = find_bigram(dict_name);
    return (i < 0) ? -1 : get_bigram_sizes()[i];
  }

  /** SHA-256 hash of the uncompressed bigram model in binary format. Return
      [null] if [dict_name] has no bigram model. */
  public byte[] get_bigrams_sha256(String dict_name)
  {
    int i = find_bigram(dict_name);
    if (i < 0)
      return null;
    return Base64.decode(get_bigram_sha256s()[i], Base64.DEFAULT);
  }

  int find_bigram(String dict_name)
  {
    if (dict_name == null)
      return -1;
    int i = Arrays.binarySearch(get_bigram_locales(), dict_name);
    return (i < 0) ? -1 : i;
  }

  int[] get_sizes()
  {
    if (_sizes == null)
      _sizes = _res.getIntArray(R.array.dictionaries_size);
    return _sizes;
  }

  String[] get_sha256s()
  {
    if (_sha256 == null)
      _sha256 = _res.getStringArray(R.array.dictionaries_sha256);
    return _sha256;
  }

  String[] get_bigram_locales()
  {
    if (_bigram_locales == null)
      _bigram_locales = _res.getStringArray(R.array.bigrams_locale);
    return _bigram_locales;
  }

  int[] get_bigram_sizes()
  {
    if (_bigram_sizes == null)
      _bigram_sizes = _res.getIntArray(R.array.bigrams_size);
    return _bigram_sizes;
  }

  String[] get_bigram_sha256s()
  {
    if (_bigram_sha256 == null)
      _bigram_sha256 = _res.getStringArray(R.array.bigrams_sha256);
    return _bigram_sha256;
  }
}
