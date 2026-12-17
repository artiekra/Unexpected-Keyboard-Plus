package juloo.keyboard2;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Shared header/back/slide-transition behavior for theme UI activities. */
public abstract class ThemeUiActivity extends Activity
{
  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    requestWindowFeature(Window.FEATURE_NO_TITLE);
    super.onCreate(savedInstanceState);
    if (Build.VERSION.SDK_INT >= 33)
      BackCallbackRegistration.register(this);
  }

  @Override
  public void onBackPressed()
  {
    go_back();
  }

  public void goBack(View _btn)
  {
    go_back();
  }

  protected void go_back()
  {
    finish();
    overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
  }

  protected void open_screen(Intent intent)
  {
    startActivity(intent);
    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
  }

  /** Isolated so API 33+ types are only loaded on compatible devices. */
  private static class BackCallbackRegistration
  {
    static void register(final ThemeUiActivity activity)
    {
      activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
          OnBackInvokedDispatcher.PRIORITY_DEFAULT,
          new OnBackInvokedCallback()
          {
            public void onBackInvoked()
            {
              activity.go_back();
            }
          });
    }
  }
}
