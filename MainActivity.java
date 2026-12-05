package com.moflixbd.app;

import android.app.PictureInPictureParams;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends BridgeActivity {
  @Override
  public void onCreate(Bundle savedInstanceState) {
    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
    registerPlugin(DlPlugin.class);
    registerPlugin(PlPlugin.class);
    super.onCreate(savedInstanceState);
    Window w = getWindow();
    int dark = 0xFF15141A;
    w.getDecorView().setBackgroundColor(dark);
    w.setStatusBarColor(dark);
    w.setNavigationBarColor(dark);
    if (Build.VERSION.SDK_INT >= 29) {
      w.setNavigationBarContrastEnforced(false);
    }
    WindowCompat.setDecorFitsSystemWindows(w, false);
    WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
    c.setAppearanceLightStatusBars(false);
    c.setAppearanceLightNavigationBars(false);
    final View content = findViewById(android.R.id.content);
    ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
      if (DlPlugin.immersive) {
        v.setPadding(0, 0, 0, 0);
      } else {
        Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
        v.setPadding(b.left, b.top, b.right, b.bottom);
      }
      return WindowInsetsCompat.CONSUMED;
    });
    ViewCompat.requestApplyInsets(content);
    final float dn = getResources().getDisplayMetrics().density;
    content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
      @Override
      public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        int w = r - l;
        int h = b - t;
        int edge = (int) (40 * dn);
        int span = (int) (200 * dn);
        int y0 = Math.max(0, (h - span) / 2);
        List<Rect> rects = new ArrayList<Rect>();
        rects.add(new Rect(0, y0, edge, y0 + span));
        rects.add(new Rect(w - edge, y0, w, y0 + span));
        ViewCompat.setSystemGestureExclusionRects(v, rects);
      }
    });
  }

  @Override
  public void onUserLeaveHint() {
    super.onUserLeaveHint();
    if (PlPlugin.autoPip && PlPlugin.wantPlay && Build.VERSION.SDK_INT >= 26) {
      try {
        enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
      } catch (Exception e) { }
    }
  }

  @Override
  public void onPictureInPictureModeChanged(boolean inPip, Configuration cfg) {
    super.onPictureInPictureModeChanged(inPip, cfg);
    try {
      getBridge().getWebView().evaluateJavascript("window.__pip&&window.__pip(" + inPip + ")", null);
    } catch (Exception e) { }
  }

  @Override
  public void onResume() {
    super.onResume();
    Window w = getWindow();
    WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
    c.setAppearanceLightStatusBars(false);
    c.setAppearanceLightNavigationBars(false);
  }
}
