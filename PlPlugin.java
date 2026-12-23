package com.moflixbd.app;

import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.IntentSender;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import android.content.Context;
import android.media.AudioManager;
import android.provider.Settings;
import android.app.PictureInPictureParams;
import android.content.ContentUris;
import android.content.Intent;
import android.net.TrafficStats;
import android.provider.MediaStore;
import android.util.Size;
import com.getcapacitor.PermissionState;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.util.Base64;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import java.io.ByteArrayOutputStream;
import android.database.Cursor;
import android.graphics.Color;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.util.VLCVideoLayout;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;
import androidx.activity.result.ActivityResult;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import android.media.MediaMetadataRetriever;
import java.util.HashMap;
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import android.media.MediaFormat;
import java.nio.ByteBuffer;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.video.VideoRendererEventListener;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;
import androidx.media3.ui.PlayerView;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(
  name = "Pl",
  permissions = {
    @Permission(strings = { "android.permission.READ_MEDIA_VIDEO" }, alias = "vid33"),
    @Permission(strings = { "android.permission.READ_EXTERNAL_STORAGE" }, alias = "vidOld")
  }
)
public class PlPlugin extends Plugin {

  public static volatile boolean autoPip = false;
  public static volatile boolean wantPlay = false;
  static volatile boolean vcOn = false;
  private static volatile boolean bgPlay = false;
  private ExoPlayer player;
  private PlayerView pv;
  private LoudnessEnhancer le;
  private BassBoost bb;
  private Equalizer eqz;
  private static final double[] EQF = {60, 230, 910, 3600, 14000};
  private final Object fxLock = new Object();
  private final ExecutorService fxExec = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "pl-fx");
    t.setDaemon(true);
    return t;
  });
  private int fxGen = 0;
  private int fxBoost = 100;
  private int fxBass = 0;
  private boolean fxEq = false;
  private final int[] fxB = new int[5];
  private boolean ready = false;
  private String curUri = "";
  private final List<MediaItem.SubtitleConfiguration> subs = new ArrayList<>();
  private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36";
  private static SimpleCache vcache;
  private static long vmax = 0;
  private static StandaloneDatabaseProvider dbp;

  private synchronized SimpleCache cache(long maxBytes) {
    if (vcache != null && vmax == maxBytes) return vcache;
    if (vcache != null) {
      try { vcache.release(); } catch (Exception e) { }
      vcache = null;
    }
    File dir = new File(getContext().getCacheDir(), "vcache");
    if (dbp == null) dbp = new StandaloneDatabaseProvider(getContext());
    vcache = new SimpleCache(dir, new LeastRecentlyUsedCacheEvictor(maxBytes), dbp);
    vmax = maxBytes;
    return vcache;
  }

  private long dirSize(File f) {
    File[] l = f.listFiles();
    if (l == null) return f.length();
    long s = 0;
    for (File c : l) s += c.isDirectory() ? dirSize(c) : c.length();
    return s;
  }

  private void delDir(File f) {
    File[] l = f.listFiles();
    if (l != null) for (File c : l) delDir(c);
    f.delete();
  }
  private final Handler handler = new Handler(Looper.getMainLooper());

  // ---- VLC engine (plays almost anything; used when chosen, or when ExoPlayer cannot play the file) ----
  private LibVLC vlcLib;
  private org.videolan.libvlc.MediaPlayer vlc;
  private VLCVideoLayout vlv;
  private boolean vlcTried = false;
  private boolean vlcReady = false;
  private boolean vlcWant = false;
  private boolean vlcWait = true;
  private boolean vlcSw = false;
  private int vlcGen = 0;
  private boolean vlcVout = false;
  private boolean vlcFrameSent = false;
  private boolean vlcLoop = false;
  private boolean vlcVc = false;
  private boolean vlcPauseAfter = false;
  private String subSz = "Normal";
  private String subCol = "White";
  private String subBgs = "Shadow";

  private final org.videolan.libvlc.MediaPlayer.EventListener vlcListener = new org.videolan.libvlc.MediaPlayer.EventListener() {
    @Override
    public void onEvent(final org.videolan.libvlc.MediaPlayer.Event e) {
      final int t = e.type;
      final float bf = t == org.videolan.libvlc.MediaPlayer.Event.Buffering ? e.getBuffering() : 100f;
      handler.post(new Runnable() {
        public void run() {
          if (vlc == null) return;
          if (t == org.videolan.libvlc.MediaPlayer.Event.Playing) {
            vlcWait = false;
            if (!vlcReady) {
              vlcReady = true;
              ready = true;
              notifyListeners("pl", snapV("ready"));
              vlcCheckVideo();
              vlcFx();
              if (vlcPauseAfter) {
                vlcPauseAfter = false;
                vlcWant = false;
                wantPlay = false;
                vlc.pause();
              }
            } else {
              notifyListeners("pl", snapV("state"));
            }
          } else if (t == org.videolan.libvlc.MediaPlayer.Event.Buffering) {
            boolean w = bf < 100f;
            if (w != vlcWait) {
              vlcWait = w;
              notifyListeners("pl", snapV("state"));
            }
          } else if (t == org.videolan.libvlc.MediaPlayer.Event.EndReached) {
            if (vlcLoop) {
              vlcWant = true;
              vlc.stop();
              vlc.play();
              return;
            }
            vlcWant = false;
            notifyListeners("pl", snapV("ended"));
          } else if (t == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
            JSObject o = new JSObject();
            o.put("t", "error");
            o.put("msg", "VLC engine could not play this file");
            notifyListeners("pl", o);
          } else if (t == org.videolan.libvlc.MediaPlayer.Event.ESAdded || t == org.videolan.libvlc.MediaPlayer.Event.ESSelected) {
            notifyListeners("pl", snapV("tracks"));
          } else if (t == org.videolan.libvlc.MediaPlayer.Event.Vout) {
            vlcVout = true;
            notifyListeners("pl", snapV("size"));
            vlcFrame();
          }
        }
      });
    }
  };

  // ExoPlayer tells the web layer when the first picture is on screen ("frame"), and only then the web page
  // becomes transparent. VLC never did that, so the page stayed black on top of the video (audio only).
  private void vlcFrame() {
    if (vlc == null || vlcFrameSent) return;
    vlcFrameSent = true;
    notifyListeners("pl", snapV("frame"));
  }

  private void ensureVlcView() {
    if (vlv != null) return;
    WebView wv = getBridge().getWebView();
    ViewGroup p = (ViewGroup) wv.getParent();
    vlv = new VLCVideoLayout(getContext());
    vlv.setBackgroundColor(Color.BLACK);
    vlv.setKeepScreenOn(true);
    p.addView(vlv, 0, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    vlv.setVisibility(View.GONE);
  }

  private void releaseVlc() {
    final org.videolan.libvlc.MediaPlayer p = vlc;
    final LibVLC l = vlcLib;
    vlc = null;
    vlcLib = null;
    vlcReady = false;
    vlcWant = false;
    if (p != null) {
      try {
        p.setEventListener(null);
        p.detachViews();
      } catch (Throwable t) { }
      new Thread(new Runnable() {
        public void run() {
          try { p.stop(); } catch (Throwable t) { }
          try { p.release(); } catch (Throwable t) { }
          try { if (l != null) l.release(); } catch (Throwable t) { }
        }
      }).start();
    }
    if (vlv != null) vlv.setVisibility(View.GONE);
  }

  // Some files play audio only with the VLC hardware decoder (black screen). Detect it and retry with software decoding.
  // Number of video frames VLC has really shown (read by reflection so it cannot break the build); -1 if unknown.
  private long vlcShown() {
    try {
      Object im = vlc.getClass().getMethod("getMedia").invoke(vlc);
      if (im == null) return -1;
      Class<?> ic = Class.forName("org.videolan.libvlc.interfaces.IMedia");
      try {
        Object st = ic.getMethod("getStats").invoke(im);
        if (st == null) return -1;
        return ((Number) st.getClass().getField("displayedPictures").get(st)).longValue();
      } finally {
        try { ic.getMethod("release").invoke(im); } catch (Throwable t) { }
      }
    } catch (Throwable t) {
      return -1;
    }
  }

  private void vlcCheckVideo() { vlcCheckVideo(0); }

  private void vlcCheckVideo(final int n) {
    if (vlcSw) return;
    final int gen = n == 0 ? ++vlcGen : vlcGen;
    handler.postDelayed(new Runnable() {
      public void run() {
        if (gen != vlcGen || vlc == null || vlcSw || !vlcWant) return;
        boolean bad = false, wait = false;
        try {
          if (vlc.getCurrentVideoTrack() != null) {
            long shown = vlcShown();
            if (shown < 0) bad = !vlcVout;
            else if (shown == 0) {
              if (vlc.getTime() > 2000) bad = true; else wait = true;
            }
          }
        } catch (Throwable t) { }
        if (wait && n < 4) { vlcCheckVideo(n + 1); return; }
        if (!bad) {
          vlcFrame();
          return;
        }
        long pos = Math.max(0, vlc.getTime());
        vlcSw = true;
        releaseVlc();
        try {
          startVlc(pos, true);
        } catch (Throwable x) {
          JSObject eo = new JSObject();
          eo.put("t", "error");
          eo.put("msg", "VLC engine failed: " + x);
          notifyListeners("pl", eo);
        }
      }
    }, 2500);
  }

  private void startVlc(long startMs, boolean pw) throws Exception {
    ensureView();
    ensureVlcView();
    release();
    pv.setPlayer(null);
    pv.setVisibility(View.GONE);
    vlcTried = true;
    ArrayList<String> base = new ArrayList<String>();
    base.add("--http-reconnect");
    base.add("--network-caching=" + Math.max(4000, Math.min(lBmin, 20000)));
    base.add("--file-caching=2000");
    ArrayList<String> sub = new ArrayList<String>(base);
    subOpts(sub);
    ArrayList<ArrayList<String>> tries = new ArrayList<ArrayList<String>>();
    if (vcOn) {
      ArrayList<String> full = new ArrayList<String>(sub);
      voiceOpts(full, true);
      tries.add(full);
      ArrayList<String> mini = new ArrayList<String>(sub);
      voiceOpts(mini, false);
      tries.add(mini);
    }
    tries.add(sub);
    tries.add(base);
    LibVLC lib = null;
    for (ArrayList<String> o : tries) {
      try {
        lib = new LibVLC(getContext(), o);
        break;
      } catch (Throwable t) {
        lib = null;
      }
    }
    if (lib == null) throw new Exception("VLC engine could not start");
    vlcVc = vcOn;
    vlcLib = lib;
    vlc = new org.videolan.libvlc.MediaPlayer(vlcLib);
    vlcReady = false;
    vlcVout = false;
    vlcFrameSent = false;
    vlcWait = true;
    vlcWant = true;
    vlc.setEventListener(vlcListener);
    vlv.setScaleX(1f);
    vlv.setScaleY(1f);
    vlv.setVisibility(View.VISIBLE);
    vlc.attachViews(vlv, null, true, false);
    vlc.setVideoScale(org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_BEST_FIT);
    Media m = new Media(vlcLib, Uri.parse(lUrl));
    m.setHWDecoderEnabled(!vlcSw, false);
    if (vlcSw) m.addOption(":codec=avcodec,all");
    m.addOption(":http-user-agent=" + UA);
    if (startMs > 1000) m.addOption(":start-time=" + (startMs / 1000.0));
    vlc.setMedia(m);
    m.release();
    vlc.setRate((float) lSpeed);
    vlc.play();
    wantPlay = true;
    getBridge().getWebView().setBackgroundColor(Color.TRANSPARENT);
    handler.post(tick);
  }

  // Subtitle look for the VLC engine (applied when the engine starts).
  private void subOpts(ArrayList<String> o) {
    int rel = 16;
    if ("Small".equals(subSz)) rel = 20;
    else if ("Large".equals(subSz)) rel = 12;
    else if ("Extra large".equals(subSz)) rel = 9;
    int col = 0xFFFFFF;
    if ("Yellow".equals(subCol)) col = 0xFFE066;
    else if ("Cyan".equals(subCol)) col = 0x66FFFF;
    o.add("--freetype-rel-fontsize=" + rel);
    o.add("--freetype-color=" + col);
    o.add("--freetype-background-opacity=" + ("Box".equals(subBgs) ? 200 : 0));
  }

  // Clear voice for the VLC engine: lifts quiet dialogue and softens loud effects.
  private void voiceOpts(ArrayList<String> o, boolean tuned) {
    o.add("--audio-filter=compressor");
    if (!tuned) return;
    o.add("--compressor-attack=15");
    o.add("--compressor-release=300");
    o.add("--compressor-threshold=-30");
    o.add("--compressor-ratio=3");
    o.add("--compressor-knee=6");
    o.add("--compressor-makeup-gain=10");
  }

  private static final double[] VBF = {31.25, 62.5, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
  private static final float[] VBV = {-6f, -5f, -3f, -1f, 0f, 2f, 4f, 5f, 3f, 0f};

  // Volume boost, equalizer, bass and clear voice on the VLC engine.
  private void vlcFx() {
    if (vlc == null) return;
    try { vlc.setVolume(Math.max(0, Math.min(200, fxBoost))); } catch (Throwable t) { }
    try {
      float[] a = new float[10];
      boolean any = false;
      float mx = 0f;
      for (int i = 0; i < 10; i++) {
        double v = 0;
        if (fxEq) v += gainAt(VBF[i], fxB);
        if (fxBass > 0 && i < 4) v += fxBass / 100.0 * 9.0 * (4 - i) / 4.0;
        if (vcOn) v += VBV[i];
        v = Math.max(-20, Math.min(20, v));
        a[i] = (float) v;
        if (Math.abs(v) > 0.01) any = true;
        if (v > mx) mx = (float) v;
      }
      Class<?> ec = Class.forName("org.videolan.libvlc.MediaPlayer$Equalizer");
      Object eq = null;
      if (any) {
        eq = ec.getMethod("create").invoke(null);
        ec.getMethod("setPreAmp", float.class).invoke(eq, -mx * 0.6f);
        for (int i = 0; i < 10; i++) ec.getMethod("setAmp", int.class, float.class).invoke(eq, i, a[i]);
      }
      vlc.getClass().getMethod("setEqualizer", ec).invoke(vlc, eq);
    } catch (Throwable t) { }
  }

  // The voice compressor is a LibVLC option, so changing it restarts the engine at the same spot.
  private void vlcRestart() {
    if (vlc == null) return;
    long pos = Math.max(0, vlc.getTime());
    vlcPauseAfter = !vlcWant;
    releaseVlc();
    try {
      startVlc(pos, true);
    } catch (Throwable x) {
      JSObject eo = new JSObject();
      eo.put("t", "error");
      eo.put("msg", "VLC engine failed: " + x);
      notifyListeners("pl", eo);
    }
  }

  private boolean fbOk() {
    return !vlcTried && !"HW".equals(effDec());
  }

  // Switch to the VLC engine at the given position.
  private void fallbackVlc(final long pos, final boolean sw) {
    final long p = safePos(pos);
    handler.post(new Runnable() {
      public void run() {
        try {
          if (sw) vlcSw = true;
          startVlc(p, true);
        } catch (Throwable x) {
          JSObject eo = new JSObject();
          eo.put("t", "error");
          eo.put("msg", "VLC engine failed: " + x);
          notifyListeners("pl", eo);
        }
      }
    });
  }

  private JSObject snapV(String type) {
    JSObject o = new JSObject();
    o.put("t", type);
    if (vlc == null) return o;
    long d = vlc.getLength();
    long p = Math.max(0, vlc.getTime());
    o.put("pos", p);
    o.put("dur", d < 0 ? 0 : d);
    o.put("buf", d > 0 ? Math.min(d, p + (vlcWait ? 0 : 20000)) : p);
    o.put("pw", vlcWant);
    o.put("wait", vlcWait);
    int w = 0;
    int h = 0;
    try {
      org.videolan.libvlc.interfaces.IMedia.VideoTrack vt = vlc.getCurrentVideoTrack();
      if (vt != null) {
        w = vt.width;
        h = vt.height;
      }
    } catch (Throwable t) { }
    o.put("w", w);
    o.put("h", h);
    if (!"time".equals(type)) {
      JSArray a = new JSArray();
      JSArray tx = new JSArray();
      try {
        org.videolan.libvlc.MediaPlayer.TrackDescription[] at = vlc.getAudioTracks();
        int cur = vlc.getAudioTrack();
        int i = 0;
        if (at != null) {
          for (org.videolan.libvlc.MediaPlayer.TrackDescription td : at) {
            if (td.id < 0) continue;
            JSObject x = new JSObject();
            x.put("label", td.name);
            x.put("lang", "");
            x.put("sel", td.id == cur);
            x.put("i", i++);
            a.put(x);
          }
        }
        org.videolan.libvlc.MediaPlayer.TrackDescription[] st = vlc.getSpuTracks();
        int cs = vlc.getSpuTrack();
        int j = 0;
        if (st != null) {
          for (org.videolan.libvlc.MediaPlayer.TrackDescription td : st) {
            if (td.id < 0) continue;
            JSObject x = new JSObject();
            x.put("label", td.name);
            x.put("lang", "");
            x.put("sel", td.id == cs);
            x.put("i", j++);
            tx.put(x);
          }
        }
      } catch (Throwable t) { }
      o.put("audio", a);
      o.put("text", tx);
    }
    return o;
  }

  private int vlcTrackId(boolean audio, int idx) {
    try {
      org.videolan.libvlc.MediaPlayer.TrackDescription[] ts = audio ? vlc.getAudioTracks() : vlc.getSpuTracks();
      int i = 0;
      if (ts != null) {
        for (org.videolan.libvlc.MediaPlayer.TrackDescription td : ts) {
          if (td.id < 0) continue;
          if (i++ == idx) return td.id;
        }
      }
    } catch (Throwable t) { }
    return -1;
  }

  private final Runnable tick = new Runnable() {
    public void run() {
      if (vlc != null) {
        if (!vlcFrameSent && vlcReady && (vlcVout || vlc.getTime() > 1500)) vlcFrame();
        notifyListeners("pl", snapV("time"));
        handler.postDelayed(this, 400);
        return;
      }
      if (player == null) return;
      if (player.isPlaying()) {
        long cp = player.getCurrentPosition();
        goodPos = cp;
        if (heal > 0 && cp - healBase > 20000) heal = 0;
      }
      notifyListeners("pl", snap("time"));
      handler.postDelayed(this, 400);
    }
  };

  private final Player.Listener listener = new Player.Listener() {
    @Override
    public void onPlaybackStateChanged(int s) {
      if (s == Player.STATE_READY && !ready) {
        ready = true;
        notifyListeners("pl", snap("ready"));
      } else if (s == Player.STATE_ENDED) {
        long d = player == null ? C.TIME_UNSET : player.getDuration();
        long p = player == null ? 0 : player.getCurrentPosition();
        if (player != null && d != C.TIME_UNSET && d > 0 && p < d - 15000 && heal < 2) {
          long at = (seekTarget > 0 && System.currentTimeMillis() - seekAt < 20000) ? seekTarget : Math.max(goodPos, p);
          healAt(at);
          return;
        }
        if (player != null && d != C.TIME_UNSET && d > 0 && p < d - 15000 && fbOk()) {
          fallbackVlc((seekTarget > 0 && System.currentTimeMillis() - seekAt < 20000) ? seekTarget : Math.max(goodPos, p), false);
          return;
        }
        notifyListeners("pl", snap("ended"));
      } else {
        notifyListeners("pl", snap("state"));
      }
    }

    @Override
    public void onPlayWhenReadyChanged(boolean pw, int reason) {
      wantPlay = pw;
    }

    @Override
    public void onIsPlayingChanged(boolean p) {
      notifyListeners("pl", snap("time"));
    }

    @Override
    public void onVideoSizeChanged(VideoSize vs) {
      notifyListeners("pl", snap("size"));
    }

    @Override
    public void onTracksChanged(Tracks t) {
      skipBad(t);
      if (player != null && fbOk()) {
        boolean aud = false;
        boolean audOk = false;
        boolean vid = false;
        boolean vidOk = false;
        for (Tracks.Group g : t.getGroups()) {
          int ty = g.getType();
          if (ty != C.TRACK_TYPE_AUDIO && ty != C.TRACK_TYPE_VIDEO) continue;
          for (int i = 0; i < g.length; i++) {
            boolean ok = g.isTrackSupported(i);
            if (ty == C.TRACK_TYPE_AUDIO) {
              aud = true;
              if (ok) audOk = true;
            } else {
              vid = true;
              if (ok) vidOk = true;
            }
          }
        }
        if ((vid && !vidOk) || (aud && !audOk)) {
          fallbackVlc(player.getCurrentPosition(), vid && !vidOk);
          return;
        }
      }
      notifyListeners("pl", snap("tracks"));
    }

    @Override
    public void onRenderedFirstFrame() {
      notifyListeners("pl", snap("frame"));
    }

    @Override
    public void onAudioSessionIdChanged(int id) {
      releaseFx();
      applyFx();
    }

    @Override
    public void onPlayerError(PlaybackException e) {
      String em = String.valueOf(e.getMessage());
      String low = chain(e).toLowerCase(Locale.ROOT);
      boolean src = e.errorCode >= 2000 && e.errorCode < 4000;
      boolean hw = "HW".equals(effDec());
      if (player != null && fbOk() && (em.contains("AudioRenderer") || e.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
          || (e.errorCode >= 3000 && e.errorCode < 5000)
          || (src && heal >= 2))) {
        Format rf0 = (e instanceof ExoPlaybackException) ? ((ExoPlaybackException) e).rendererFormat : null;
        fallbackVlc(player.getCurrentPosition(), rf0 != null && rf0.sampleMimeType != null && rf0.sampleMimeType.startsWith("video/"));
        return;
      }
      if (player != null && em.contains("AudioRenderer") && skips < 4) {
        Format rfm = (e instanceof ExoPlaybackException) ? ((ExoPlaybackException) e).rendererFormat : null;
        aStage = 2;
        skips++;
        if (rfm != null && rfm.id != null) bad.add(rfm.id);
        restartAt(player.getCurrentPosition());
        return;
      }
      if (player != null && !decTried && e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) {
        Format vf = (e instanceof ExoPlaybackException) ? ((ExoPlaybackException) e).rendererFormat : null;
        if (vf != null && vf.sampleMimeType != null && vf.sampleMimeType.startsWith("video/")) {
          decTried = true;
          fallbackVlc(player.getCurrentPosition(), true);
          return;
        }
      }
      boolean rt = e.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK;
      if (player != null && !src && !hw && !noFf && (rt || low.contains("ffmpeg") || low.contains("nextlib"))) {
        noFf = true;
        restartAt(player.getCurrentPosition());
        return;
      }
      if (player != null && !src && !noAudio && (rt || low.contains("audio")) && (hw || noFf)) {
        noAudio = true;
        restartAt(player.getCurrentPosition());
        return;
      }
      if (player != null && heal < 2 && src) {
        healAt(player.getCurrentPosition());
        return;
      }
      JSObject o = new JSObject();
      o.put("t", "error");
      Throwable rc = e.getCause();
      String cs = rc == null ? "" : " [" + rc.getClass().getSimpleName() + ": " + rc.getMessage() + "]";
      o.put("msg", String.valueOf(e.getMessage()) + " (" + e.getErrorCodeName() + ")" + cs);
      notifyListeners("pl", o);
    }
  };

  private void ui(Runnable r) {
    getActivity().runOnUiThread(r);
  }

  private JSObject snap(String type) {
    if (vlc != null) return snapV(type);
    JSObject o = new JSObject();
    o.put("t", type);
    if (player != null) {
      long d = player.getDuration();
      o.put("pos", player.getCurrentPosition());
      o.put("dur", d == C.TIME_UNSET ? 0 : d);
      o.put("buf", player.getBufferedPosition());
      o.put("pw", player.getPlayWhenReady());
      o.put("wait", player.getPlaybackState() == Player.STATE_BUFFERING);
      VideoSize vs = player.getVideoSize();
      o.put("w", vs.width);
      o.put("h", vs.height);
      if (!"time".equals(type)) putTracks(o);
    }
    return o;
  }

  private void putTracks(JSObject o) {
    JSArray a = new JSArray();
    JSArray t = new JSArray();
    int ai = 0;
    int ti = 0;
    for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
      int type = g.getType();
      if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_TEXT) continue;
      for (int i = 0; i < g.length; i++) {
        Format f = g.getTrackFormat(i);
        boolean audio = type == C.TRACK_TYPE_AUDIO;
        JSObject x = new JSObject();
        String lb = label(f, audio);
        if (!g.isTrackSupported(i)) lb = lb + " (no decoder)";
        x.put("label", lb);
        x.put("lang", f.language == null ? "" : f.language);
        x.put("sel", g.isTrackSelected(i));
        if (audio) {
          x.put("i", ai++);
          a.put(x);
        } else {
          x.put("i", ti++);
          t.put(x);
        }
      }
    }
    o.put("audio", a);
    o.put("text", t);
  }

  private String label(Format f, boolean audio) {
    String s = f.label;
    String lang = "";
    if (f.language != null && !f.language.isEmpty() && !"und".equals(f.language) && !f.language.startsWith("zz")) {
      try { lang = new Locale(f.language).getDisplayLanguage(Locale.ENGLISH); } catch (Exception e) { }
      if (lang == null || lang.isEmpty() || lang.equalsIgnoreCase(f.language)) {
        try { lang = Locale.forLanguageTag(f.language).getDisplayLanguage(Locale.ENGLISH); } catch (Exception e) { }
      }
      if (lang == null || lang.equalsIgnoreCase(f.language)) lang = "";
    }
    if (s == null || s.isEmpty()) {
      s = lang;
    } else if (!lang.isEmpty() && !s.toLowerCase(Locale.ROOT).contains(lang.toLowerCase(Locale.ROOT))) {
      s = s + " - " + lang;
    }
    if (s == null || s.isEmpty()) s = audio ? "Audio" : "Subtitle";
    if (audio) {
      String m = f.sampleMimeType == null ? "" : f.sampleMimeType.toLowerCase(Locale.ROOT);
      String c = "";
      if (m.contains("eac3")) c = "EAC3";
      else if (m.contains("ac3")) c = "AC3";
      else if (m.contains("dts") || m.contains("vnd.dts")) c = "DTS";
      else if (m.contains("true-hd")) c = "TrueHD";
      else if (m.contains("mp4a") || m.contains("aac")) c = "AAC";
      else if (m.contains("opus")) c = "Opus";
      else if (m.contains("vorbis")) c = "Vorbis";
      else if (m.contains("flac")) c = "FLAC";
      else if (m.contains("mpeg")) c = "MP3";
      if (!c.isEmpty()) s = s + " · " + c;
      if (f.channelCount > 0) s = s + " · " + f.channelCount + "ch";
    }
    return s;
  }

  private void ensureView() {
    if (pv != null) return;
    WebView wv = getBridge().getWebView();
    ViewGroup p = (ViewGroup) wv.getParent();
    pv = new PlayerView(getContext());
    pv.setUseController(false);
    pv.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
    pv.setBackgroundColor(Color.BLACK);
    pv.setKeepScreenOn(true);
    p.addView(pv, 0, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    pv.setVisibility(View.GONE);
  }

  private void release() {
    handler.removeCallbacks(tick);
    releaseVlc();
    releaseFx();
    if (player != null) {
      player.removeListener(listener);
      player.release();
      player = null;
    }
    ready = false;
    wantPlay = false;
  }

  private static double gainAt(double hz, int[] g) {
    if (hz <= EQF[0]) return g[0];
    if (hz >= EQF[4]) return g[4];
    for (int i = 0; i < 4; i++) {
      if (hz <= EQF[i + 1]) {
        double t = (Math.log(hz) - Math.log(EQF[i])) / (Math.log(EQF[i + 1]) - Math.log(EQF[i]));
        return g[i] + (g[i + 1] - g[i]) * t;
      }
    }
    return g[4];
  }

  private void releaseFx() {
    final LoudnessEnhancer l;
    final BassBoost b;
    final Equalizer q;
    synchronized (fxLock) {
      l = le;
      b = bb;
      q = eqz;
      le = null;
      bb = null;
      eqz = null;
      fxGen++;
    }
    fxExec.execute(new Runnable() {
      public void run() {
        try { if (l != null) l.release(); } catch (Exception e) { }
        try { if (b != null) b.release(); } catch (Exception e) { }
        try { if (q != null) q.release(); } catch (Exception e) { }
      }
    });
  }

  private void applyFx() {
    if (player == null) return;
    final int sid = player.getAudioSessionId();
    final int boost = fxBoost;
    final int bass = fxBass;
    final boolean eq = fxEq;
    final int[] gb = fxB.clone();
    final int gen;
    synchronized (fxLock) { gen = fxGen; }
    fxExec.execute(new Runnable() {
      public void run() {
        synchronized (fxLock) {
          if (gen != fxGen) return;
          try {
            if (boost > 100 || le != null) {
              if (le == null) le = new LoudnessEnhancer(sid);
              le.setTargetGain(Math.max(0, boost - 100) * 6);
              le.setEnabled(boost > 100);
            }
          } catch (Exception e) { }
          try {
            if (bass > 0) {
              if (bb == null) bb = new BassBoost(0, sid);
              bb.setStrength((short) (bass * 10));
              bb.setEnabled(true);
            } else if (bb != null) {
              bb.setEnabled(false);
            }
          } catch (Exception e) { }
          try {
            if (eq) {
              if (eqz == null) eqz = new Equalizer(0, sid);
              short[] r = eqz.getBandLevelRange();
              short n = eqz.getNumberOfBands();
              for (short i = 0; i < n; i++) {
                double hz = eqz.getCenterFreq(i) / 1000.0;
                int lvl = (int) Math.round(gainAt(hz, gb) * 100);
                lvl = Math.max(r[0], Math.min(r[1], lvl));
                eqz.setBandLevel(i, (short) lvl);
              }
              eqz.setEnabled(true);
            } else if (eqz != null) {
              eqz.setEnabled(false);
            }
          } catch (Exception e) { }
        }
      }
    });
  }

  private DefaultRenderersFactory newRf() {
    String[] names = {
      "io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory",
      "io.github.anilbeesetti.nextlib.media3ext.NextRenderersFactory"
    };
    for (String n : names) {
      try {
        Object o = Class.forName(n).getConstructor(Context.class).newInstance(getContext());
        return (DefaultRenderersFactory) o;
      } catch (Throwable t) { }
    }
    return new DefaultRenderersFactory(getContext());
  }

  private void applyWake() {
    if (player == null) return;
    try {
      boolean ok = getContext().checkSelfPermission("android.permission.WAKE_LOCK") == PackageManager.PERMISSION_GRANTED;
      player.setWakeMode(bgPlay && ok ? C.WAKE_MODE_NETWORK : C.WAKE_MODE_NONE);
    } catch (Exception e) { }
  }

  private void applyMax(int h) {
    if (player == null) return;
    if (h > 0) {
      player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE, h).build());
    } else {
      player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearVideoSizeConstraints().build());
    }
  }

  private String lUrl = "";
  private double lSpeed = 1.0;
  private int lBmin = 15000;
  private int lBmax = 50000;
  private int lMaxh = 0;
  private int lVmb = 512;
  private String lDec = "HW+";
  private int aStage = 0;
  private boolean decTried = false;
  private boolean noFf = false;
  private boolean noAudio = false;
  private int skips = 0;
  private int heal = 0;
  private long healBase = 0;
  private boolean noCache = false;
  private long seekTarget = -1;
  private long seekAt = 0;
  private long goodPos = 0;
  private final Set<String> bad = new HashSet<String>();
  private static final Map<String, Long> lenCache = new ConcurrentHashMap<String, Long>();

  // Some servers answer with no Content-Length (chunked). Then the file looks unseekable
  // and every seek jumps back to 0:00. Ask the server for the real size once and report it.
  private static class LenSource implements DataSource {
    private final DataSource d;

    LenSource(DataSource d) {
      this.d = d;
    }

    @Override
    public void addTransferListener(TransferListener l) {
      d.addTransferListener(l);
    }

    @Override
    public long open(DataSpec spec) throws IOException {
      long n = d.open(spec);
      if (n == C.LENGTH_UNSET && spec.length == C.LENGTH_UNSET) {
        String sc = spec.uri.getScheme();
        if ("http".equals(sc) || "https".equals(sc)) {
          long tot = probe(spec.uri.toString());
          if (tot > spec.position) n = tot - spec.position;
        }
      }
      return n;
    }

    private static long probe(String u) {
      Long c = lenCache.get(u);
      if (c != null) return c;
      long tot = 0;
      HttpURLConnection h = null;
      try {
        h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", UA);
        h.setRequestProperty("Range", "bytes=0-0");
        h.setRequestProperty("Accept-Encoding", "identity");
        int code = h.getResponseCode();
        String cr = h.getHeaderField("Content-Range");
        if (code == 206 && cr != null && cr.indexOf('/') > 0) {
          tot = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim());
        } else if (code == 200) {
          tot = h.getContentLengthLong();
        }
      } catch (Throwable t) {
        tot = 0;
      } finally {
        if (h != null) {
          try { h.disconnect(); } catch (Throwable t) { }
        }
      }
      if (tot < 0) tot = 0;
      lenCache.put(u, tot);
      return tot;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      return d.read(b, off, len);
    }

    @Override
    public Uri getUri() {
      return d.getUri();
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
      return d.getResponseHeaders();
    }

    @Override
    public void close() throws IOException {
      d.close();
    }
  }

  // Some MKV audio tracks have channel count 0 in the container. The phone's AAC decoder then refuses to start.
  // The real channel count is inside the track's AudioSpecificConfig, so read it from there.
  private static int ascChannels(Format f) {
    try {
      if (f.initializationData == null || f.initializationData.isEmpty()) return 2;
      byte[] d = f.initializationData.get(0);
      if (d == null || d.length < 2) return 2;
      int bit = 0;
      int ot = bits(d, bit, 5);
      bit += 5;
      if (ot == 31) {
        bit += 6;
      }
      int fi = bits(d, bit, 4);
      bit += 4;
      if (fi == 15) bit += 24;
      int cc = bits(d, bit, 4);
      bit += 4;
      if (cc >= 1 && cc <= 6) return cc;
      if (cc == 7) return 8;
      if (cc != 0) return 2;
      // channel config 0: the layout is written inside the header as a Program Config Element
      bit += 1;
      if (bits(d, bit, 1) == 1) bit += 14;
      bit += 1;
      bit += 1;
      bit += 4 + 2 + 4;
      int nf = bits(d, bit, 4);
      bit += 4;
      int ns = bits(d, bit, 4);
      bit += 4;
      int nb = bits(d, bit, 4);
      bit += 4;
      int nl = bits(d, bit, 2);
      bit += 2;
      int na = bits(d, bit, 3);
      bit += 3;
      int nc = bits(d, bit, 4);
      bit += 4;
      if (bits(d, bit, 1) == 1) bit += 4;
      bit += 1;
      if (bits(d, bit, 1) == 1) bit += 4;
      bit += 1;
      if (bits(d, bit, 1) == 1) bit += 3;
      bit += 1;
      int ch = 0;
      int n = nf + ns + nb;
      for (int i = 0; i < n; i++) {
        if (bits(d, bit, 1) == 1) ch += 2;
        else ch += 1;
        bit += 5;
      }
      ch += nl;
      if (ch > 0 && ch <= 8) return ch;
    } catch (Throwable t) { }
    return 2;
  }

  // Plain 2-byte AAC header (object type, sample rate, channel layout) that every decoder understands.
  private static byte[] cleanAsc(Format f, int ch) {
    try {
      byte[] d = f.initializationData.get(0);
      int ot = bits(d, 0, 5);
      if (ot == 31) return null;
      int fi = bits(d, 5, 4);
      int[] rates = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
      if (fi >= 13) {
        fi = -1;
        for (int i = 0; i < rates.length; i++) if (rates[i] == f.sampleRate) fi = i;
        if (fi < 0) return null;
      }
      int cfg = ch == 8 ? 7 : ch;
      if (cfg < 1 || cfg > 7) return null;
      int o = (ot >= 1 && ot <= 4) ? ot : 2;
      int v = (o << 11) | (fi << 7) | (cfg << 3);
      return new byte[] {(byte) (v >> 8), (byte) v};
    } catch (Throwable t) {
      return null;
    }
  }

  private long safePos(long p) {
    long now = System.currentTimeMillis();
    if (seekTarget > 0 && now - seekAt < 15000 && p < seekTarget) return seekTarget;
    if (p < 2000 && goodPos > 10000) return goodPos;
    return p;
  }

  private static int bits(byte[] d, int pos, int n) {
    int v = 0;
    for (int i = 0; i < n; i++) {
      int p = pos + i;
      int by = d[p >> 3] & 255;
      v = (v << 1) | ((by >> (7 - (p & 7))) & 1);
    }
    return v;
  }

  // Clear voice (ExoPlayer engine): boosts the dialogue channel, adds speech presence and keeps the level
  // steady, so quiet voices come up and loud effects come down. Does nothing while the switch is off.
  private static class VoiceProc extends BaseAudioProcessor {
    private int ch = 2;
    private float sr = 48000f;
    private final float[] x1 = new float[8];
    private final float[] x2 = new float[8];
    private final float[] y1 = new float[8];
    private final float[] y2 = new float[8];
    private float b0, b1, b2, a1, a2;
    private float aAtk, aRel, gDown, gUp;
    private float env = 0f;
    private float gain = 1f;
    private final float[] f = new float[8];

    @Override
    protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat in) throws AudioProcessor.UnhandledAudioFormatException {
      if (in.encoding != C.ENCODING_PCM_16BIT || in.channelCount < 1 || in.channelCount > 8 || in.sampleRate <= 0) {
        return AudioProcessor.AudioFormat.NOT_SET;
      }
      ch = in.channelCount;
      sr = in.sampleRate;
      double A = Math.pow(10.0, 3.5 / 40.0);
      double w0 = 2.0 * Math.PI * 2800.0 / sr;
      double al = Math.sin(w0) / (2.0 * 0.8);
      double cs = Math.cos(w0);
      double a0 = 1.0 + al / A;
      b0 = (float) ((1.0 + al * A) / a0);
      b1 = (float) ((-2.0 * cs) / a0);
      b2 = (float) ((1.0 - al * A) / a0);
      a1 = (float) ((-2.0 * cs) / a0);
      a2 = (float) ((1.0 - al / A) / a0);
      aAtk = (float) (1.0 - Math.exp(-1.0 / (sr * 0.008)));
      aRel = (float) (1.0 - Math.exp(-1.0 / (sr * 0.45)));
      gDown = (float) (1.0 - Math.exp(-1.0 / (sr * 0.010)));
      gUp = (float) (1.0 - Math.exp(-1.0 / (sr * 0.25)));
      for (int i = 0; i < 8; i++) {
        x1[i] = 0f;
        x2[i] = 0f;
        y1[i] = 0f;
        y2[i] = 0f;
      }
      env = 0f;
      gain = 1f;
      return in;
    }

    @Override
    public void queueInput(ByteBuffer in) {
      int pos = in.position();
      int lim = in.limit();
      int fs = ch * 2;
      int frames = (lim - pos) / fs;
      if (frames <= 0) {
        in.position(lim);
        return;
      }
      int bytes = frames * fs;
      ByteBuffer out = replaceOutputBuffer(bytes);
      if (!vcOn) {
        in.limit(pos + bytes);
        out.put(in);
        in.limit(lim);
        in.position(lim);
        out.flip();
        env = 0f;
        gain = 1f;
        return;
      }
      int front = ch >= 6 ? 3 : Math.min(ch, 2);
      for (int n = 0; n < frames; n++) {
        int base = pos + n * fs;
        float pk = 0f;
        for (int c = 0; c < ch; c++) f[c] = in.getShort(base + c * 2) / 32768f;
        if (ch >= 6) {
          f[2] *= 1.9f;
          f[3] *= 0.4f;
          f[4] *= 0.6f;
          f[5] *= 0.6f;
          if (ch == 8) {
            f[6] *= 0.6f;
            f[7] *= 0.6f;
          }
        } else if (ch == 2) {
          float m = (f[0] + f[1]) * 0.275f;
          f[0] += m;
          f[1] += m;
        }
        for (int c = 0; c < front; c++) {
          float x = f[c];
          float y = b0 * x + b1 * x1[c] + b2 * x2[c] - a1 * y1[c] - a2 * y2[c];
          x2[c] = x1[c];
          x1[c] = x;
          y2[c] = y1[c];
          y1[c] = y;
          f[c] = y;
        }
        for (int c = 0; c < ch; c++) {
          if (ch >= 6 && c == 3) continue;
          float a = f[c] < 0 ? -f[c] : f[c];
          if (a > pk) pk = a;
        }
        env += (pk - env) * (pk > env ? aAtk : aRel);
        float e = env < 0.012f ? 0.012f : env;
        float tg = (float) Math.pow(0.17f / e, 0.6);
        if (tg > 3.2f) tg = 3.2f;
        if (tg < 0.45f) tg = 0.45f;
        gain += (tg - gain) * (tg < gain ? gDown : gUp);
        for (int c = 0; c < ch; c++) {
          float y = f[c] * gain;
          if (y > 0.8f) y = 0.8f + 0.2f * (float) Math.tanh((y - 0.8f) / 0.2f);
          else if (y < -0.8f) y = -0.8f - 0.2f * (float) Math.tanh((-y - 0.8f) / 0.2f);
          out.putShort((short) Math.round(y * 32767f));
        }
      }
      in.position(lim);
      out.flip();
    }
  }

  private static AudioSink voiceSink(Context c) {
    return new DefaultAudioSink.Builder(c).setAudioProcessors(new AudioProcessor[] { new VoiceProc() }).build();
  }

  private static class FixAudio extends MediaCodecAudioRenderer {
    FixAudio(Context c, MediaCodecSelector sel, boolean fb, Handler eh, AudioRendererEventListener al) {
      super(c, MediaCodecAdapter.Factory.getDefault(c), sel, fb, eh, al, voiceSink(c));
    }

    protected MediaFormat getMediaFormat(Format format, String codecMimeType, int codecMaxInputSize, float codecOperatingRate) {
      MediaFormat mf = super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate);
      try {
        if (format.channelCount <= 0 && "audio/mp4a-latm".equals(format.sampleMimeType)) {
          int ch = ascChannels(format);
          if (ch > 0) {
            mf.setInteger(MediaFormat.KEY_CHANNEL_COUNT, ch);
            byte[] a = cleanAsc(format, ch);
            if (a != null) mf.setByteBuffer("csd-0", ByteBuffer.wrap(a));
          }
        }
      } catch (Throwable t) { }
      return mf;
    }
  }

  private static boolean isFfmpeg(Renderer r) {
    return r.getClass().getName().contains("Ffmpeg");
  }

  private static boolean isFfAudio(Renderer r) {
    String n = r.getClass().getName();
    return n.contains("Ffmpeg") && n.contains("Audio");
  }

  // HW: no ffmpeg renderer at all. Others: hardware/system audio decoder first, ffmpeg audio only as backup.
  private RenderersFactory wrapRf(final DefaultRenderersFactory base, final boolean dropFfAudio, final boolean dropAllFf, final boolean ffFirst, final MediaCodecSelector msel, final boolean mfb) {
    return new RenderersFactory() {
      @Override
      public Renderer[] createRenderers(Handler eh, VideoRendererEventListener vl, AudioRendererEventListener al, TextOutput to, MetadataOutput mo) {
        Renderer[] all = base.createRenderers(eh, vl, al, to, mo);
        List<Renderer> head = new ArrayList<Renderer>();
        List<Renderer> ff = new ArrayList<Renderer>();
        for (Renderer r : all) {
          if (dropAllFf && isFfmpeg(r)) continue;
          if (r.getClass() == MediaCodecAudioRenderer.class) {
            try {
              r = new FixAudio(getContext(), msel, mfb, eh, al);
            } catch (Throwable t) { }
          }
          if (isFfAudio(r)) {
            try {
              r = r.getClass().getConstructor(Handler.class, AudioRendererEventListener.class, AudioSink.class).newInstance(eh, al, voiceSink(getContext()));
            } catch (Throwable t) { }
            if (!dropFfAudio) ff.add(r);
          } else {
            head.add(r);
          }
        }
        int at = -1;
        for (int i = 0; i < head.size(); i++) {
          if (head.get(i) instanceof MediaCodecAudioRenderer) {
            if (ffFirst) { at = i - 1; break; }
            at = i;
          }
        }
        head.addAll(ffFirst ? Math.max(0, at + 1) : (at < 0 ? head.size() : at + 1), ff);
        return head.toArray(new Renderer[0]);
      }
    };
  }

  private static String chain(Throwable t) {
    StringBuilder b = new StringBuilder();
    int n = 0;
    while (t != null && n++ < 6) {
      b.append(t.getClass().getName()).append(' ').append(t.getMessage()).append(' ');
      StackTraceElement[] st = t.getStackTrace();
      for (int i = 0; i < st.length && i < 8; i++) b.append(st[i].getClassName()).append(' ');
      t = t.getCause();
    }
    return b.toString();
  }

  private String effDec() {
    return lDec;
  }

  private void restartAt(long pos) {
    final long p = safePos(pos);
    final boolean pw = player != null && player.getPlayWhenReady();
    handler.postDelayed(new Runnable() {
      public void run() {
        try {
          startPlayer(aStage, p, pw, true);
        } catch (Exception x) {
          JSObject eo = new JSObject();
          eo.put("t", "error");
          eo.put("msg", String.valueOf(x.getMessage()));
          notifyListeners("pl", eo);
        }
      }
    }, 350);
  }

  // Source error or stream that ended too early: reopen at the same spot (2nd try without the video cache).
  private void healAt(long pos) {
    heal++;
    healBase = pos;
    if (heal >= 2) noCache = true;
    restartAt(pos);
  }

  // If the chosen audio track cannot be decoded, play another one instead of failing.
  private void skipBad(Tracks t) {
    if (bad.isEmpty() || player == null) return;
    boolean needs = false;
    for (Tracks.Group g : t.getGroups()) {
      if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
      for (int i = 0; i < g.length; i++) {
        Format f = g.getTrackFormat(i);
        if (g.isTrackSelected(i) && f.id != null && bad.contains(f.id)) needs = true;
      }
    }
    if (!needs) return;
    for (Tracks.Group g : t.getGroups()) {
      if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
      for (int i = 0; i < g.length; i++) {
        Format f = g.getTrackFormat(i);
        if ((f.id == null || !bad.contains(f.id)) && g.isTrackSupported(i)) {
          player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), i)).build());
          return;
        }
      }
    }
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
      .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
  }

  private void startPlayer(int stage, long startMs, boolean pw, boolean keepSubs) throws Exception {
    final String url = lUrl;
    final String dec = effDec();
    ensureView();
    release();
    pv.setPlayer(null);
    DefaultHttpDataSource.Factory hf = new DefaultHttpDataSource.Factory()
      .setAllowCrossProtocolRedirects(true)
      .setConnectTimeoutMs(15000)
      .setReadTimeoutMs(20000)
      .setUserAgent(UA);
    final DefaultDataSource.Factory df = new DefaultDataSource.Factory(getContext(), hf);
    final DataSource.Factory lf = new DataSource.Factory() {
      @Override
      public DataSource createDataSource() {
        return new LenSource(df.createDataSource());
      }
    };
    int mode = DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON;
    if ("HW".equals(dec)) mode = DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF;
    MediaCodecSelector sel = new MediaCodecSelector() {
      @Override
      public List<MediaCodecInfo> getDecoderInfos(String mime, boolean secure, boolean tunneling) throws MediaCodecUtil.DecoderQueryException {
        List<MediaCodecInfo> all = new ArrayList<MediaCodecInfo>(MediaCodecUtil.getDecoderInfos(mime, secure, tunneling));
        if ("HW".equals(dec)) {
          List<MediaCodecInfo> hw = new ArrayList<MediaCodecInfo>();
          for (MediaCodecInfo i : all) if (i.hardwareAccelerated && !i.softwareOnly) hw.add(i);
          return hw.isEmpty() ? all : hw;
        }
        return all;
      }
    };
    boolean hwOnly = "HW".equals(dec);
    DefaultRenderersFactory base = hwOnly ? new DefaultRenderersFactory(getContext()) : newRf();
    base.setExtensionRendererMode(mode)
      .setEnableDecoderFallback(!hwOnly)
      .setMediaCodecSelector(sel);
    try { base.getClass().getMethod("forceEnableMediaCodecAsynchronousQueueing").invoke(base); } catch (Throwable t) { }
    RenderersFactory rf = wrapRf(base, false, hwOnly || noFf, false, sel, !hwOnly);
    int mn = Math.max(1000, lBmin);
    int mx = Math.max(mn, lBmax);
    DefaultLoadControl lc = new DefaultLoadControl.Builder()
      .setBufferDurationsMs(mn, mx, Math.min(2500, mn), Math.min(8000, mn))
      .build();
    DefaultMediaSourceFactory msf = new DefaultMediaSourceFactory(lf);
    if (!noCache && url.startsWith("http") && lVmb > 0) {
      try {
        CacheDataSource.Factory cf = new CacheDataSource.Factory()
          .setCache(cache(lVmb * 1048576L))
          .setUpstreamDataSourceFactory(lf)
          .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        msf = new DefaultMediaSourceFactory(cf);
      } catch (Exception e) { }
    }
    curUri = url;
    if (!keepSubs) subs.clear();
    player = new ExoPlayer.Builder(getContext(), rf)
      .setMediaSourceFactory(msf)
      .setLoadControl(lc)
      .build();
    applyWake();
    player.addListener(listener);
    pv.setPlayer(player);
    pv.setScaleX(1f);
    pv.setScaleY(1f);
    applyMax(lMaxh);
    if (noAudio) {
      player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
    }
    MediaItem item;
    if (keepSubs && !subs.isEmpty()) {
      item = new MediaItem.Builder().setUri(Uri.parse(url)).setSubtitleConfigurations(subs).build();
    } else {
      item = MediaItem.fromUri(Uri.parse(url));
    }
    if (startMs > 0) player.setMediaItem(item, startMs);
    else player.setMediaItem(item);
    player.setPlaybackSpeed((float) lSpeed);
    player.prepare();
    player.setPlayWhenReady(pw);
    wantPlay = pw;
    pv.setVisibility(View.VISIBLE);
    getBridge().getWebView().setBackgroundColor(Color.TRANSPARENT);
    handler.post(tick);
  }

  @PluginMethod
  public void open(final PluginCall call) {
    final String url = call.getString("url");
    final double speed = call.getDouble("speed", 1.0);
    final int bmin = call.getInt("bmin", 15000);
    final int bmax = call.getInt("bmax", 50000);
    final int maxh = call.getInt("maxh", 0);
    final String dec = call.getString("dec", "HW+");
    final int vmb = call.getInt("vmb", 512);
    final String ssz = call.getString("sz", "Normal");
    final String scol = call.getString("col", "White");
    final String sbgs = call.getString("bgs", "Shadow");
    ui(new Runnable() {
      public void run() {
        try {
          subSz = ssz;
          subCol = scol;
          subBgs = sbgs;
          lUrl = url;
          lSpeed = speed;
          lBmin = bmin;
          lBmax = bmax;
          lMaxh = maxh;
          lDec = dec;
          lVmb = vmb;
          aStage = 0;
          decTried = false;
          noFf = false;
          noAudio = false;
          skips = 0;
          heal = 0;
          noCache = false;
          seekTarget = -1;
          goodPos = 0;
          bad.clear();
          vlcTried = false;
          vlcLoop = false;
          vlcPauseAfter = false;
          vlcSw = "SW".equals(dec) || "VLC".equals(dec);
          if (vlcSw) {
            startVlc(0, true);
          } else {
            startPlayer(0, 0, true, false);
          }
          call.resolve();
        } catch (Exception e) {
          call.reject(String.valueOf(e.getMessage()));
        }
      }
    });
  }

  @PluginMethod
  public void close(final PluginCall call) {
    ui(new Runnable() {
      public void run() {
        release();
        if (pv != null) {
          pv.setPlayer(null);
          pv.setVisibility(View.GONE);
        }
        if (vlv != null) vlv.setVisibility(View.GONE);
        getBridge().getWebView().setBackgroundColor(0xFF15141A);
        Window w = getActivity().getWindow();
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        w.setAttributes(lp);
        call.resolve();
      }
    });
  }

  // video link sent from the website
  @PluginMethod
  public void launch(PluginCall call) {
    JSObject o = new JSObject();
    Intent i = getActivity().getIntent();
    if (i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null
        && (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
      o.put("url", i.getData().toString());
      o.put("title", i.getStringExtra("title"));
      i.setAction(Intent.ACTION_MAIN);
    }
    call.resolve(o);
  }

  @Override
  protected void handleOnNewIntent(Intent intent) {
    super.handleOnNewIntent(intent);
    getActivity().setIntent(intent);
    notifyListeners("launch", new JSObject());
  }

  @PluginMethod
  public void play(PluginCall call) {
    ui(() -> {
      if (vlc != null) {
        vlcWant = true;
        wantPlay = true;
        vlc.play();
      } else if (player != null) {
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
        player.play();
      }
    });
    call.resolve();
  }

  @PluginMethod
  public void pause(PluginCall call) {
    ui(() -> {
      if (vlc != null) {
        vlcWant = false;
        wantPlay = false;
        vlc.pause();
      } else if (player != null) {
        player.pause();
      }
    });
    call.resolve();
  }

  @PluginMethod
  public void seek(PluginCall call) {
    final double ms = call.getDouble("ms", 0.0);
    seekTarget = (long) ms;
    seekAt = System.currentTimeMillis();
    ui(() -> {
      if (vlc != null) {
        vlc.setTime((long) ms);
      } else if (player != null) {
        if (ready && ms > 5000 && !player.isCurrentMediaItemSeekable() && fbOk()) {
          fallbackVlc((long) ms, false);
        } else {
          player.seekTo((long) ms);
        }
      }
    });
    call.resolve();
  }

  @PluginMethod
  public void speed(PluginCall call) {
    final double v = call.getDouble("v", 1.0);
    ui(() -> {
      if (vlc != null) vlc.setRate((float) v);
      else if (player != null) player.setPlaybackSpeed((float) v);
    });
    call.resolve();
  }

  @PluginMethod
  public void volume(PluginCall call) {
    final double v = call.getDouble("v", 1.0);
    ui(() -> {
      if (vlc != null) vlc.setVolume((int) Math.round(Math.min(2.0, v) * 100));
      else if (player != null) player.setVolume((float) v);
    });
    call.resolve();
  }

  @PluginMethod
  public void loop(PluginCall call) {
    final boolean on = Boolean.TRUE.equals(call.getBoolean("on", false));
    ui(() -> {
      vlcLoop = on;
      if (player != null) player.setRepeatMode(on ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    });
    call.resolve();
  }

  @PluginMethod
  public void fit(PluginCall call) {
    final String m = call.getString("m", "contain");
    ui(() -> {
      if (vlc != null) {
        if ("cover".equals(m)) vlc.setVideoScale(org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FIT_SCREEN);
        else if ("fill".equals(m)) vlc.setVideoScale(org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FILL);
        else vlc.setVideoScale(org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_BEST_FIT);
        return;
      }
      if (pv == null) return;
      if ("cover".equals(m)) pv.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
      else if ("fill".equals(m)) pv.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL);
      else pv.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
    });
    call.resolve();
  }

  @PluginMethod
  public void zoom(PluginCall call) {
    final double z = call.getDouble("z", 1.0);
    ui(() -> {
      if (vlc != null && vlv != null) {
        vlv.setScaleX((float) z);
        vlv.setScaleY((float) z);
        return;
      }
      if (pv == null) return;
      pv.setScaleX((float) z);
      pv.setScaleY((float) z);
    });
    call.resolve();
  }

  @PluginMethod
  public void bright(PluginCall call) {
    final double v = call.getDouble("v", 1.0);
    ui(() -> {
      Window w = getActivity().getWindow();
      WindowManager.LayoutParams lp = w.getAttributes();
      if (v < 0) {
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
      } else {
        lp.screenBrightness = (float) Math.max(0.02, Math.min(1.0, (v - 0.3) / 1.2));
      }
      w.setAttributes(lp);
    });
    call.resolve();
  }

  @PluginMethod
  public void addSub(final PluginCall call) {
    final String name = call.getString("name", "Subtitle");
    final String text = call.getString("text", "");
    ui(() -> {
      try {
        if (player == null && vlc == null) {
          call.reject("no player");
          return;
        }
        File f = new File(getContext().getCacheDir(), "sub" + System.nanoTime() + ".vtt");
        FileOutputStream fo = new FileOutputStream(f);
        fo.write(text.getBytes("UTF-8"));
        fo.close();
        if (vlc != null) {
          vlc.getClass().getMethod("addSlave", int.class, Uri.class, boolean.class).invoke(vlc, 0, Uri.fromFile(f), true);
          handler.postDelayed(new Runnable() {
            public void run() {
              if (vlc != null) notifyListeners("pl", snapV("tracks"));
            }
          }, 500);
          call.resolve();
          return;
        }
        List<MediaItem.SubtitleConfiguration> list = new ArrayList<>();
        for (MediaItem.SubtitleConfiguration c : subs) list.add(c.buildUpon().setSelectionFlags(0).build());
        list.add(new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
          .setMimeType(MimeTypes.TEXT_VTT)
          .setLanguage("zz" + list.size())
          .setLabel(name)
          .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
          .build());
        subs.clear();
        subs.addAll(list);
        long pos = player.getCurrentPosition();
        boolean pw = player.getPlayWhenReady();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
        player.setMediaItem(new MediaItem.Builder().setUri(Uri.parse(curUri)).setSubtitleConfigurations(list).build(), pos);
        player.prepare();
        player.setPlayWhenReady(pw);
        call.resolve();
      } catch (Exception e) {
        call.reject(String.valueOf(e.getMessage()));
      }
    });
  }

  @PluginMethod
  public void subStyle(PluginCall call) {
    final String sz = call.getString("sz", "Normal");
    final String col = call.getString("col", "White");
    final String bgs = call.getString("bgs", "Shadow");
    subSz = sz;
    subCol = col;
    subBgs = bgs;
    ui(() -> {
      if (pv == null) return;
      SubtitleView sv = pv.getSubtitleView();
      if (sv == null) return;
      float f = 0.0533f;
      if ("Small".equals(sz)) f = 0.04f;
      else if ("Large".equals(sz)) f = 0.07f;
      else if ("Extra large".equals(sz)) f = 0.09f;
      int fg = 0xFFFFFFFF;
      if ("Yellow".equals(col)) fg = 0xFFFFE066;
      else if ("Cyan".equals(col)) fg = 0xFF66FFFF;
      int bg = "Box".equals(bgs) ? 0xCC000000 : 0;
      int edge = CaptionStyleCompat.EDGE_TYPE_NONE;
      if ("Outline".equals(bgs)) edge = CaptionStyleCompat.EDGE_TYPE_OUTLINE;
      else if ("Shadow".equals(bgs)) edge = CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW;
      sv.setApplyEmbeddedStyles(false);
      sv.setApplyEmbeddedFontSizes(false);
      sv.setFractionalTextSize(f);
      sv.setStyle(new CaptionStyleCompat(fg, bg, Color.TRANSPARENT, edge, Color.BLACK, null));
    });
    call.resolve();
  }

  @PluginMethod
  public void vcInfo(final PluginCall call) {
    final int mb = call.getInt("mb", 512);
    new Thread(new Runnable() {
      public void run() {
        long v = 0;
        try {
          SimpleCache c = player != null ? vcache : cache(mb * 1048576L);
          if (c != null) v = c.getCacheSpace();
        } catch (Exception e) { }
        long all = dirSize(getContext().getCacheDir());
        long vd = dirSize(new File(getContext().getCacheDir(), "vcache"));
        JSObject o = new JSObject();
        o.put("video", v);
        o.put("other", Math.max(0, all - vd));
        call.resolve(o);
      }
    }).start();
  }

  @PluginMethod
  public void vcClear(final PluginCall call) {
    final int mb = call.getInt("mb", 512);
    new Thread(new Runnable() {
      public void run() {
        try {
          SimpleCache c = player != null ? vcache : cache(mb * 1048576L);
          if (c != null) {
            for (String k : new ArrayList<String>(c.getKeys())) c.removeResource(k);
          }
        } catch (Exception e) { }
        File[] l = getContext().getCacheDir().listFiles();
        if (l != null) {
          for (File x : l) {
            if (!"vcache".equals(x.getName())) delDir(x);
          }
        }
        call.resolve();
      }
    }).start();
  }

  @PluginMethod
  public void vcClean(final PluginCall call) {
    final int mb = call.getInt("mb", 512);
    final int days = call.getInt("days", 7);
    new Thread(new Runnable() {
      public void run() {
        try {
          SimpleCache c = player != null ? vcache : cache(mb * 1048576L);
          if (c != null) {
            long cutoff = System.currentTimeMillis() - days * 86400000L;
            for (String k : new ArrayList<String>(c.getKeys())) {
              boolean old = true;
              for (CacheSpan s : c.getCachedSpans(k)) {
                if (s.lastTouchTimestamp >= cutoff) {
                  old = false;
                  break;
                }
              }
              if (old) c.removeResource(k);
            }
          }
        } catch (Exception e) { }
        call.resolve();
      }
    }).start();
  }

  @PluginMethod
  public void cfg(PluginCall call) {
    bgPlay = Boolean.TRUE.equals(call.getBoolean("bg", false));
    autoPip = Boolean.TRUE.equals(call.getBoolean("pip", false));
    ui(() -> applyWake());
    call.resolve();
  }

  private boolean blank(Bitmap b) {
    try {
      int w = b.getWidth();
      int h = b.getHeight();
      long sum = 0;
      int n = 0;
      for (int y = 1; y < 9; y++) {
        for (int x = 1; x < 9; x++) {
          int c = b.getPixel(w * x / 10, h * y / 10);
          sum += ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
          n += 3;
        }
      }
      return n > 0 && sum / n < 6;
    } catch (Exception e) {
      return false;
    }
  }

  private void thumbDone(PluginCall call, Bitmap b) {
    JSObject o = new JSObject();
    try {
      if (b != null && !blank(b)) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 60, bo);
        o.put("img", "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP));
      }
    } catch (Exception e) { }
    call.resolve(o);
  }

  @PluginMethod
  public void thumb(final PluginCall call) {
    final int w = Math.max(64, call.getInt("w", 320));
    ui(() -> {
      try {
        ArrayList<View> cand = new ArrayList<View>();
        int vw = 0;
        int vh = 0;
        if (vlc != null && vlv != null) {
          surfaces(vlv, cand);
          try {
            org.videolan.libvlc.interfaces.IMedia.VideoTrack vt = vlc.getCurrentVideoTrack();
            if (vt != null) {
              vw = vt.width;
              vh = vt.height;
            }
          } catch (Throwable t) { }
        } else if (player != null && pv != null) {
          View sv = pv.getVideoSurfaceView();
          if (sv != null) cand.add(sv);
          VideoSize vs = player.getVideoSize();
          vw = vs.width;
          vh = vs.height;
        }
        if (cand.isEmpty() || vw <= 0 || vh <= 0) {
          call.resolve(new JSObject());
          return;
        }
        grab(call, cand, 0, w, Math.max(1, Math.round(w * (float) vh / vw)));
      } catch (Exception e) {
        call.resolve(new JSObject());
      }
    });
  }

  private void surfaces(View v, List<View> out) {
    if (v instanceof SurfaceView || v instanceof TextureView) {
      out.add(v);
      return;
    }
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) surfaces(g.getChildAt(i), out);
    }
  }

  // Copy the picture from the first video surface that is not empty.
  private void grab(final PluginCall call, final List<View> cand, final int i, final int w, final int bh) {
    if (i >= cand.size()) {
      call.resolve(new JSObject());
      return;
    }
    View vv = cand.get(i);
    try {
      final Bitmap bmp = Bitmap.createBitmap(w, bh, Bitmap.Config.ARGB_8888);
      if (vv instanceof TextureView) {
        Bitmap b = ((TextureView) vv).getBitmap(bmp);
        if (b != null && !blank(b)) thumbDone(call, b);
        else grab(call, cand, i + 1, w, bh);
      } else if (vv instanceof SurfaceView && Build.VERSION.SDK_INT >= 26) {
        PixelCopy.request((SurfaceView) vv, bmp, new PixelCopy.OnPixelCopyFinishedListener() {
          @Override
          public void onPixelCopyFinished(int r) {
            if (r == PixelCopy.SUCCESS && !blank(bmp)) thumbDone(call, bmp);
            else grab(call, cand, i + 1, w, bh);
          }
        }, handler);
      } else {
        grab(call, cand, i + 1, w, bh);
      }
    } catch (Throwable e) {
      grab(call, cand, i + 1, w, bh);
    }
  }

  @PluginMethod
  public void rx(PluginCall call) {
    JSObject o = new JSObject();
    o.put("b", TrafficStats.getUidRxBytes(android.os.Process.myUid()));
    call.resolve(o);
  }

  @PluginMethod
  public void subPos(PluginCall call) {
    final double f = call.getDouble("f", 0.08);
    ui(() -> {
      if (pv == null) return;
      SubtitleView sv = pv.getSubtitleView();
      if (sv != null) sv.setBottomPaddingFraction((float) Math.max(0.0, Math.min(0.9, f)));
    });
    call.resolve();
  }

  private String vAlias() {
    return Build.VERSION.SDK_INT >= 33 ? "vid33" : "vidOld";
  }

  @PluginMethod
  public void videos(PluginCall call) {
    if (getPermissionState(vAlias()) == PermissionState.GRANTED) {
      listVideos(call);
    } else if (Boolean.TRUE.equals(call.getBoolean("ask", false))) {
      requestPermissionForAlias(vAlias(), call, "videosPerm");
    } else {
      JSObject o = new JSObject();
      o.put("perm", false);
      call.resolve(o);
    }
  }

  @PermissionCallback
  private void videosPerm(PluginCall call) {
    if (getPermissionState(vAlias()) == PermissionState.GRANTED) {
      listVideos(call);
    } else {
      JSObject o = new JSObject();
      o.put("perm", false);
      call.resolve(o);
    }
  }

  private void listVideos(final PluginCall call) {
    final int n = call.getInt("n", 30);
    new Thread(new Runnable() {
      public void run() {
        JSArray arr = new JSArray();
        Cursor c = null;
        try {
          String[] cols = {
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.TITLE
          };
          c = getContext().getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
          while (c != null && c.moveToNext() && arr.length() < n) {
            long size = c.isNull(2) ? 0L : c.getLong(2);
            if (size <= 0) continue;
            JSObject x = new JSObject();
            x.put("uri", ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0)).toString());
            String nm = c.isNull(1) ? "" : c.getString(1);
            if (nm == null || nm.trim().isEmpty()) nm = c.isNull(6) ? "" : c.getString(6);
            if (nm == null || nm.trim().isEmpty()) nm = "Video";
            x.put("name", nm);
            x.put("size", size);
            x.put("dur", c.isNull(3) ? 0L : c.getLong(3));
            x.put("added", c.isNull(4) ? 0L : c.getLong(4));
            x.put("folder", c.isNull(5) ? "" : c.getString(5));
            arr.put(x);
          }
        } catch (Exception e) {
        } finally {
          if (c != null) c.close();
        }
        JSObject o = new JSObject();
        o.put("perm", true);
        o.put("files", arr);
        call.resolve(o);
      }
    }).start();
  }

  private Bitmap storeThumb(Uri uri, int w) {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        return getContext().getContentResolver().loadThumbnail(uri, new Size(w, Math.round(w * 9f / 16f)), null);
      }
      return MediaStore.Video.Thumbnails.getThumbnail(getContext().getContentResolver(), ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null);
    } catch (Throwable e) {
      return null;
    }
  }

  // A real picture from the video itself: at the given time, or a few spots in the first part if no time is given.
  private Bitmap frameAt(Uri uri, long ms, int w) {
    MediaMetadataRetriever r = new MediaMetadataRetriever();
    try {
      String sc = uri.getScheme();
      if ("http".equals(sc) || "https".equals(sc)) {
        HashMap<String, String> h = new HashMap<String, String>();
        h.put("User-Agent", UA);
        r.setDataSource(uri.toString(), h);
      } else if ("file".equals(sc)) {
        r.setDataSource(uri.getPath());
      } else {
        r.setDataSource(getContext(), uri);
      }
      long dur = 0;
      try { dur = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)); } catch (Throwable t) { }
      long[] ts;
      if (ms > 0) {
        long t0 = dur > 4000 ? Math.min(ms, dur - 2000) : ms;
        ts = new long[] { t0, Math.max(1000, dur / 10) };
      } else {
        ts = new long[] { Math.max(1000, dur / 10), Math.max(1000, dur / 4), Math.max(1000, dur / 2), 1000 };
      }
      for (long t : ts) {
        Bitmap b = r.getFrameAtTime(Math.max(0, t) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        if (b == null || b.getWidth() <= 0) continue;
        int bh = Math.max(1, Math.round(w * (float) b.getHeight() / b.getWidth()));
        Bitmap sb = Bitmap.createScaledBitmap(b, w, bh, true);
        if (!blank(sb)) return sb;
      }
    } catch (Throwable e) {
    } finally {
      try { r.release(); } catch (Throwable e) { }
    }
    return null;
  }

  // Web links can hang, so give up after a few seconds.
  private Bitmap frameTimed(final Uri uri, final long ms, final int w) {
    final Bitmap[] res = new Bitmap[1];
    Thread t = new Thread(new Runnable() {
      public void run() {
        res[0] = frameAt(uri, ms, w);
      }
    });
    t.setDaemon(true);
    t.start();
    try { t.join(9000); } catch (InterruptedException e) { }
    return res[0];
  }

  @PluginMethod
  public void vthumb(final PluginCall call) {
    final String u = call.getString("uri", "");
    final int w = Math.max(64, call.getInt("w", 320));
    final double ms = call.getDouble("ms", 0.0);
    new Thread(new Runnable() {
      public void run() {
        JSObject o = new JSObject();
        try {
          Uri uri = Uri.parse(u);
          String sc = uri.getScheme();
          Bitmap b = null;
          if ("http".equals(sc) || "https".equals(sc)) {
            String low = u.toLowerCase(Locale.ROOT);
            if (!low.contains(".m3u8") && !low.contains(".mpd")) b = frameTimed(uri, (long) ms, w);
          } else {
            if (ms <= 0) b = storeThumb(uri, w);
            if (b == null || blank(b)) b = frameAt(uri, (long) ms, w);
            if ((b == null || blank(b)) && ms > 0) b = storeThumb(uri, w);
          }
          if (b != null && !blank(b)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 60, bo);
            o.put("img", "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP));
          }
        } catch (Throwable e) { }
        call.resolve(o);
      }
    }).start();
  }

  @PluginMethod
  public void ver(PluginCall call) {
    JSObject o = new JSObject();
    o.put("v", 9);
    call.resolve(o);
  }

  private boolean notifOn() {
    try {
      android.app.NotificationManager nm = (android.app.NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
      return nm == null || nm.areNotificationsEnabled();
    } catch (Throwable t) {
      return true;
    }
  }

  @PluginMethod
  public void notifStatus(PluginCall call) {
    JSObject o = new JSObject();
    o.put("on", notifOn());
    call.resolve(o);
  }

  @PluginMethod
  public void notifAsk(PluginCall call) {
    try {
      if (!notifOn()) {
        android.content.SharedPreferences sp = getContext().getSharedPreferences("nx", Context.MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33 && !sp.getBoolean("nAsked", false)) {
          sp.edit().putBoolean("nAsked", true).apply();
          getActivity().requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7421);
        } else if (!Boolean.TRUE.equals(call.getBoolean("soft", false))) {
          Intent it = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
          it.putExtra("android.provider.extra.APP_PACKAGE", getContext().getPackageName());
          it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          getContext().startActivity(it);
        }
      }
    } catch (Throwable t) { }
    JSObject o = new JSObject();
    o.put("on", notifOn());
    call.resolve(o);
  }

  @PluginMethod
  public void getVol(PluginCall call) {
    AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
    int mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    int cu = am.getStreamVolume(AudioManager.STREAM_MUSIC);
    JSObject o = new JSObject();
    o.put("v", mx > 0 ? (double) cu / mx : 0);
    o.put("max", mx);
    call.resolve(o);
  }

  @PluginMethod
  public void vol(PluginCall call) {
    Double d = call.getDouble("v", 0.0);
    AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
    int mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    double x = Math.max(0.0, Math.min(1.0, d));
    am.setStreamVolume(AudioManager.STREAM_MUSIC, (int) Math.round(x * mx), 0);
    call.resolve();
  }

  @PluginMethod
  public void getBright(final PluginCall call) {
    ui(() -> {
      float b = 0.5f;
      try {
        b = getActivity().getWindow().getAttributes().screenBrightness;
        if (b < 0) {
          int s = Settings.System.getInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
          b = s / 255f;
        }
      } catch (Exception e) { }
      JSObject o = new JSObject();
      o.put("v", b);
      call.resolve(o);
    });
  }

  @PluginMethod
  public void cap(PluginCall call) {
    final int h = call.getInt("h", 0);
    ui(() -> applyMax(h));
    call.resolve();
  }

  @PluginMethod
  public void audio(PluginCall call) {
    final int idx = call.getInt("i", 0);
    ui(() -> {
      if (vlc != null) {
        int id = vlcTrackId(true, idx);
        if (id >= 0) vlc.setAudioTrack(id);
        handler.postDelayed(new Runnable() {
          public void run() {
            if (vlc != null) notifyListeners("pl", snapV("tracks"));
          }
        }, 300);
        return;
      }
      if (player != null) {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build());
      }
      select(C.TRACK_TYPE_AUDIO, idx);
    });
    call.resolve();
  }

  @PluginMethod
  public void sub(PluginCall call) {
    final int idx = call.getInt("i", -1);
    ui(() -> {
      if (vlc != null) {
        vlc.setSpuTrack(idx < 0 ? -1 : vlcTrackId(false, idx));
        handler.postDelayed(new Runnable() {
          public void run() {
            if (vlc != null) notifyListeners("pl", snapV("tracks"));
          }
        }, 300);
        return;
      }
      if (player == null) return;
      if (idx < 0) {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
      } else {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
        select(C.TRACK_TYPE_TEXT, idx);
      }
    });
    call.resolve();
  }

  private void select(int type, int idx) {
    if (player == null) return;
    int n = 0;
    for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
      if (g.getType() != type) continue;
      for (int i = 0; i < g.length; i++) {
        if (n == idx) {
          player.setTrackSelectionParameters(
            player.getTrackSelectionParameters().buildUpon()
              .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), i))
              .build());
          return;
        }
        n++;
      }
    }
  }

  @PluginMethod
  public void fx(PluginCall call) {
    fxBoost = call.getInt("boost", 100);
    fxBass = call.getInt("bass", 0);
    fxEq = Boolean.TRUE.equals(call.getBoolean("eq", false));
    final boolean vc = Boolean.TRUE.equals(call.getBoolean("voice", false));
    vcOn = vc;
    try {
      JSArray a = call.getArray("b");
      if (a != null) {
        for (int i = 0; i < 5 && i < a.length(); i++) fxB[i] = a.getInt(i);
      }
    } catch (Exception e) { }
    ui(() -> {
      if (vlc != null) {
        vlcFx();
        if (vlcVc != vc) vlcRestart();
      } else {
        applyFx();
      }
    });
    call.resolve();
  }

  @PluginMethod
  public void pip(PluginCall call) {
    try {
      if (Build.VERSION.SDK_INT >= 26) {
        getActivity().enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
        call.resolve();
      } else {
        call.reject("PiP needs Android 8 or newer");
      }
    } catch (Exception e) {
      call.reject(String.valueOf(e.getMessage()));
    }
  }

  @PluginMethod
  public void pick(PluginCall call) {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    i.addCategory(Intent.CATEGORY_OPENABLE);
    i.setType("*/*");
    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"video/*", "audio/*", "application/x-matroska"});
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    startActivityForResult(call, i, "pickDone");
  }

  @ActivityCallback
  private void pickDone(PluginCall call, ActivityResult r) {
    if (call == null) return;
    JSArray arr = new JSArray();
    Intent d = r.getData();
    if (r.getResultCode() == Activity.RESULT_OK && d != null) {
      if (d.getClipData() != null) {
        for (int k = 0; k < d.getClipData().getItemCount(); k++) arr.put(fileInfo(d.getClipData().getItemAt(k).getUri()));
      } else if (d.getData() != null) {
        arr.put(fileInfo(d.getData()));
      }
    }
    JSObject o = new JSObject();
    o.put("files", arr);
    call.resolve(o);
  }

  private JSObject fileInfo(Uri u) {
    try {
      getContext().getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
    } catch (Exception e) { }
    String name = "";
    long size = 0;
    Cursor c = null;
    try {
      c = getContext().getContentResolver().query(u, null, null, null, null);
      if (c != null && c.moveToFirst()) {
        int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        int si = c.getColumnIndex(OpenableColumns.SIZE);
        if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni);
        if (si >= 0 && !c.isNull(si)) size = c.getLong(si);
      }
    } catch (Exception e) {
    } finally {
      if (c != null) c.close();
    }
    if (name == null || name.trim().isEmpty()) {
      String ls = u.getLastPathSegment();
      if (ls != null) {
        int k = Math.max(ls.lastIndexOf('/'), ls.lastIndexOf(':'));
        name = ls.substring(k + 1);
      }
      if (name == null || name.trim().isEmpty()) name = "Video";
    }
    JSObject o = new JSObject();
    o.put("uri", u.toString());
    o.put("name", name);
    o.put("size", size);
    return o;
  }

  // Share a video with other apps.
  @PluginMethod
  public void shareFile(PluginCall call) {
    try {
      Uri uri = Uri.parse(call.getString("uri", ""));
      if ("file".equals(uri.getScheme())) {
        uri = androidx.core.content.FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", new File(uri.getPath()));
      }
      Intent i = new Intent(Intent.ACTION_SEND);
      i.setType("video/*");
      i.putExtra(Intent.EXTRA_STREAM, uri);
      i.setClipData(ClipData.newRawUri("", uri));
      i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      getActivity().startActivity(Intent.createChooser(i, "Share video"));
      call.resolve();
    } catch (Exception e) {
      call.reject(String.valueOf(e.getMessage()));
    }
  }

  // Delete a video from the phone. Videos made by other apps need the system's own "Allow" prompt.
  @PluginMethod
  public void delFile(final PluginCall call) {
    final String u = call.getString("uri", "");
    ui(new Runnable() {
      public void run() {
        try {
          Uri uri = Uri.parse(u);
          if ("file".equals(uri.getScheme())) {
            File f = new File(uri.getPath());
            JSObject o = new JSObject();
            o.put("ok", !f.exists() || f.delete());
            call.resolve(o);
            return;
          }
          ContentResolver cr = getContext().getContentResolver();
          int n;
          try {
            n = cr.delete(uri, null, null);
          } catch (SecurityException se) {
            IntentSender is = null;
            if (Build.VERSION.SDK_INT >= 30) {
              is = MediaStore.createDeleteRequest(cr, java.util.Collections.singletonList(uri)).getIntentSender();
            } else if (Build.VERSION.SDK_INT >= 29 && se instanceof RecoverableSecurityException) {
              is = ((RecoverableSecurityException) se).getUserAction().getActionIntent().getIntentSender();
            }
            if (is == null) {
              call.reject("No permission to delete this video");
              return;
            }
            Intent it = new Intent(ActivityResultContracts.StartIntentSenderForResult.ACTION_INTENT_SENDER_REQUEST);
            it.putExtra(ActivityResultContracts.StartIntentSenderForResult.EXTRA_INTENT_SENDER_REQUEST, new IntentSenderRequest.Builder(is).build());
            startActivityForResult(call, it, "delDone");
            return;
          }
          JSObject o = new JSObject();
          o.put("ok", n > 0);
          call.resolve(o);
        } catch (Exception e) {
          call.reject(String.valueOf(e.getMessage()));
        }
      }
    });
  }

  @ActivityCallback
  private void delDone(PluginCall call, ActivityResult r) {
    if (call == null) return;
    boolean ok = r.getResultCode() == Activity.RESULT_OK;
    if (ok && Build.VERSION.SDK_INT < 30) {
      try {
        ok = getContext().getContentResolver().delete(Uri.parse(call.getString("uri", "")), null, null) > 0;
      } catch (Exception e) {
        ok = false;
      }
    }
    JSObject o = new JSObject();
    o.put("ok", ok);
    call.resolve(o);
  }

  @Override
  protected void handleOnStop() {
    if (player != null && !bgPlay) {
      try { player.pause(); } catch (Exception e) { }
    }
    if (vlc != null && !bgPlay) {
      try {
        vlcWant = false;
        wantPlay = false;
        vlc.pause();
      } catch (Throwable e) { }
    }
  }

  @Override
  protected void handleOnDestroy() {
    release();
  }
}
