package juloo.keyboard2.dict;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import juloo.cdict.Cdict;
import juloo.keyboard2.Logs;
import juloo.keyboard2.Utils;
import juloo.keyboard2.suggestions.Bigrams;

/** Download and install dictionaries and optional bigram models in the
    background. Only one download per dictionary can be pending at a time;
    failures are logged and retried on the next trigger. */
public final class DictionaryDownloader
{
  public interface Listener
  {
    /** Called on the main thread once [dict_name] is installed. */
    void on_dictionary_ready(String dict_name);
  }

  static final Object _lock = new Object();
  static final Map<String, List<Listener>> _pending =
    new HashMap<String, List<Listener>>();
  static Handler _main_handler = null;

  /** Ensure [dict_name] and its bigram model (if any) are installed. If
      something is missing, download it in the background and call [listener]
      on the main thread when it becomes available. Does nothing when the
      dictionary is unsupported. */
  public static void ensure_installed(Context context, String dict_name,
      Listener listener)
  {
    if (dict_name == null)
      return;
    Context app_ctx = context.getApplicationContext();
    final Context app = (app_ctx != null) ? app_ctx : context;
    Resources res = app.getResources();
    SupportedDictionaries sd = SupportedDictionaries.get(res);
    if (sd.find(dict_name) < 0)
      return;
    final Dictionaries dicts = Dictionaries.instance(app);
    boolean start = false;
    synchronized (_lock)
    {
      boolean dict_installed = dicts.is_installed(dict_name);
      boolean bigrams_missing =
        sd.has_bigrams(dict_name) && !dicts.is_bigram_installed(dict_name);
      if (dict_installed && !bigrams_missing)
      {
        notify_on_main(listener, dict_name);
        return;
      }
      List<Listener> listeners = _pending.get(dict_name);
      if (listeners == null)
      {
        listeners = new ArrayList<Listener>();
        _pending.put(dict_name, listeners);
        start = true;
      }
      if (listener != null && !listeners.contains(listener))
        listeners.add(listener);
    }
    if (start)
    {
      Thread t = new Thread(new Runnable()
          {
            public void run()
            {
              download_and_install(app, dict_name);
            }
          }, "DictionaryDownloader-" + dict_name);
      t.start();
    }
  }

  static void download_and_install(Context context, String dict_name)
  {
    Resources res = context.getResources();
    SupportedDictionaries sd = SupportedDictionaries.get(res);
    Dictionaries dicts = Dictionaries.instance(context);
    boolean notify = false;
    if (!dicts.is_installed(dict_name))
    {
      boolean dict_ok = false;
      try
      {
        byte[] data = fetch_dictionary(sd, dict_name);
        validate_dictionary(res, dict_name, data);
        dicts.install(dict_name, data);
        data = null;
        dict_ok = true;
      }
      catch (Exception e)
      {
        Logs.exn("DictionaryDownloader: " + dict_name, e);
      }
      if (dict_ok)
      {
        // A bigram failure must not discard a working dictionary.
        if (sd.has_bigrams(dict_name))
          download_bigrams(res, sd, dicts, dict_name);
        notify = true;
      }
    }
    else if (sd.has_bigrams(dict_name) && !dicts.is_bigram_installed(dict_name))
    {
      notify = download_bigrams(res, sd, dicts, dict_name);
    }
    else
    {
      notify = true;
    }
    List<Listener> listeners;
    synchronized (_lock)
    {
      listeners = _pending.remove(dict_name);
    }
    if (notify && listeners != null)
      for (Listener l : listeners)
        notify_on_main(l, dict_name);
  }

  static boolean download_bigrams(Resources res, SupportedDictionaries sd,
      Dictionaries dicts, String dict_name)
  {
    try
    {
      byte[] data = fetch_bigrams(sd, dict_name);
      validate_bigrams(res, dict_name, data);
      dicts.install_bigrams(dict_name, data);
      return true;
    }
    catch (Exception e)
    {
      Logs.exn("DictionaryDownloader: bigrams " + dict_name, e);
      return false;
    }
  }

  static byte[] fetch_dictionary(SupportedDictionaries sd, String dict_name)
      throws Exception
  {
    int index = sd.find(dict_name);
    long expected_size = (index >= 0) ? sd.size(index) : -1;
    return fetch_gzip(url_of_dictionary(dict_name, sd.repo_url(dict_name)),
        expected_size);
  }

  static byte[] fetch_bigrams(SupportedDictionaries sd, String dict_name)
      throws Exception
  {
    return fetch_gzip(url_of_bigrams(dict_name, sd.repo_url(dict_name)),
        sd.bigrams_size(dict_name));
  }

  static byte[] fetch_gzip(URL url, long expected_size) throws Exception
  {
    // Remote files are compressed with gzip at rest. Do not use server side
    // compression and force decompression.
    URLConnection con = url.openConnection();
    con.setConnectTimeout(15000);
    con.setReadTimeout(120000);
    con.setRequestProperty("Accept-Encoding", "identity");
    long size = con.getContentLength();
    if (size >= 0 && expected_size >= 0 && size != expected_size)
      throw new IOException("Unexpected size for " + url + ": " + size
          + " != " + expected_size);
    InputStream inp = new GZIPInputStream(con.getInputStream());
    try
    {
      return Utils.read_all_bytes(inp);
    }
    finally
    {
      inp.close();
    }
  }

  static void validate_dictionary(Resources res, String dict_name, byte[] data)
      throws Exception
  {
    SupportedDictionaries ds = SupportedDictionaries.get(res);
    verify_sha256(ds.get_sha256(dict_name), data);
    Cdict.of_bytes(data); // Check that the dictionary can load.
  }

  static void validate_bigrams(Resources res, String dict_name, byte[] data)
      throws Exception
  {
    SupportedDictionaries ds = SupportedDictionaries.get(res);
    verify_sha256(ds.get_bigrams_sha256(dict_name), data);
    Bigrams.of_bytes(data); // Check that the bigram model can load.
  }

  static void verify_sha256(byte[] expected, byte[] data) throws Exception
  {
    if (expected == null)
      throw new Exception("Unknown dict name");
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    md.update(data);
    byte[] got = md.digest();
    if (!MessageDigest.isEqual(expected, got))
      throw new Exception("Checksum mismatch");
  }

  /** Kept for callers relying on the upstream repository URL. */
  public static URL url_of_dictionary(String dict_name)
      throws MalformedURLException
  {
    return url_of_dictionary(dict_name, SupportedDictionaries.UPSTREAM_REPO_URL);
  }

  public static URL url_of_dictionary(String dict_name, String repo_url)
      throws MalformedURLException
  {
    int format_version = Cdict.format_version();
    return new URL(repo_url + "/v" + format_version + "/" + dict_name + ".dict");
  }

  public static URL url_of_bigrams(String dict_name, String repo_url)
      throws MalformedURLException
  {
    int format_version = Cdict.format_version();
    return new URL(repo_url + "/v" + format_version + "/" + dict_name
        + ".bigrams");
  }

  static Handler main_handler()
  {
    synchronized (_lock)
    {
      if (_main_handler == null)
        _main_handler = new Handler(Looper.getMainLooper());
      return _main_handler;
    }
  }

  static void notify_on_main(final Listener listener, final String dict_name)
  {
    if (listener == null)
      return;
    main_handler().post(new Runnable()
        {
          public void run()
          {
            listener.on_dictionary_ready(dict_name);
          }
        });
  }
}
