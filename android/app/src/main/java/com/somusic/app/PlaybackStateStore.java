package com.somusic.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PlaybackStateStore {
    private static final String PREFS = "somusic_playback_state";
    private static PlaybackStateStore instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final ExecutorService artExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private String title = "SoMusic";
    private String artist = "Tap to play music";
    private String album = "SoMusic";
    private String thumbUrl = "";
    private Bitmap artwork;
    private Bitmap widgetArtwork;
    private String loadedArtUrl = "";
    private boolean playing = false;
    private double positionSec = 0;
    private double durationSec = 0;

    public interface ArtworkListener {
        void onArtworkReady();
    }

    private PlaybackStateStore(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.title = prefs.getString("title", "SoMusic");
        this.artist = prefs.getString("artist", "Tap to play music");
        this.album = prefs.getString("album", "SoMusic");
        this.thumbUrl = prefs.getString("thumbUrl", "");
        this.durationSec = prefs.getFloat("durationSec", 0f);
    }

    public static synchronized PlaybackStateStore getInstance(Context context) {
        if (instance == null) {
            instance = new PlaybackStateStore(context);
        }
        return instance;
    }

    public synchronized void setMetadata(String title, String artist, String album, String thumbUrl, ArtworkListener listener) {
        this.title = (title != null && !title.isEmpty()) ? title : "SoMusic";
        this.artist = (artist != null && !artist.isEmpty()) ? artist : "Unknown artist";
        this.album = (album != null && !album.isEmpty()) ? album : "SoMusic";
        String nextThumb = thumbUrl != null ? thumbUrl.trim() : "";
        boolean thumbChanged = !nextThumb.equals(this.thumbUrl);
        this.thumbUrl = nextThumb;

        prefs.edit()
                .putString("title", this.title)
                .putString("artist", this.artist)
                .putString("album", this.album)
                .putString("thumbUrl", this.thumbUrl)
                .apply();

        if (nextThumb.isEmpty()) {
            this.artwork = null;
            this.widgetArtwork = null;
            this.loadedArtUrl = "";
            return;
        }

        if (thumbChanged || (!nextThumb.equals(this.loadedArtUrl))) {
            loadArtworkAsync(nextThumb, listener);
        }
    }

    public synchronized void setPlaying(boolean playing) {
        this.playing = playing;
    }

    public synchronized void setPosition(double positionSec, double durationSec) {
        if (Double.isFinite(positionSec) && positionSec >= 0) {
            this.positionSec = positionSec;
        }
        if (Double.isFinite(durationSec) && durationSec > 0) {
            this.durationSec = durationSec;
            prefs.edit().putFloat("durationSec", (float) durationSec).apply();
        }
    }

    public synchronized String getTitle() { return title; }
    public synchronized String getArtist() { return artist; }
    public synchronized String getAlbum() { return album; }
    public synchronized String getThumbUrl() { return thumbUrl; }
    public synchronized Bitmap getArtwork() { return artwork; }
    public synchronized Bitmap getWidgetArtwork() { return widgetArtwork; }
    public synchronized boolean isPlaying() { return playing; }
    public synchronized double getPositionSec() { return positionSec; }
    public synchronized double getDurationSec() { return durationSec; }

    public synchronized boolean hasTrack() {
        return title != null && !title.isEmpty() && !("SoMusic".equals(title) && "Tap to play music".equals(artist));
    }

    public synchronized String formatTimeLine() {
        String stateLabel = playing ? "Playing" : (hasTrack() ? "Paused" : "Ready");
        if (durationSec > 0) {
            return stateLabel + " • " + formatSec((long) positionSec) + " / " + formatSec((long) durationSec);
        }
        return stateLabel;
    }

    private static String formatSec(long totalSec) {
        if (totalSec < 0) totalSec = 0;
        long mins = totalSec / 60;
        long secs = totalSec % 60;
        return mins + ":" + (secs < 10 ? "0" : "") + secs;
    }

    private void loadArtworkAsync(String urlStr, ArtworkListener listener) {
        artExecutor.execute(() -> {
            Bitmap downloaded = null;
            HttpURLConnection conn = null;
            try {
                URL url = new URL(urlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(7000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream is = conn.getInputStream()) {
                        Bitmap raw = BitmapFactory.decodeStream(is);
                        if (raw != null) {
                            downloaded = scaleCenterCrop(raw, 256);
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }

            if (downloaded != null) {
                Bitmap rounded = roundCorners(scaleCenterCrop(downloaded, 160), 22f);
                synchronized (PlaybackStateStore.this) {
                    if (!urlStr.equals(this.thumbUrl)) {
                        return;
                    }
                    this.artwork = downloaded;
                    this.widgetArtwork = rounded;
                    this.loadedArtUrl = urlStr;
                }
                if (listener != null) {
                    mainHandler.post(listener::onArtworkReady);
                }
            }
        });
    }

    private static Bitmap scaleCenterCrop(Bitmap src, int size) {
        int w = src.getWidth();
        int h = src.getHeight();
        int min = Math.min(w, h);
        int x = (w - min) / 2;
        int y = (h - min) / 2;
        Bitmap cropped = Bitmap.createBitmap(src, x, y, min, min);
        if (min == size) return cropped;
        return Bitmap.createScaledBitmap(cropped, size, size, true);
    }

    private static Bitmap roundCorners(Bitmap src, float radius) {
        Bitmap output = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Rect rect = new Rect(0, 0, src.getWidth(), src.getHeight());
        RectF rectF = new RectF(rect);
        canvas.drawRoundRect(rectF, radius, radius, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(src, rect, rect, paint);
        return output;
    }
}
