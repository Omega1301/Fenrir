package com.fenrir.video;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

public class PlaybackService extends Service {
    public static final String ACTION_UPDATE = "com.fenrir.video.UPDATE";
    public static final String ACTION_MEDIA_CONTROL = "com.fenrir.video.MEDIA_CONTROL";
    public static final String ACTION_PAUSE = "com.fenrir.video.PAUSE";
    public static final String ACTION_PLAY = "com.fenrir.video.PLAY";
    public static final String ACTION_STOP = "com.fenrir.video.STOP";
    public static final String EXTRA_PLAYING = "playing";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_CONTROL = "control";
    private static final String CHANNEL_ID = "fenrir_playback";
    private static final int NOTIFICATION_ID = 4107;

    private MediaSessionCompat mediaSession;
    private boolean playing;
    private String title = "Facebook video";
    private PowerManager.WakeLock wakeLock;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        mediaSession = new MediaSessionCompat(this, "FenrirVideo");
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { sendControl("play"); }
            @Override public void onPause() { sendControl("pause"); }
            @Override public void onStop() { sendControl("pause"); stopSelf(); }
        });
        mediaSession.setActive(true);
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        if (power != null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FENRIR:VideoPlayback");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && (ACTION_PAUSE.equals(intent.getAction()) || ACTION_PLAY.equals(intent.getAction()))) {
            sendControl(ACTION_PAUSE.equals(intent.getAction()) ? "pause" : "play");
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_UPDATE.equals(intent.getAction())) {
            playing = intent.getBooleanExtra(EXTRA_PLAYING, false);
            String nextTitle = intent.getStringExtra(EXTRA_TITLE);
            if (nextTitle != null && !nextTitle.trim().isEmpty()) title = nextTitle;
            updateSession();
            if (playing && wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
            if (!playing && wakeLock != null && wakeLock.isHeld()) wakeLock.release();
            startForeground(NOTIFICATION_ID, buildNotification());
        }
        return START_NOT_STICKY;
    }

    private void sendControl(String command) {
        Intent control = new Intent(ACTION_MEDIA_CONTROL);
        control.setPackage(getPackageName());
        control.putExtra(EXTRA_CONTROL, command);
        sendBroadcast(control);
    }

    private void updateSession() {
        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_STOP;
        mediaSession.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "FENRIR Video")
                .build());
        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, 0, 1f)
                .build());
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String action = playing ? ACTION_PAUSE : ACTION_PLAY;
        Intent control = new Intent(this, PlaybackService.class).setAction(action);
        PendingIntent controlIntent = PendingIntent.getService(this, 2, control,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int icon = playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
        String label = playing ? "Pause" : "Play";
        Intent stop = new Intent(this, PlaybackService.class).setAction(ACTION_STOP);\n        PendingIntent stopIntent = PendingIntent.getService(this, 3, stop,\n                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);\n        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("FENRIR Video")
                .setContentText(title)
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(icon, label, controlIntent)\n                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
                .setStyle(new MediaStyle().setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0))
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Video playback",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Background playback controls for FENRIR Video");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Override public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();\n        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
        }
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
