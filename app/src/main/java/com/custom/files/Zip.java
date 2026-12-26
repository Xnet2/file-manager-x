package com.custom.files;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/** Looking inside ZIP archives without extracting them. */
final class Zip {
    /** Folder path inside the archive ("" = top) → its rows. */
    private static HashMap<String, ArrayList<FileItem>> cache;
    private static String cacheKey = "";

    static boolean is(String name) {
        String e = Fx.ext(name);
        return "zip".equals(e) || "jar".equals(e);
    }

    /** Entry name → clean relative path, or null when it must be ignored. */
    static String clean(String n) {
        n = n.replace('\\', '/');
        StringBuilder sb = new StringBuilder();
        for (String s : n.split("/")) {
            if (s.isEmpty() || s.equals(".")) continue;
            if (s.equals("..")) return null;
            if (sb.length() > 0) sb.append('/');
            sb.append(s);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    static synchronized ArrayList<FileItem> list(File zip, String path, boolean hidden) throws IOException {
        String key = zip.getPath() + "|" + zip.length() + "|" + zip.lastModified();
        if (cache == null || !key.equals(cacheKey)) {
            cache = index(zip);
            cacheKey = key;
        }
        ArrayList<FileItem> out = new ArrayList<>();
        ArrayList<FileItem> rows = cache.get(path);
        if (rows != null) for (FileItem r : rows) {
            if (!hidden && r.name.startsWith(".")) continue;
            FileItem it = new FileItem(zip, r.zipPath, r.dir, r.size, r.modified);
            if (r.dir) {
                int n = 0;
                ArrayList<FileItem> c = cache.get(r.zipPath);
                if (c != null) for (FileItem x : c) if (hidden || !x.name.startsWith(".")) n++;
                it.count = n;
            }
            out.add(it);
        }
        return out;
    }

    private static HashMap<String, ArrayList<FileItem>> index(File zip) throws IOException {
        HashMap<String, ArrayList<FileItem>> m = new HashMap<>();
        m.put("", new ArrayList<>());
        try (ZipFile zf = open(zip)) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String p = clean(e.getName());
                if (p == null) continue;
                long t = Math.max(0, e.getTime());
                if (e.isDirectory() || e.getName().endsWith("\\")) folder(m, zip, p, t);
                else folder(m, zip, parent(p), t).add(new FileItem(zip, p, false, Math.max(0, e.getSize()), t));
            }
        }
        return m;
    }

    private static String parent(String p) {
        int i = p.lastIndexOf('/');
        return i < 0 ? "" : p.substring(0, i);
    }

    /** Many archives have no entries for the folders themselves, so they are created on demand. */
    private static ArrayList<FileItem> folder(HashMap<String, ArrayList<FileItem>> m, File zip, String p, long time) {
        ArrayList<FileItem> l = m.get(p);
        if (l != null) return l;
        l = new ArrayList<>();
        m.put(p, l);
        folder(m, zip, parent(p), time).add(new FileItem(zip, p, true, 0, time));
        return l;
    }

    private static ZipFile open(File zip) throws IOException {
        if (!zip.exists()) throw new IOException("הקובץ לא קיים");
        try {
            return Fx.openZip(zip);
        } catch (ZipException e) {
            throw new IOException("לא ניתן לפתוח את הארכיון.\nייתכן שהוא פגום או מוגן בסיסמה");
        }
    }

    private static void write(ZipFile zf, ZipEntry e, File out, Ops.Op op, byte[] buf) throws IOException {
        File par = out.getParentFile();
        if (par != null) par.mkdirs();
        op.cur = out.getName();
        try (InputStream in = zf.getInputStream(e); OutputStream os = new FileOutputStream(out)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                op.check();
                os.write(buf, 0, n);
                op.done += n;
            }
        } catch (ZipException x) {
            out.delete();
            throw new IOException("לא ניתן לחלץ את " + out.getName() + " (פגום או מוגן בסיסמה)");
        } catch (Ops.Cancelled | IOException x) {
            out.delete();
            throw x;
        }
        if (e.getTime() > 0) out.setLastModified(e.getTime());
    }

    /** Extract the chosen rows (files and whole folders) of the folder `base` into `dest`. */
    static void extract(File zip, String base, List<String> paths, File dest, Ops.Op op) throws IOException {
        try (ZipFile zf = open(zip)) {
            ArrayList<ZipEntry> todo = new ArrayList<>();
            ArrayList<String> names = new ArrayList<>();
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String p = clean(e.getName());
                if (p == null || p.equals(base)) continue;
                for (String s : paths) {
                    if (!s.isEmpty() && !p.equals(s) && !p.startsWith(s + "/")) continue; // "" = everything
                    todo.add(e);
                    names.add(base.isEmpty() ? p : p.substring(base.length() + 1));
                    op.total += Math.max(0, e.getSize());
                    break;
                }
            }
            if (!dest.exists() && !dest.mkdirs()) throw new IOException("לא ניתן ליצור את התיקיה " + dest.getName());
            byte[] buf = new byte[1 << 16];
            for (int i = 0; i < todo.size(); i++) {
                op.check();
                ZipEntry e = todo.get(i);
                File out = new File(dest, names.get(i));
                if (e.isDirectory()) { out.mkdirs(); continue; }
                write(zf, e, out, op, buf);
                op.scan(out);
            }
        } catch (Ops.Cancelled c) {
            Fx.deleteTree(dest, null);
            throw c;
        }
    }

    // ------------------------------------------------------------ opening one file

    private static File tempRoot(Context c) {
        File d = C.SDK < 24 ? c.getExternalCacheDir() : null; // other apps get a plain path there, see Provider.uri
        return new File(d != null ? d : c.getCacheDir(), "zip");
    }

    static boolean isTemp(Context c, File f) { return f.getPath().startsWith(tempRoot(c).getPath() + "/"); }

    static void clearTemp(Context c) {
        try { if (tempRoot(c).exists()) Fx.deleteTree(tempRoot(c), null); } catch (Exception ignored) { }
    }

    static File tempFile(Context c, File zip, String path) {
        String key = Integer.toHexString((zip.getPath() + zip.length() + zip.lastModified()).hashCode());
        return new File(tempRoot(c), key + "/" + path);
    }

    static File tempFor(Context c, FileItem it) {
        return tempFile(c, new File(it.file.getParent() + "|" + it.modified + "|" + it.size), it.name);
    }

    /** Copy one entry to the cache (read-only: changes would not get back into the archive). */
    static void toTemp(File zip, String path, File out, Ops.Op op) throws IOException {
        if (out.exists() && !out.canWrite()) return; // complete (a half-written file is still writable)
        try (ZipFile zf = open(zip)) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory() || !path.equals(clean(e.getName()))) continue;
                op.total = Math.max(0, e.getSize());
                File par = out.getParentFile();
                if (par != null) par.mkdirs();
                if (par != null && par.getUsableSpace() < op.total + (16L << 20)) throw new IOException("אין מספיק מקום פנוי לפתיחת הקובץ");
                write(zf, e, out, op, new byte[1 << 16]);
                out.setReadOnly();
                return;
            }
        }
        throw new IOException("הקובץ לא נמצא בארכיון");
    }
}
