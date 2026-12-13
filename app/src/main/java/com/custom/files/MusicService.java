package com.custom.files;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Keeps music playing in the background, with notification, lock-screen and headset controls. */
public final class MusicService extends Service implements Player.Listener {
    static final String A_TOGGLE = "fmx.toggle", A_NEXT = "fmx.next", A_PREV = "fmx.prev", A_CLOSE = "fmx.close";
    private static final int ID = 7;
    private Session21 session; // null on Android 4.4
    private boolean foreground;

    @Override
    public void onCreate() {
        super.onCreate();
        if (C.SDK >= 21) session = new Session21(this);
        Player.add(this);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (A_TOGGLE.equals(a)) Player.toggle();
        else if (A_NEXT.equals(a)) Player.next();
        else if (A_PREV.equals(a)) Player.prev();
        else if (A_CLOSE.equals(a)) Player.stop();
        changed();
        return START_NOT_STICKY;
    }

    private PendingIntent action(String a, int code) {
        return PendingIntent.getService(this, code, new Intent(this, MusicService.class).setAction(a),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void changed() {
        if (!Player.active()) {
            stopForeground(true);
            foreground = false;
            stopSelf();
            return;
        }
        boolean playing = Player.playing();
        if (session != null) session.update(playing);

        Intent open = new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_MUSIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification.Builder b = C.notification(this, "music", "נגן מוזיקה", true)
                .setSmallIcon(C.small(R.drawable.ic_audio, R.drawable.nt_audio))
                .setContentTitle(Player.title)
                .setContentText(Player.artist.isEmpty() ? Player.album : Player.artist)
                .setLargeIcon(Player.art)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(action(A_CLOSE, 4))
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(C.small(R.drawable.ic_prev, R.drawable.nt_prev), "הקודם", action(A_PREV, 1))
                .addAction(playing ? C.small(R.drawable.ic_pause, R.drawable.nt_pause) : C.small(R.drawable.ic_play, R.drawable.nt_play),
                        playing ? "השהה" : "נגן", action(A_TOGGLE, 2))
                .addAction(C.small(R.drawable.ic_next, R.drawable.nt_next), "הבא", action(A_NEXT, 3));
        if (session != null) { // 4.4 has room for three buttons; there a swipe closes the player
            b.addAction(R.drawable.ic_close, "סגור", action(A_CLOSE, 4));
            session.style(b);
        }
        Notification n = b.build();
        if (playing) {
            try {
                startForeground(ID, n);
                foreground = true;
            } catch (Exception e) { // background start not allowed: still show the controls
                C.nm(this).notify(ID, n);
            }
        } else {
            if (foreground) {
                stopForeground(false); // keep the notification so it can be resumed
                foreground = false;
            }
            C.nm(this).notify(ID, n);
        }
    }

    @Override
    public void onDestroy() {
        Player.remove(this);
        if (session != null) session.release();
        C.nm(this).cancel(ID);
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (!Player.playing()) {
            Player.stop();
            stopSelf();
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
