package com.custom.files;

import android.content.Context;
import android.os.Environment;
import android.os.StatFs;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/** Storage volumes (internal, SD card, USB) with their usage. */
final class Storage {
    static final class Vol {
        File root;
        String label;
        boolean primary;
        long total, free;
    }

    private static volatile ArrayList<Vol> cache;

    static ArrayList<Vol> list(Context c, boolean refresh) {
        ArrayList<Vol> l = cache;
        if (l != null && !refresh) return l;
        l = new ArrayList<>();
        // 1. what the system hands to apps (always has the internal storage, often misses USB drives)
        File[] dirs;
        try { dirs = c.getExternalFilesDirs(null); } catch (Exception e) { dirs = new File[0]; }
        ArrayList<String[]> known = C.volumes(c); // {path, "1" when primary, description}
        for (File d : dirs) {
            int i = d == null ? -1 : d.getPath().indexOf("/Android/data/");
            if (i <= 0) continue;
            String p = d.getPath().substring(0, i);
            String[] info = null;
            for (String[] k : known) if (k[0].equals(p)) info = k;
            add(l, p, info != null ? info[1].equals("1") : l.isEmpty(), info != null ? info[2] : p, false);
        }
        if (l.isEmpty()) add(l, Environment.getExternalStorageDirectory().getPath(), true, "", false);
        // 2. every drive the system knows, even if it does not let apps in directly
        for (String[] k : known) if (!k[1].equals("1")) add(l, k[0], false, k[2], false);
        // 3. drives that only show up in the folders themselves (car systems, TV boxes, old phones)
        ArrayList<String> more = new ArrayList<>();
        File[] in = new File("/storage").listFiles();
        if (in != null) for (File f : in) {
            if (!Volumes.candidate(f.getPath())) continue;
            String[] c1 = f.list();
            if (c1 != null && c1.length > 0) more.add(f.getPath()); // empty = usually left over from a drive that was removed
        }
        try { more.addAll(Volumes.fromMounts(new String(readSmall("/proc/mounts"), "UTF-8"))); } catch (Exception ignored) { }
        if (refresh) more.addAll(Media.otherRoots(c, l));
        for (String p : more) add(l, p, false, "usb " + p, true);
        HashMap<String, Integer> seen = new HashMap<>();
        for (Vol v : l) { // "כונן USB", "כונן USB 2" …
            Integer n = seen.get(v.label);
            seen.put(v.label, n == null ? 1 : n + 1);
            if (n != null) v.label += " " + (n + 1);
        }
        cache = l;
        return l;
    }

    /** Files under /proc have no size, so they are read to the end. */
    private static byte[] readSmall(String path) throws java.io.IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(path)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[1 << 14];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    /** guess = found by looking around: accepted only when it really opens and is not a drive already listed. */
    private static void add(ArrayList<Vol> l, String path, boolean primary, String about, boolean guess) {
        Vol v = new Vol();
        v.root = new File(path);
        for (Vol x : l) if (Volumes.same(path, x.root.getPath())) return;
        try {
            StatFs s = new StatFs(path);
            v.total = s.getTotalBytes();
            v.free = s.getAvailableBytes();
        } catch (Exception ignored) { }
        if (guess) {
            if (v.total <= 0 || v.root.listFiles() == null) return;
            try {
                String real = v.root.getCanonicalPath();
                for (Vol x : l) {
                    if (real.equals(x.root.getCanonicalPath())) return;
                    if (v.total == x.total && Math.abs(v.free - x.free) < (1 << 20)) return; // the same drive by another name
                }
            } catch (Exception ignored) { }
        }
        v.primary = primary;
        v.label = primary ? "אחסון פנימי" : Volumes.usb(about) && !Volumes.cardName(path) ? "כונן USB" : "כרטיס SD";
        l.add(v);
    }

    static Vol of(Context c, File f) {
        String p = f.getAbsolutePath();
        Vol best = null;
        for (Vol v : list(c, false)) {
            String r = v.root.getPath();
            if ((p.equals(r) || p.startsWith(r + "/")) && (best == null || r.length() > best.root.getPath().length())) best = v;
        }
        return best;
    }

    static File primaryRoot(Context c) {
        for (Vol v : list(c, false)) if (v.primary) return v.root;
        return Environment.getExternalStorageDirectory();
    }

    /** "אחסון פנימי › Download › Telegram" style location. */
    static String pretty(Context c, File f) {
        Vol v = of(c, f);
        if (v == null) return f.getPath();
        String rest = f.getAbsolutePath().substring(v.root.getPath().length());
        StringBuilder sb = new StringBuilder(v.label);
        for (String s : rest.split("/")) if (!s.isEmpty()) sb.append(" › ").append(s);
        return sb.toString();
    }
}
