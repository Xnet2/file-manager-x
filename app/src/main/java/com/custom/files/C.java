package com.custom.files;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;

/**
 * Compatibility with old Android versions, down to 4.4 (API 19). Newer phones use the real system features;
 * every call that old versions lack goes through here.
 */
final class C {
    static final int SDK = Build.VERSION.SDK_INT;
    private static final boolean L = SDK >= 21;
    /** Playback speed can be changed. */
    static final boolean SPEED = SDK >= 23;

    // ------------------------------------------------------------ look

    static void icon(ImageView v, int res) {
        if (L || res == 0) v.setImageResource(res);
        else v.setImageDrawable(new OldUi.Icon(v.getContext(), res));
    }

    static void tint(ImageView v, ColorStateList c) {
        if (L) v.setImageTintList(c);
        else v.setColorFilter(c.getDefaultColor(), PorterDuff.Mode.SRC_IN);
    }

    static void bgTint(View v, ColorStateList c) {
        if (L) v.setBackgroundTintList(c);
        else if (v.getBackground() instanceof GradientDrawable) ((GradientDrawable) v.getBackground()).setColor(c.getDefaultColor());
    }

    static void elev(View v, float e) { if (L) v.setElevation(e); }

    static void clip(View v) { if (L) v.setClipToOutline(true); }

    /** A null mask with no content means a round ripple that is not limited to the view. */
    static Drawable ripple(int color, Drawable content, Drawable mask) {
        if (L) return new RippleDrawable(ColorStateList.valueOf(color), content, mask);
        if (mask instanceof GradientDrawable) ((GradientDrawable) mask).setColor(color);
        else if (mask instanceof ColorDrawable) ((ColorDrawable) mask).setColor(color);
        else mask = Ui.round(color, 12);
        return new OldUi.Press(content, mask);
    }

    static void check(CheckBox b, ColorStateList c) {
        if (L) b.setButtonTintList(c);
        else b.setButtonDrawable(new OldUi.Check(c.getDefaultColor()));
    }

    static void spin(ProgressBar b, ColorStateList c) {
        if (L) b.setIndeterminateTintList(c);
        else if (b.getIndeterminateDrawable() != null) b.getIndeterminateDrawable().setColorFilter(c.getDefaultColor(), PorterDuff.Mode.SRC_IN);
    }

    static void bar(ProgressBar b, ColorStateList c) {
        if (L) { b.setProgressTintList(c); return; }
        b.setProgressDrawable(new OldUi.Line(c.getDefaultColor()));
        if (b instanceof SeekBar) thumb((SeekBar) b, c);
    }

    static void barBack(ProgressBar b, ColorStateList c) {
        if (L) b.setProgressBackgroundTintList(c);
        else if (b.getProgressDrawable() instanceof OldUi.Line) ((OldUi.Line) b.getProgressDrawable()).back = c.getDefaultColor();
    }

    static void thumb(SeekBar b, ColorStateList c) {
        if (L) { b.setThumbTintList(c); return; }
        GradientDrawable g = Ui.oval(c.getDefaultColor());
        g.setSize(Ui.dp(18), Ui.dp(18));
        b.setThumb(g);
        b.setThumbOffset(Ui.dp(9));
    }

    /** Keeps "12 MB" in its own direction inside Hebrew text. Old fonts show the newer marks as boxes. */
    static String ltr(String s) {
        return SDK >= 24 ? "⁦" + s + "⁩" : "‎" + s + "‎";
    }

    // ------------------------------------------------------------ notifications, shortcuts

    static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

    static Notification.Builder notification(Context c, String id, String name, boolean quiet) {
        if (SDK < 26) return new Notification.Builder(c);
        NotificationChannel ch = new NotificationChannel(id, name, quiet ? NotificationManager.IMPORTANCE_LOW : NotificationManager.IMPORTANCE_DEFAULT);
        if (quiet) ch.setShowBadge(false);
        nm(c).createNotificationChannel(ch);
        return new Notification.Builder(c, id);
    }

    /** Notification icons cannot be drawn by the app, so 4.4 gets ready-made pictures. */
    static int small(int vector, int picture) { return L ? vector : picture; }

    static boolean shortcut(Context c, String id, String label, Intent open) {
        if (SDK >= 26) return shortcut26(c, id, label, open);
        Intent i = new Intent("com.android.launcher.action.INSTALL_SHORTCUT");
        i.putExtra(Intent.EXTRA_SHORTCUT_INTENT, open);
        i.putExtra(Intent.EXTRA_SHORTCUT_NAME, label);
        i.putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource.fromContext(c, R.mipmap.ic_launcher));
        c.sendBroadcast(i);
        return true;
    }

    private static boolean shortcut26(Context c, String id, String label, Intent open) {
        ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
        if (sm == null || !sm.isRequestPinShortcutSupported()) return false;
        return sm.requestPinShortcut(new ShortcutInfo.Builder(c, id).setShortLabel(label)
                .setIcon(Icon.createWithResource(c, R.mipmap.ic_launcher)).setIntent(open).build(), null);
    }

    // ------------------------------------------------------------ sound

    static void audioType(MediaPlayer mp, boolean movie) {
        if (L) mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(movie ? AudioAttributes.CONTENT_TYPE_MOVIE : AudioAttributes.CONTENT_TYPE_MUSIC).build());
        else mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
    }

    /** Also starts playback, like the system call. */
    static void speed(MediaPlayer mp, float s) {
        if (SPEED) mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(s));
    }

    static void seek(MediaPlayer mp, int ms) {
        if (SDK >= 26) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST_SYNC);
        else mp.seekTo(ms);
    }

    /** Asking other apps to stop their sound. */
    static final class Focus {
        private final AudioManager am;
        private final AudioManager.OnAudioFocusChangeListener l;
        private final boolean music;
        private Object request;

        Focus(Context c, boolean music, AudioManager.OnAudioFocusChangeListener l) {
            am = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
            this.music = music;
            this.l = l;
        }

        boolean request() {
            int r = SDK >= 26 ? request26() : am.requestAudioFocus(l, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            return r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }

        private int request26() {
            if (request == null) {
                AudioFocusRequest.Builder b = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN);
                if (music) b.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setWillPauseWhenDucked(false);
                request = b.setOnAudioFocusChangeListener(l).build();
            }
            return am.requestAudioFocus((AudioFocusRequest) request);
        }

        void abandon() {
            if (SDK < 26) am.abandonAudioFocus(l);
            else if (request != null) abandon26();
        }

        private void abandon26() { am.abandonAudioFocusRequest((AudioFocusRequest) request); }
    }

    // ------------------------------------------------------------ files

    /** {1 if folder, size, modified time} */
    static long[] stat(File f) {
        if (SDK >= 26) try { return stat26(f); } catch (Exception ignored) { }
        boolean d = f.isDirectory();
        return new long[]{d ? 1 : 0, d ? 0 : f.length(), f.lastModified()};
    }

    private static long[] stat26(File f) throws IOException {
        BasicFileAttributes at = Files.readAttributes(f.toPath(), BasicFileAttributes.class);
        return new long[]{at.isDirectory() ? 1 : 0, at.size(), at.lastModifiedTime().toMillis()};
    }

    static boolean isLink(File f) {
        try {
            if (SDK >= 26) return isLink26(f);
            File p = f.getParentFile();
            File x = p == null ? f : new File(p.getCanonicalFile(), f.getName());
            return !x.getCanonicalPath().equals(x.getAbsolutePath());
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isLink26(File f) { return Files.isSymbolicLink(f.toPath()); }

    static byte[] readAll(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) Math.min(Integer.MAX_VALUE, r.length())];
            r.readFully(b);
            return b;
        }
    }

    static void replace(File from, File to) throws IOException {
        if (SDK >= 26) replace26(from, to);
        else if (!from.renameTo(to)) throw new IOException("rename");
    }

    private static void replace26(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** All mounted drives the system knows: {path, "1" when primary, description}. */
    static ArrayList<String[]> volumes(Context c) {
        ArrayList<String[]> out = new ArrayList<>();
        StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
        try {
            if (SDK >= 24) volumes24(c, sm, out);
            else volumesOld(c, sm, out);
        } catch (Throwable ignored) { } // hidden functions may be missing
        return out;
    }

    private static void volumes24(Context c, StorageManager sm, ArrayList<String[]> out) {
        for (StorageVolume v : sm.getStorageVolumes()) {
            String st = v.getState();
            if (!"mounted".equals(st) && !"mounted_ro".equals(st)) continue;
            String path = null;
            if (SDK >= 30) path = v.getDirectory() == null ? null : v.getDirectory().getPath();
            else try { path = (String) StorageVolume.class.getMethod("getPath").invoke(v); } catch (Exception ignored) { }
            if (path == null && v.getUuid() != null) path = "/storage/" + v.getUuid();
            if (path != null) out.add(new String[]{path, v.isPrimary() ? "1" : "0", String.valueOf(v.getDescription(c))});
        }
    }

    private static void volumesOld(Context c, StorageManager sm, ArrayList<String[]> out) throws Exception {
        Object[] all = (Object[]) StorageManager.class.getMethod("getVolumeList").invoke(sm);
        Method state = StorageManager.class.getMethod("getVolumeState", String.class);
        for (Object v : all) {
            String path = (String) v.getClass().getMethod("getPath").invoke(v);
            if (!String.valueOf(state.invoke(sm, path)).startsWith("mounted")) continue;
            boolean primary = (Boolean) v.getClass().getMethod("isPrimary").invoke(v);
            String about = path;
            try { about += " " + v.getClass().getMethod("getDescription", Context.class).invoke(v, c); } catch (Exception ignored) { }
            out.add(new String[]{path, primary ? "1" : "0", about});
        }
    }

    /** Android 4.4 does not let apps change files on the SD card: say so instead of a vague error. */
    static String why(Context c, File f, String message) {
        if (SDK != 19 || f == null) return message;
        Storage.Vol v = Storage.of(c, f);
        return v == null || v.primary ? message : "אנדרואיד 4.4 לא מאפשר לשנות קבצים בכרטיס ה-SD";
    }
}
