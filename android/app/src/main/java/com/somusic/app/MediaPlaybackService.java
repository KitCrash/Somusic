package com.somusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.media.app.NotificationCompat.MediaStyle;

public class MediaPlaybackService extends Service {
    public static final String CHANNEL_ID = "somusic_playback";
    public static final int NOTIFICATION_ID = 3001;
    private static final String ACTION_SYNC = "com.somusic.app.SYNC_MEDIA_SERVICE";
    private static final String ACTION_SYNC_POSITION = "com.somusic.app.SYNC_MEDIA_POSITION";

    private static volatile boolean running = false;

    private MediaSessionCompat mediaSession;
    private PowerManager.WakeLock wakeLock;
    private Bitmap fallbackArtwork;
    private long lastMetadataDurationMs = -1L;

    public static boolean isRunning() {
        return running;
    }

    public static void sync(Context context) {
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        if (!store.hasTrack() && !store.isPlaying()) {
            return;
        }
        Intent intent = new Intent(context, MediaPlaybackService.class);
        intent.setAction(ACTION_SYNC);
        try {
            if (store.isPlaying()) {
                ContextCompat.startForegroundService(context, intent);
            } else if (running) {
                context.startService(intent);
            }
        } catch (Exception ignored) {
            if (running) {
                try {
                    context.startService(intent);
                } catch (Exception ignored2) {
                }
            }
        }
    }

    public static void syncPosition(Context context) {
        if (!running) {
            return;
        }
        PlaybackStateStore store = PlaybackStateStore.getInstance(context);
        if (!store.hasTrack() && !store.isPlaying()) {
            return;
        }
        Intent intent = new Intent(context, MediaPlaybackService.class);
        intent.setAction(ACTION_SYNC_POSITION);
        try {
            context.startService(intent);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createNotificationChannel();
        fallbackArtwork = BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher);

        mediaSession = new MediaSessionCompat(this, "SoMusicMediaSession");
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                PlaybackStateStore.getInstance(MediaPlaybackService.this).setPlaying(true);
                SoMusicMediaPlugin.dispatchMediaAction(MediaPlaybackService.this, "play", -1);
                updateNotificationAndSession();
                SoMusicWidgetProvider.updateAllWidgets(MediaPlaybackService.this);
            }

            @Override
            public void onPause() {
                PlaybackStateStore.getInstance(MediaPlaybackService.this).setPlaying(false);
                SoMusicMediaPlugin.dispatchMediaAction(MediaPlaybackService.this, "pause", -1);
                updateNotificationAndSession();
                SoMusicWidgetProvider.updateAllWidgets(MediaPlaybackService.this);
            }

            @Override
            public void onSkipToNext() {
                SoMusicMediaPlugin.dispatchMediaAction(MediaPlaybackService.this, "nexttrack", -1);
            }

            @Override
            public void onSkipToPrevious() {
                SoMusicMediaPlugin.dispatchMediaAction(MediaPlaybackService.this, "previoustrack", -1);
            }

            @Override
            public void onSeekTo(long posMs) {
                double sec = posMs / 1000.0;
                PlaybackStateStore store = PlaybackStateStore.getInstance(MediaPlaybackService.this);
                store.setPosition(sec, store.getDurationSec());
                SoMusicMediaPlugin.dispatchMediaAction(MediaPlaybackService.this, "seekto", sec);
                updatePlaybackStateOnly();
                SoMusicWidgetProvider.updateWidgetTimers(MediaPlaybackService.this);
            }
        });
        mediaSession.setActive(true);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SoMusic:PlaybackWakeLock");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_SYNC_POSITION.equals(intent.getAction())) {
            updatePlaybackStateOnly();
        } else {
            updateNotificationAndSession();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        releaseWakeLock();
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void updatePlaybackStateOnly() {
        if (mediaSession == null) return;
        PlaybackStateStore store = PlaybackStateStore.getInstance(this);
        boolean playing = store.isPlaying();
        long posMs = Math.max(0L, (long) (store.getPositionSec() * 1000.0));
        long durMs = Math.max(0L, (long) (store.getDurationSec() * 1000.0));

        if (durMs != lastMetadataDurationMs) {
            updateMediaMetadata(store, durMs);
        }

        PlaybackStateCompat state = new PlaybackStateCompat.Builder()
                .setActions(supportedActions())
                .setState(
                        playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED,
                        posMs,
                        playing ? 1.0f : 0.0f
                )
                .build();
        mediaSession.setPlaybackState(state);
    }

    private void updateNotificationAndSession() {
        if (mediaSession == null) return;
        PlaybackStateStore store = PlaybackStateStore.getInstance(this);
        boolean playing = store.isPlaying();
        long posMs = Math.max(0L, (long) (store.getPositionSec() * 1000.0));
        long durMs = Math.max(0L, (long) (store.getDurationSec() * 1000.0));
        Bitmap art = store.getArtwork() != null ? store.getArtwork() : fallbackArtwork;

        updateMediaMetadata(store, durMs);

        PlaybackStateCompat state = new PlaybackStateCompat.Builder()
                .setActions(supportedActions())
                .setState(
                        playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED,
                        posMs,
                        playing ? 1.0f : 0.0f
                )
                .build();
        mediaSession.setPlaybackState(state);

        Notification notification = buildNotification(store, art, playing);

        if (playing) {
            acquireWakeLock();
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIFICATION_ID, notification);
                }
            } catch (Exception e) {
                try {
                    NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification);
                } catch (SecurityException ignored) {
                }
            }
        } else {
            releaseWakeLock();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_DETACH);
            } else {
                stopForeground(false);
            }
            try {
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification);
            } catch (SecurityException ignored) {
            }
        }
    }

    private void updateMediaMetadata(PlaybackStateStore store, long durMs) {
        lastMetadataDurationMs = durMs;
        Bitmap art = store.getArtwork() != null ? store.getArtwork() : fallbackArtwork;
        MediaMetadataCompat.Builder metaBuilder = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, store.getTitle())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, store.getArtist())
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, store.getAlbum())
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durMs);
        if (art != null) {
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        }
        mediaSession.setMetadata(metaBuilder.build());
    }

    private static long supportedActions() {
        return PlaybackStateCompat.ACTION_PLAY
                | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE
                | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                | PlaybackStateCompat.ACTION_SEEK_TO;
    }

    private Notification buildNotification(PlaybackStateStore store, Bitmap art, boolean playing) {
        Intent launchIntent = new Intent(this, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPending = PendingIntent.getActivity(
                this, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        PendingIntent prevPending = actionPending(1, MediaActionReceiver.ACTION_PREV);
        PendingIntent togglePending = actionPending(2, MediaActionReceiver.ACTION_TOGGLE);
        PendingIntent nextPending = actionPending(3, MediaActionReceiver.ACTION_NEXT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_music_note)
                .setContentTitle(store.getTitle())
                .setContentText(store.getArtist())
                .setSubText(store.getAlbum())
                .setLargeIcon(art)
                .setContentIntent(contentPending)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .addAction(R.drawable.ic_skip_previous, "Previous", prevPending)
                .addAction(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow,
                        playing ? "Pause" : "Play",
                        togglePending
                )
                .addAction(R.drawable.ic_skip_next, "Next", nextPending)
                .setStyle(new MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));

        return builder.build();
    }

    private PendingIntent actionPending(int requestCode, String action) {
        Intent i = new Intent(this, MediaActionReceiver.class);
        i.setAction(action);
        return PendingIntent.getBroadcast(
                this,
                requestCode,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Music Playback",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Playback controls and now playing info");
            channel.setShowBadge(false);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Exception ignored) {
        }
    }
}
