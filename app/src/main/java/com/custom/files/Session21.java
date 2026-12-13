package com.custom.files;

import android.app.Notification;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

/** Lock-screen and headset controls (Android 5 and up; this class is never loaded on 4.4). */
final class Session21 {
    private final MediaSession session;

    Session21(Context c) {
        session = new MediaSession(c, "fmx");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { Player.start(); }

            @Override public void onPause() { Player.pause(); }

            @Override public void onSkipToNext() { Player.next(); }

            @Override public void onSkipToPrevious() { Player.prev(); }

            @Override public void onSeekTo(long pos) { Player.seek((int) pos); }

            @Override public void onStop() { Player.stop(); }
        });
        session.setActive(true);
    }

    void update(boolean playing) {
        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, Player.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, Player.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, Player.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, Player.duration());
        if (Player.art != null) md.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Player.art);
        session.setMetadata(md.build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, Player.position(),
                        playing ? Player.speed : 0f)
                .build());
    }

    void style(Notification.Builder b) {
        b.setVisibility(Notification.VISIBILITY_PUBLIC);
        b.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
    }

    void release() { session.release(); }
}
