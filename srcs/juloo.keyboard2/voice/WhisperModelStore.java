package juloo.keyboard2.voice;

import android.content.Context;
import java.io.File;

/** Filesystem locations and installation checks for downloaded models. */
public final class WhisperModelStore
{
  private WhisperModelStore() {}

  public static File directory(Context context)
  {
    return new File(context.getFilesDir(), "whisper");
  }

  public static File file(Context context, String id)
  {
    File dir = directory(context);
    if (id == null || !id.matches("[A-Za-z0-9_]+"))
      return new File(dir, "_invalid.bin");
    return new File(dir, id + ".bin");
  }

  public static boolean isInstalled(Context context, String id)
  {
    WhisperModels.Model model = WhisperModels.find(id);
    if (context == null || model == null)
      return false;
    File f = file(context, id);
    return f.isFile() && f.length() == model.sizeBytes;
  }

  public static long installedSize(Context context, String id)
  {
    if (context == null || WhisperModels.find(id) == null)
      return 0;
    File f = file(context, id);
    return f.isFile() ? f.length() : 0;
  }

  public static void delete(Context context, String id)
  {
    if (context == null || WhisperModels.find(id) == null)
      return;
    WhisperModelDownloader downloader = WhisperModelDownloader.get();
    if (downloader.is_downloading(id))
      downloader.cancel(id);

    File f = file(context, id);
    //noinspection ResultOfMethodCallIgnored
    f.delete();
    File part = new File(directory(context), id + ".part");
    //noinspection ResultOfMethodCallIgnored
    part.delete();
  }
}
