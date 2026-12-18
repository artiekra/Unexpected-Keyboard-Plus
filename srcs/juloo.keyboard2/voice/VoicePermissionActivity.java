package juloo.keyboard2.voice;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** Small transparent Activity used to request RECORD_AUDIO because an
    InputMethodService cannot show the runtime permission dialog itself.
    The manifest declares this non-exported with a translucent theme. */
public class VoicePermissionActivity extends Activity
{
  private static final int REQUEST_RECORD_AUDIO = 4171;

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    setTheme(android.R.style.Theme_Translucent_NoTitleBar);
    super.onCreate(savedInstanceState);
    if (Build.VERSION.SDK_INT < 23
        || checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED)
    {
      setResult(RESULT_OK);
      finish();
      return;
    }
    try
    {
      requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO },
          REQUEST_RECORD_AUDIO);
    }
    catch (RuntimeException e)
    {
      Toast.makeText(this, "Microphone permission is required for voice typing",
          Toast.LENGTH_SHORT).show();
      setResult(RESULT_CANCELED);
      finish();
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode,
      String[] permissions, int[] grantResults)
  {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode != REQUEST_RECORD_AUDIO)
    {
      setResult(RESULT_CANCELED);
      finish();
      return;
    }
    boolean granted = grantResults != null && grantResults.length > 0
        && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    Toast.makeText(this, granted
          ? "Microphone permission granted"
          : "Microphone permission is required for voice typing",
        Toast.LENGTH_SHORT).show();
    setResult(granted ? RESULT_OK : RESULT_CANCELED);
    finish();
  }
}
