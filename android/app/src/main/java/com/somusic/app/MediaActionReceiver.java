package com.somusic.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class MediaActionReceiver extends BroadcastReceiver {
    public static final String ACTION_PREV = "com.somusic.app.MEDIA_PREV";
    public static final String ACTION_TOGGLE = "com.somusic.app.MEDIA_TOGGLE";
    public static final String ACTION_PLAY = "com.somusic.app.MEDIA_PLAY";
    public static final String ACTION_PAUSE = "com.somusic.app.MEDIA_PAUSE";
    public static final String ACTION_NEXT = "com.somusic.app.MEDIA_NEXT";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        if (!store.hasTrack()) {
            Intent launch = new Intent(context, MainActivity.class);
            launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(launch);
            return;
        }
        switch (action) {
            case ACTION_PREV:
                SoMusicMediaPlugin.dispatchMediaAction(context, "previoustrack", -1);
                break;
            case ACTION_NEXT:
                SoMusicMediaPlugin.dispatchMediaAction(context, "nexttrack", -1);
                break;
            case ACTION_PLAY:
                store.setPlaying(true);
                SoMusicMediaPlugin.dispatchMediaAction(context, "play", -1);
                break;
            case ACTION_PAUSE:
                store.setPlaying(false);
                SoMusicMediaPlugin.dispatchMediaAction(context, "pause", -1);
                break;
            case ACTION_TOGGLE:
                boolean nextPlaying = !store.isPlaying();
                store.setPlaying(nextPlaying);
                SoMusicMediaPlugin.dispatchMediaAction(context, nextPlaying ? "play" : "pause", -1);
                break;
            default:
                break;
        }
        MediaPlaybackService.sync(context);
        SoMusicWidgetProvider.updateAllWidgets(context);
    }
}
