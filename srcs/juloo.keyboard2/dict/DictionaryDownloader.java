package juloo.keyboard2.dict;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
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

/** Download and install dictionaries in the background. Only one download per
    dictionary can be pending at a time; failures are logged and retried on the
    next trigger. */
public final class DictionaryDownloader
{
  public interface Listener
  {
    /** Called on the main thread once [dict_name] is installed. */
    void on_dictionary_ready(String dict_name);
  }

  static final String DICT_REPO_URL =
    "https://raw.githubusercontent.com/Julow/Unexpected-Keyboard-dictionaries/refs/heads/main";

  static final Object _lock = new Object();
  static final Map<String, List<Listener>> _pending =
    new HashMap<String, List<Listener>>();
  static Handler _main_handler = null;

  /** Ensure [dict_name] is installed. If it is missing, download it in the
      background and call [listener] on the main thread when it becomes
      available. Does nothing when the dictionary is unsupported. */
  public static void ensure_installed(Context context, String dict_name,
      Listener listener)
  {
    if (dict_name == null)
      return;
    Context app_ctx = context.getApplicationContext();
    final Context app = (app_ctx != null) ? app_ctx : context;
    Resources res = app.getResources();
    if (SupportedDictionaries.get(res).find(dict_name) < 0)
      return;
    final Dictionaries dicts = Dictionaries.instance(app);
    boolean start = false;
    synchronized (_lock)
    {
      if (dicts.is_installed(dict_name))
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
    boolean installed = false;
    try
    {
      Resources res = context.getResources();
      byte[] data = fetch_dictionary(dict_name);
      validate(res, dict_name, data);
      Dictionaries.instance(context).install(dict_name, data);
      installed = true;
    }
    catch (Exception e)
    {
      Logs.exn("DictionaryDownloader: " + dict_name, e);
    }
    List<Listener> listeners;
    synchronized (_lock)
    {
      listeners = _pending.remove(dict_name);
    }
    if (installed && listeners != null)
      for (Listener l : listeners)
        notify_on_main(l, dict_name);
  }

  static byte[] fetch_dictionary(String dict_name) throws Exception
  {
    // Remote files are compressed with gzip at rest. Do not use server side
    // compression and force decompression.
    URLConnection con = url_of_dictionary(dict_name).openConnection();
    con.setConnectTimeout(15000);
    con.setReadTimeout(120000);
    con.setRequestProperty("Accept-Encoding", "identity");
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

  static void validate(Resources res, String dict_name, byte[] data)
      throws Exception
  {
    SupportedDictionaries ds = SupportedDictionaries.get(res);
    byte[] expected = ds.get_sha256(dict_name);
    if (expected == null)
      throw new Exception("Unknown dict name");
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    md.update(data);
    byte[] got = md.digest();
    if (!MessageDigest.isEqual(expected, got))
      throw new Exception("Checksum mismatch");
    Cdict.of_bytes(data); // Check that the dictionary can load.
  }

  public static URL url_of_dictionary(String dict_name)
      throws MalformedURLException
  {
    int format_version = Cdict.format_version();
    return new URL(DICT_REPO_URL + "/v" + format_version + "/" + dict_name
        + ".dict");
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
