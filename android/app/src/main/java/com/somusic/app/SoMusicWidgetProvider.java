package com.somusic.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.RemoteViews;

public class SoMusicWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_PREV = "com.somusic.app.WIDGET_PREV";
    public static final String ACTION_WIDGET_TOGGLE = "com.somusic.app.WIDGET_TOGGLE";
    public static final String ACTION_WIDGET_NEXT = "com.somusic.app.WIDGET_NEXT";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (!ACTION_WIDGET_PREV.equals(action)
                && !ACTION_WIDGET_NEXT.equals(action)
                && !ACTION_WIDGET_TOGGLE.equals(action)) {
            return;
        }
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        if (!store.hasTrack()) {
            Intent launchIntent = new Intent(context, MainActivity.class);
            launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(launchIntent);
            return;
        }
        if (ACTION_WIDGET_PREV.equals(action)) {
            SoMusicMediaPlugin.dispatchMediaAction(context, "previoustrack", -1);
            updateAllWidgets(context);
        } else if (ACTION_WIDGET_NEXT.equals(action)) {
            SoMusicMediaPlugin.dispatchMediaAction(context, "nexttrack", -1);
            updateAllWidgets(context);
        } else if (ACTION_WIDGET_TOGGLE.equals(action)) {
            boolean nextPlaying = !store.isPlaying();
            store.setPlaying(nextPlaying);
            SoMusicMediaPlugin.dispatchMediaAction(context, nextPlaying ? "play" : "pause", -1);
            MediaPlaybackService.sync(context);
            updateAllWidgets(context);
        }
    }

    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        ComponentName cn = new ComponentName(context, SoMusicWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(cn);
        if (ids == null || ids.length == 0) return;
        for (int id : ids) {
            updateSingleWidget(context, manager, id);
        }
    }

    public static void updateWidgetTimers(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        ComponentName cn = new ComponentName(context, SoMusicWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(cn);
        if (ids == null || ids.length == 0) return;
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_somusic);
        views.setTextViewText(R.id.widget_status, store.formatTimeLine());
        manager.partiallyUpdateAppWidget(ids, views);
    }

    private static void updateSingleWidget(Context context, AppWidgetManager manager, int appWidgetId) {
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_somusic);

        views.setTextViewText(R.id.widget_title, store.getTitle());
        views.setTextViewText(R.id.widget_artist, store.getArtist());
        views.setTextViewText(R.id.widget_status, store.formatTimeLine());

        Bitmap art = store.getWidgetArtwork();
        if (art != null) {
            views.setImageViewBitmap(R.id.widget_artwork, art);
        } else {
            views.setImageViewResource(R.id.widget_artwork, R.drawable.ic_music_note);
        }

        views.setImageViewResource(
                R.id.widget_play_pause,
                store.isPlaying() ? R.drawable.ic_pause_dark : R.drawable.ic_play_dark
        );

        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openAppPending = PendingIntent.getActivity(
                context, 10, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_artwork, openAppPending);
        views.setOnClickPendingIntent(R.id.widget_text_container, openAppPending);

        views.setOnClickPendingIntent(R.id.widget_prev, widgetActionPending(context, 11, ACTION_WIDGET_PREV));
        views.setOnClickPendingIntent(R.id.widget_play_pause, widgetActionPending(context, 12, ACTION_WIDGET_TOGGLE));
        views.setOnClickPendingIntent(R.id.widget_next, widgetActionPending(context, 13, ACTION_WIDGET_NEXT));

        manager.updateAppWidget(appWidgetId, views);
    }

    private static PendingIntent widgetActionPending(Context context, int requestCode, String action) {
        Intent intent = new Intent(context, SoMusicWidgetProvider.class);
        intent.setAction(action);
        return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }
}
