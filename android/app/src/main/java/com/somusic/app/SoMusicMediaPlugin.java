package com.somusic.app;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "SoMusicMedia")
public class SoMusicMediaPlugin extends Plugin {
    private static volatile SoMusicMediaPlugin activeInstance;
    private static String pendingAction;
    private static double pendingSeekTime = -1;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    @Override
    public void load() {
        super.load();
        activeInstance = this;
        if (pendingAction != null) {
            final String action = pendingAction;
            final double seek = pendingSeekTime;
            pendingAction = null;
            pendingSeekTime = -1;
            MAIN_HANDLER.postDelayed(() -> emitToJs(action, seek), 600);
        }
    }

    @Override
    protected void handleOnDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        super.handleOnDestroy();
    }

    @PluginMethod
    public void updateMetadata(PluginCall call) {
        String title = call.getString("title", "");
        String artist = call.getString("artist", "");
        String album = call.getString("album", "");
        String thumb = call.getString("thumb", "");

        Context ctx = getContext();
        PlaybackStateStore store = PlaybackStateStore.getInstance(ctx);
        store.setMetadata(title, artist, album, thumb, () -> {
            MediaPlaybackService.sync(ctx);
            SoMusicWidgetProvider.updateAllWidgets(ctx);
        });
        MediaPlaybackService.sync(ctx);
        SoMusicWidgetProvider.updateAllWidgets(ctx);
        call.resolve();
    }

    @PluginMethod
    public void updatePlaybackState(PluginCall call) {
        boolean playing = Boolean.TRUE.equals(call.getBoolean("playing", false));
        Context ctx = getContext();
        PlaybackStateStore store = PlaybackStateStore.getInstance(ctx);
        store.setPlaying(playing);
        MediaPlaybackService.sync(ctx);
        SoMusicWidgetProvider.updateAllWidgets(ctx);
        call.resolve();
    }

    @PluginMethod
    public void updatePosition(PluginCall call) {
        Double position = call.getDouble("position", 0.0);
        Double duration = call.getDouble("duration", 0.0);
        Context ctx = getContext();
        PlaybackStateStore store = PlaybackStateStore.getInstance(ctx);
        store.setPosition(position != null ? position : 0.0, duration != null ? duration : 0.0);
        MediaPlaybackService.syncPosition(ctx);
        SoMusicWidgetProvider.updateWidgetTimers(ctx);
        call.resolve();
    }

    public static void dispatchMediaAction(Context context, String action, double seekTime) {
        SoMusicMediaPlugin plugin = activeInstance;
        if (plugin != null && plugin.getBridge() != null) {
            MAIN_HANDLER.post(() -> {
                WebView webView = plugin.getBridge().getWebView();
                if (webView != null) {
                    webView.onResume();
                    webView.resumeTimers();
                }
                plugin.emitToJs(action, seekTime);
            });
            return;
        }
        pendingAction = action;
        pendingSeekTime = seekTime;
        Intent launch = new Intent(context, MainActivity.class);
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        context.startActivity(launch);
    }

    private void emitToJs(String action, double seekTime) {
        JSObject data = new JSObject();
        data.put("action", action);
        if (seekTime >= 0) {
            data.put("seekTime", seekTime);
        }
        notifyListeners("mediaAction", data, true);
    }
}
