package juloo.keyboard2.dict;

import android.content.SharedPreferences;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import juloo.keyboard2.DeviceLocales;
import juloo.keyboard2.Logs;
import juloo.keyboard2.R;
import juloo.keyboard2.prefs.LayoutsPreference;
import org.xmlpull.v1.XmlPullParser;

/** Resolves the dictionary matching a keyboard layout.
    The mapping is read from the subtypes declared in [res/xml/method.xml], which
    covers all supported layouts, not only the currently enabled locales. */
public final class DictionaryMapping
{
  static final String ANDROID_NS =
    "http://schemas.android.com/apk/res/android";

  static final class Subtype
  {
    final String lang_tag;
    final String ime_locale;
    final String default_layout;
    final String dictionary;

    Subtype(String lang_tag, String ime_locale, String default_layout,
        String dictionary)
    {
      this.lang_tag = lang_tag;
      this.ime_locale = ime_locale;
      this.default_layout = default_layout;
      this.dictionary = dictionary;
    }
  }

  static boolean _loaded = false;
  static List<Subtype> _all;
  static Map<String, List<Subtype>> _by_layout;

  static synchronized void ensure_loaded(Resources res)
  {
    if (_loaded)
      return;
    _all = new ArrayList<Subtype>();
    _by_layout = new HashMap<String, List<Subtype>>();
    XmlResourceParser parser = null;
    try
    {
      parser = res.getXml(R.xml.method);
      int event = parser.getEventType();
      while (event != XmlPullParser.END_DOCUMENT)
      {
        if (event == XmlPullParser.START_TAG
            && "subtype".equals(parser.getName()))
        {
          String lang_tag =
            parser.getAttributeValue(ANDROID_NS, "languageTag");
          String ime_locale =
            parser.getAttributeValue(ANDROID_NS, "imeSubtypeLocale");
          String extra =
            parser.getAttributeValue(ANDROID_NS, "imeSubtypeExtraValue");
          Map<String, String> values = parse_extra(extra);
          Subtype st = new Subtype(lang_tag, ime_locale,
              values.get("default_layout"), values.get("dictionary"));
          _all.add(st);
          if (st.default_layout != null)
          {
            List<Subtype> list = _by_layout.get(st.default_layout);
            if (list == null)
            {
              list = new ArrayList<Subtype>();
              _by_layout.put(st.default_layout, list);
            }
            list.add(st);
          }
        }
        event = parser.next();
      }
    }
    catch (Exception e)
    {
      Logs.exn("DictionaryMapping: reading method.xml", e);
    }
    finally
    {
      if (parser != null)
        parser.close();
      _loaded = true;
    }
  }

  static Map<String, String> parse_extra(String extra)
  {
    Map<String, String> values = new HashMap<String, String>();
    if (extra == null)
      return values;
    for (String part : extra.split(","))
    {
      int eq = part.indexOf('=');
      if (eq > 0)
        values.put(part.substring(0, eq).trim(),
            part.substring(eq + 1).trim());
    }
    return values;
  }

  /** Find the dictionary matching [layout_name]. [layout_name] is [null] for a
      custom layout or when the system layout has no default layout. */
  public static synchronized String find_dictionary(Resources res,
      String layout_name, String subtype_lang_tag,
      String subtype_default_layout, String subtype_dictionary,
      Locale device_locale)
  {
    ensure_loaded(res);
    SupportedDictionaries sd = SupportedDictionaries.get(res);

    // The current subtype's dictionary is authoritative when it uses the
    // selected layout.
    if (layout_name != null && layout_name.equals(subtype_default_layout)
        && supported(sd, subtype_dictionary))
      return subtype_dictionary;

    List<Subtype> candidates =
      (layout_name != null) ? _by_layout.get(layout_name) : null;
    if (candidates != null && !candidates.isEmpty())
    {
      String device_tag = (device_locale != null) ?
        device_locale.toString() : null;

      // Match the device locale among locales sharing this layout.
      String best = null;
      int best_score = 0;
      for (Subtype st : candidates)
      {
        if (!supported(sd, st.dictionary))
          continue;
        int score = locale_score(st, device_tag);
        if (score == 0)
          score = locale_score(st, subtype_lang_tag) / 2;
        if (score > best_score)
        {
          best_score = score;
          best = st.dictionary;
        }
      }
      if (best != null)
        return best;

      // The layout name often ends with its language or region, for example
      // [cyrl_jcuken_ru] or [latn_qwerty_us]. This disambiguates layouts shared
      // by multiple locales (such as Russian and Belarusian).
      best = null;
      best_score = 0;
      for (Subtype st : candidates)
      {
        if (!supported(sd, st.dictionary))
          continue;
        int score = suffix_score(layout_name, st);
        if (score > best_score)
        {
          best_score = score;
          best = st.dictionary;
        }
      }
      if (best != null)
        return best;

      // Last resort: the first locale declared in method.xml that has a
      // dictionary for this layout.
      for (Subtype st : candidates)
        if (supported(sd, st.dictionary))
          return st.dictionary;

      // The layout is known but has no dictionary. Do not pick an unrelated
      // locale dictionary.
      return supported(sd, subtype_dictionary) ? subtype_dictionary : null;
    }

    // Custom or unmapped layout: fall back to the current subtype or device
    // language dictionary.
    if (supported(sd, subtype_dictionary))
      return subtype_dictionary;
    return find_for_locale(sd, subtype_lang_tag, device_locale);
  }

  /** Resolve the dictionary for the layout at [layout_index] in the user's
      configured layout list. */
  public static String find_dictionary_for_layout(Resources res,
      SharedPreferences prefs, int layout_index, DeviceLocales.Loc subtype,
      Locale device_locale)
  {
    List<LayoutsPreference.Layout> layouts = LayoutsPreference.load_layouts(prefs);
    return find_dictionary_for_layout(res, layouts, layout_index, subtype,
        device_locale);
  }

  static String find_dictionary_for_layout(Resources res,
      List<LayoutsPreference.Layout> layouts, int layout_index,
      DeviceLocales.Loc subtype, Locale device_locale)
  {
    String subtype_layout = (subtype != null) ? subtype.default_layout : null;
    String layout_name = subtype_layout;
    if (layouts != null && !layouts.isEmpty())
    {
      if (layout_index < 0 || layout_index >= layouts.size())
        layout_index = 0;
      LayoutsPreference.Layout l = layouts.get(layout_index);
      if (l instanceof LayoutsPreference.NamedLayout)
        layout_name = ((LayoutsPreference.NamedLayout)l).name;
      else if (l instanceof LayoutsPreference.CustomLayout)
        layout_name = null;
      else // SystemLayout
        layout_name = subtype_layout;
    }
    String subtype_lang = (subtype != null) ? subtype.lang_tag : null;
    String subtype_dict = (subtype != null) ? subtype.dictionary : null;
    return find_dictionary(res, layout_name, subtype_lang, subtype_layout,
        subtype_dict, device_locale);
  }

  /** All dictionaries matched to the configured layouts, deduplicated. */
  public static List<String> find_all_dictionaries(Resources res,
      SharedPreferences prefs, DeviceLocales.Loc subtype,
      Locale device_locale)
  {
    LinkedHashSet<String> out = new LinkedHashSet<String>();
    List<LayoutsPreference.Layout> layouts = LayoutsPreference.load_layouts(prefs);
    if (layouts == null || layouts.isEmpty())
    {
      add_if_supported(res, out, find_dictionary_for_layout(res, layouts, 0,
          subtype, device_locale));
    }
    else
    {
      for (int i = 0; i < layouts.size(); i++)
        add_if_supported(res, out, find_dictionary_for_layout(res, layouts, i,
            subtype, device_locale));
    }
    return new ArrayList<String>(out);
  }

  static void add_if_supported(Resources res, LinkedHashSet<String> out,
      String dict_name)
  {
    if (dict_name != null && supported(SupportedDictionaries.get(res), dict_name))
      out.add(dict_name);
  }

  static boolean supported(SupportedDictionaries sd, String dict_name)
  {
    return dict_name != null && sd.find(dict_name) >= 0;
  }

  static String find_for_locale(SupportedDictionaries sd, String subtype_tag,
      Locale device_locale)
  {
    String device_tag = (device_locale != null) ?
      device_locale.toString() : null;
    String best = null;
    int best_score = 0;
    for (Subtype st : _all)
    {
      if (!supported(sd, st.dictionary))
        continue;
      int score = locale_score(st, device_tag);
      if (score == 0)
        score = locale_score(st, subtype_tag) / 2;
      if (score > best_score)
      {
        best_score = score;
        best = st.dictionary;
      }
    }
    return best;
  }

  static int locale_score(Subtype st, String tag)
  {
    if (tag == null)
      return 0;
    String[] target = split_locale(tag);
    if (target == null || target.length == 0 || target[0].isEmpty())
      return 0;
    int best = 0;
    best = Math.max(best, locale_score(split_locale(st.lang_tag), target, 2));
    best = Math.max(best, locale_score(split_locale(st.ime_locale), target, 1));
    best = Math.max(best, locale_score(split_locale(st.dictionary), target, 0));
    return best;
  }

  /** Add a small priority so an exact entry wins over an equivalent
      dictionary code match. */
  static int locale_score(String[] candidate, String[] target, int priority)
  {
    if (candidate == null || candidate.length == 0 || candidate[0].isEmpty())
      return 0;
    if (!candidate[0].equals(target[0]))
      return 0;
    boolean candidate_region = candidate.length > 1 && !candidate[1].isEmpty();
    boolean target_region = target.length > 1 && !target[1].isEmpty();
    if (target_region)
    {
      if (candidate_region && candidate[1].equals(target[1]))
        return 100 + priority;
      return 60 + priority;
    }
    return 70 + priority;
  }

  static int suffix_score(String layout_name, Subtype st)
  {
    int i = layout_name.lastIndexOf('_');
    if (i < 0 || i == layout_name.length() - 1)
      return 0;
    String suffix = layout_name.substring(i + 1).toLowerCase(Locale.ROOT);
    int best = 0;
    best = Math.max(best, suffix_score(split_locale(st.ime_locale), suffix));
    best = Math.max(best, suffix_score(split_locale(st.lang_tag), suffix));
    best = Math.max(best, suffix_score(split_locale(st.dictionary), suffix));
    return best;
  }

  static int suffix_score(String[] parts, String suffix)
  {
    if (parts == null || parts.length == 0)
      return 0;
    int best = 0;
    if (parts.length > 1 && parts[1].equals(suffix))
      best = 3;
    else if (parts[0].equals(suffix))
      best = 2;
    return best;
  }

  /** Split a language tag into lowercase language and region parts. */
  static String[] split_locale(String tag)
  {
    if (tag == null)
      return null;
    String normalized = tag.replace('-', '_').toLowerCase(Locale.ROOT);
    if (normalized.isEmpty())
      return null;
    return normalized.split("_");
  }
}
