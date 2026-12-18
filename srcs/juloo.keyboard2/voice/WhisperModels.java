package juloo.keyboard2.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Catalog of downloadable whisper.cpp ggml model packs. Models are never
    bundled in the APK; they are hosted on Hugging Face and installed in the
    app's private files directory by [WhisperModelDownloader]. */
public final class WhisperModels
{
  public static final class Model
  {
    public final String id;
    public final String label;
    public final String summary;
    public final String url;
    public final String sha256;
    public final long sizeBytes;
    public final boolean englishOnly;

    public Model(String id, String label, String summary, String url,
        String sha256, long sizeBytes, boolean englishOnly)
    {
      this.id = id;
      this.label = label;
      this.summary = summary;
      this.url = url;
      this.sha256 = sha256;
      this.sizeBytes = sizeBytes;
      this.englishOnly = englishOnly;
    }
  }

  private static final String BASE_URL =
    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/";

  private static final List<Model> MODELS;
  static
  {
    List<Model> models = new ArrayList<Model>();
    models.add(new Model(
        "tiny_en_q5_1",
        "Tiny English (Fast)",
        "English only - 30.7 MB - fastest, low memory",
        BASE_URL + "ggml-tiny.en-q5_1.bin",
        "c77c5766f1cef09b6b7d47f21b546cbddd4157886b3b5d6d4f709e91e66c7c2b",
        32166155L,
        true));
    models.add(new Model(
        "tiny_q5_1",
        "Tiny Multilingual (Fast)",
        "About 99 languages, auto-detect - 30.7 MB - fastest, low memory",
        BASE_URL + "ggml-tiny-q5_1.bin",
        "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
        32152673L,
        false));
    models.add(new Model(
        "base_en_q5_1",
        "Base English (Balanced)",
        "English only - 56.9 MB - better accuracy, more memory",
        BASE_URL + "ggml-base.en-q5_1.bin",
        "4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f",
        59721011L,
        true));
    models.add(new Model(
        "base_q5_1",
        "Base Multilingual (Balanced)",
        "About 99 languages, auto-detect - 56.9 MB - better accuracy, more memory",
        BASE_URL + "ggml-base-q5_1.bin",
        "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
        59707625L,
        false));
    MODELS = Collections.unmodifiableList(models);
  }

  private WhisperModels() {}

  public static List<Model> all()
  {
    return MODELS;
  }

  public static Model find(String id)
  {
    if (id == null)
      return null;
    for (Model model : MODELS)
    {
      if (model.id.equals(id))
        return model;
    }
    return null;
  }
}
