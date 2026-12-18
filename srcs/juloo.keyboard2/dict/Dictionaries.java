package juloo.keyboard2.dict;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import juloo.cdict.Cdict;
import juloo.keyboard2.Config;
import juloo.keyboard2.DirectBootAwarePreferences;
import juloo.keyboard2.Logs;
import juloo.keyboard2.Utils;
import juloo.keyboard2.suggestions.Bigrams;

/** Manage and load installed dictionaries and bigram models. */
public final class Dictionaries
{
  public static synchronized Dictionaries instance(Context ctx)
  {
    if (_instance == null)
    {
      Context app = ctx.getApplicationContext();
      if (app == null)
        app = ctx;
      // Device protected storage so the installed dictionaries are known during
      // direct boot, when credential protected storage is locked.
      SharedPreferences prefs =
        DirectBootAwarePreferences.get_protected_prefs(app, "dictionaries");
      _instance = new Dictionaries(app, prefs);
    }
    return _instance;
  }

  /** Load the given dictionary and set it as the current dictionary in
      [config]. If [name] is null, unset the current dictionary. */
  public synchronized void set_current_dictionary(Config config, String name)
  {
    config.current_dictionary_name = null;
    config.current_dictionary = null;
    config.emoji_dictionary = null;
    config.current_bigrams = null;
    if (name == null)
      return;
    Cdict[] dicts = load(name);
    if (dicts == null)
      return;
    config.current_dictionary_name = name;
    config.current_dictionary = find_by_name(dicts, "main");
    config.emoji_dictionary = find_by_name(dicts, "emoji");
    config.current_bigrams = load_bigrams(name);
  }

  /** Util for finding a dictionary by name. Returns [null] if not found. */
  public static Cdict find_by_name(Cdict[] dicts, String name)
  {
    for (Cdict d : dicts)
      if (d.name.equals(name))
        return d;
    return null;
  }

  /** Load an installed dictionary. Return [null] if the requested dictionary
      is not installed or the dictionary couldn't be loaded. */
  public synchronized Cdict[] load(String dict_name)
  {
    if (_loaded_dictionaries.containsKey(dict_name))
      return _loaded_dictionaries.get(dict_name);
    Cdict[] dict = load_uncached(dict_name);
    _loaded_dictionaries.put(dict_name, dict);
    return dict;
  }

  /** Load the bigrams for an installed dictionary. Return [null] if no bigram
      model is installed or it couldn't be parsed. */
  synchronized Bigrams load_bigrams(String dict_name)
  {
    if (_loaded_bigrams.containsKey(dict_name))
      return _loaded_bigrams.get(dict_name);
    Bigrams bigrams = null;
    if (is_bigram_installed(dict_name))
      bigrams = load_bigrams_uncached(dict_name);
    _loaded_bigrams.put(dict_name, bigrams);
    return bigrams;
  }

  public synchronized Set<String> get_installed()
  {
    return new HashSet<String>(_installed_dictionaries);
  }

  public synchronized boolean is_installed(String dict_name)
  {
    return dict_name != null && _installed_dictionaries.contains(dict_name);
  }

  public synchronized boolean is_bigram_installed(String dict_name)
  {
    return dict_name != null
      && _context.getFileStreamPath(bigram_file_name(dict_name)).exists();
  }

  /** The selected dictionary for the current layout. */
  public synchronized String get_selected(Config config)
  {
    return _shared_prefs.getString(dict_selection_pref_name(config), null);
  }

  /** Set the dictionary returned by [get_selected()] for the current layout. */
  public synchronized void set_selected(Config config, String dict_name)
  {
    _shared_prefs.edit()
      .putString(dict_selection_pref_name(config), dict_name)
      .apply();
  }

  public void install(String dict_name, byte[] data) throws IOException
  {
    write_file_atomic(dict_file_name(dict_name), data);
    set_installed(dict_name);
  }

  public void install_bigrams(String dict_name, byte[] data) throws IOException
  {
    write_file_atomic(bigram_file_name(dict_name), data);
    synchronized (this)
    {
      _loaded_bigrams.remove(dict_name);
    }
  }

  /** Return the absolute path used to store the dictionary with the given
      name. Return the same result whether the dictionary is installed or not. */
  public File get_install_location(String dict_name)
  {
    return _context.getFileStreamPath(dict_file_name(dict_name));
  }

  public File get_bigrams_install_location(String dict_name)
  {
    return _context.getFileStreamPath(bigram_file_name(dict_name));
  }

  /** Declare a dictionary as installed. A dictionary file must exist at the
      path returned by [get_install_location(dict_name)]. */
  public synchronized void set_installed(String dict_name)
  {
    _installed_dictionaries.add(dict_name);
    _loaded_dictionaries.remove(dict_name);
    _loaded_bigrams.remove(dict_name);
    save();
  }

  public synchronized void uninstall(String dict_name)
  {
    delete_file(dict_file_name(dict_name));
    delete_file(bigram_file_name(dict_name));
    _installed_dictionaries.remove(dict_name);
    _loaded_dictionaries.remove(dict_name);
    _loaded_bigrams.remove(dict_name);
    save();
  }

  public synchronized void uninstall_bigrams(String dict_name)
  {
    delete_file(bigram_file_name(dict_name));
    _loaded_bigrams.remove(dict_name);
  }

  /** Private */

  Context _context;
  Set<String> _installed_dictionaries;
  SharedPreferences _shared_prefs;
  Map<String, Cdict[]> _loaded_dictionaries;
  Map<String, Bigrams> _loaded_bigrams;

  static Dictionaries _instance = null;

  static final String PREF_INSTALLED_DICTS = "installed";
  static final String PREF_SOURCE_VERSION = "dictionary_source_version";
  static final int CURRENT_SOURCE_VERSION = 2;
  static final String[] MIGRATED_V2_DICTS = { "ca", "es", "en_US", "en_GB" };

  Dictionaries(Context ctx, SharedPreferences prefs)
  {
    _context = ctx;
    _installed_dictionaries = new HashSet<String>();
    _shared_prefs = prefs;
    _loaded_dictionaries = new TreeMap<String, Cdict[]>();
    _loaded_bigrams = new TreeMap<String, Bigrams>();
    Set<String> installed = prefs.getStringSet(PREF_INSTALLED_DICTS, null);
    if (installed != null)
      _installed_dictionaries.addAll(installed);
    migrate_source_version();
  }

  void migrate_source_version()
  {
    if (_shared_prefs.getInt(PREF_SOURCE_VERSION, 0) >= CURRENT_SOURCE_VERSION)
      return;
    // Dictionaries ca/es/en_US/en_GB were replaced by the Pegoku fork which
    // ships matching bigram models. Remove the old files so auto-download
    // fetches the new dictionary and its bigrams.
    for (String dict_name : MIGRATED_V2_DICTS)
    {
      delete_file(dict_file_name(dict_name));
      delete_file(bigram_file_name(dict_name));
      _installed_dictionaries.remove(dict_name);
      _loaded_dictionaries.remove(dict_name);
      _loaded_bigrams.remove(dict_name);
    }
    _shared_prefs.edit()
      .putStringSet(PREF_INSTALLED_DICTS,
          new HashSet<String>(_installed_dictionaries))
      .putInt(PREF_SOURCE_VERSION, CURRENT_SOURCE_VERSION)
      .commit();
  }

  Cdict[] load_uncached(String dict_name)
  {
    if (!_installed_dictionaries.contains(dict_name))
      return null;
    try
    {
      FileInputStream inp = _context.openFileInput(dict_file_name(dict_name));
      try
      {
        byte[] data = Utils.read_all_bytes(inp);
        return Cdict.of_bytes(data);
      }
      finally
      {
        inp.close();
      }
    }
    catch (IOException e) { return null; }
    catch (Cdict.ConstructionError e) { return null; }
  }

  Bigrams load_bigrams_uncached(String dict_name)
  {
    try
    {
      FileInputStream inp = _context.openFileInput(bigram_file_name(dict_name));
      byte[] data;
      try
      {
        data = Utils.read_all_bytes(inp);
      }
      finally
      {
        inp.close();
      }
      return Bigrams.of_bytes(data);
    }
    catch (Exception e)
    {
      Logs.exn("Dictionaries: loading bigrams " + dict_name, e);
      return null;
    }
  }

  void write_file_atomic(String file_name, byte[] data) throws IOException
  {
    String tmp_name = file_name + ".tmp";
    File tmp = _context.getFileStreamPath(tmp_name);
    try
    {
      FileOutputStream outp = _context.openFileOutput(tmp_name,
          Context.MODE_PRIVATE);
      try
      {
        outp.write(data);
      }
      finally
      {
        outp.close();
      }
    }
    catch (IOException e)
    {
      tmp.delete();
      throw e;
    }
    File dst = _context.getFileStreamPath(file_name);
    if (!tmp.renameTo(dst))
    {
      if (dst.exists())
        dst.delete();
      if (!tmp.renameTo(dst))
      {
        tmp.delete();
        throw new IOException("Could not install " + file_name);
      }
    }
  }

  void delete_file(String file_name)
  {
    _context.deleteFile(file_name);
    _context.deleteFile(file_name + ".tmp");
  }

  synchronized void save()
  {
    _shared_prefs.edit()
      .putStringSet(PREF_INSTALLED_DICTS,
          new HashSet<String>(_installed_dictionaries))
      .commit();
  }

  static String dict_file_name(String dict_name)
  {
    return dict_name + ".dict";
  }

  static String bigram_file_name(String dict_name)
  {
    return dict_name + ".bigrams";
  }

  static String dict_selection_pref_name(Config config)
  {
    String lang_tag = (config.device_locales.default_ != null) ?
      config.device_locales.default_.lang_tag : "";
    return "selection:" + lang_tag + "-" + config.get_current_layout();
  }
}
