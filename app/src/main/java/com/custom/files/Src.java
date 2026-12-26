package com.custom.files;

import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

/**
 * A second way into folders the system keeps from ordinary file access: root, or a permission the user gave in the
 * system's folder picker. Viewing and copying out only: nothing is ever changed there.
 */
abstract class Src {
    private static Context app;
    private static volatile boolean root;

    static void init(Context c, boolean useRoot) {
        app = c.getApplicationContext();
        root = useRoot;
    }

    /** A way to read this path, or null when there is none. */
    static Src of(File f) {
        if (root) return new Root();
        return C.SDK >= 21 ? Saf.find(f) : null;
    }

    abstract ArrayList<FileItem> list(File dir) throws IOException;

    abstract InputStream open(File f) throws IOException;

    /** Called when the copy is over; false = it failed in the middle. */
    boolean finished(InputStream in) { return true; }

    // ------------------------------------------------------------ copying out

    static void copyFile(Src s, File from, File to, Ops.Op op) throws IOException {
        op.cur = from.getName();
        File par = to.getParentFile();
        if (par != null) par.mkdirs();
        boolean ok = false;
        try (InputStream in = s.open(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) {
                op.check();
                out.write(b, 0, n);
                op.done += n;
            }
            ok = s.finished(in);
        } finally {
            if (!ok) to.delete();
        }
        if (!ok) throw new IOException("לא ניתן לקרוא את " + from.getName());
    }

    void copyTree(File from, File to, Ops.Op op) throws IOException {
        op.check();
        for (FileItem it : list(from.getParentFile())) {
            if (!it.file.getName().equals(from.getName())) continue;
            copy(it, to, op);
            return;
        }
        throw new IOException("לא ניתן לקרוא את " + from.getName());
    }

    private void copy(FileItem it, File to, Ops.Op op) throws IOException {
        op.check();
        if (!it.dir) {
            copyFile(this, it.file, to, op);
            if (it.modified > 0) to.setLastModified(it.modified);
            op.scan(to);
            return;
        }
        if (!to.exists() && !to.mkdirs()) throw new IOException("לא ניתן ליצור את התיקיה " + to.getName());
        for (FileItem x : list(it.file)) copy(x, new File(to, x.name), op);
    }

    // ------------------------------------------------------------ root

    static final class Root extends Src {
        private Process open;

        private static String quote(String s) { return "'" + s.replace("'", "'\"'\"'") + "'"; }

        private static Process start(String script) throws IOException {
            Process p;
            try {
                p = Runtime.getRuntime().exec("su");
            } catch (IOException e) {
                throw new IOException("המכשיר לא פתוח לרוט");
            }
            try {
                p.getOutputStream().write(("exec 2>/dev/null\n" + script + "\nexit $?\n").getBytes("UTF-8"));
                p.getOutputStream().close();
            } catch (IOException e) {
                p.destroy();
                throw new IOException("לא ניתנה הרשאת רוט");
            }
            return p;
        }

        private static String run(String script) throws IOException {
            Process p = start(script);
            // the permission question may wait for the user, but not forever
            Thread guard = new Thread(() -> {
                try { TimeUnit.SECONDS.sleep(40); p.destroy(); } catch (InterruptedException ignored) { }
            });
            guard.start();
            try (InputStream in = p.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[1 << 14];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return o.toString("UTF-8");
            } finally {
                guard.interrupt();
                p.destroy();
            }
        }

        /** Asks for the permission; false when the phone is not rooted or the user refused. */
        static boolean available() {
            try { return run("id").contains("uid=0"); } catch (IOException e) { return false; }
        }

        /** Lines of "type|size|seconds|name"; the plain loop is for phones without a full `stat`. */
        static String script(String dir) {
            return "cd " + quote(dir) + " || exit 1\necho '#ok'\n"
                    + "r=$(stat -L -c '%F|%s|%Y|%n' -- * .[!.]* ..?*)\n"
                    + "if [ -n \"$r\" ]; then echo \"$r\"; else\n"
                    + "for f in * .[!.]* ..?*; do if [ -d \"$f\" ]; then echo \"directory|0|0|$f\"; "
                    + "elif [ -e \"$f\" ]; then echo \"file|-1|0|$f\"; fi; done; fi";
        }

        @Override
        ArrayList<FileItem> list(File dir) throws IOException {
            String s = run(script(dir.getPath()));
            if (!s.startsWith("#ok")) throw new IOException("לא ניתן לפתוח את התיקיה");
            ArrayList<FileItem> out = new ArrayList<>();
            for (String line : s.split("\n")) {
                String[] f = line.split("\\|", 4);
                if (f.length < 4 || f[3].isEmpty()) continue;
                try {
                    out.add(new FileItem(this, new File(dir, f[3]), f[0].equals("directory"),
                            Math.max(0, Long.parseLong(f[1])), Long.parseLong(f[2]) * 1000));
                } catch (NumberFormatException ignored) { }
            }
            return out;
        }

        @Override
        InputStream open(File f) throws IOException {
            open = start("cat " + quote(f.getPath()));
            return open.getInputStream();
        }

        @Override
        boolean finished(InputStream in) {
            try { return open.waitFor() == 0; } catch (InterruptedException e) { return false; }
        }
    }

    // ------------------------------------------------------------ the system's folder permission (Android 5 and up)

    static final class Saf extends Src {
        static final String AUTH = "com.android.externalstorage.documents";
        private final Uri tree;
        private final String volume;
        private final File volumeRoot;

        private Saf(Uri tree, String volume, File volumeRoot) {
            this.tree = tree;
            this.volume = volume;
            this.volumeRoot = volumeRoot;
        }

        /** "primary" or the card's id → its folder. */
        private static File rootOf(String volume) {
            if (volume.equals("primary")) return Storage.primaryRoot(app);
            for (Storage.Vol v : Storage.list(app, false)) if (v.root.getName().equalsIgnoreCase(volume)) return v.root;
            return null;
        }

        private static String idOf(File f) {
            Storage.Vol v = Storage.of(app, f);
            if (v == null) return null;
            String rel = f.getAbsolutePath().substring(v.root.getPath().length());
            return (v.primary ? "primary" : v.root.getName()) + ":" + (rel.startsWith("/") ? rel.substring(1) : rel);
        }

        static Saf find(File f) {
            String p = f.getAbsolutePath();
            try {
                for (UriPermission u : app.getContentResolver().getPersistedUriPermissions()) {
                    if (!u.isReadPermission() || !AUTH.equals(u.getUri().getAuthority())) continue;
                    String id = DocumentsContract.getTreeDocumentId(u.getUri());
                    int c = id.indexOf(':');
                    File r = c < 0 ? null : rootOf(id.substring(0, c));
                    if (r == null) continue;
                    String base = c + 1 == id.length() ? r.getPath() : r.getPath() + "/" + id.substring(c + 1);
                    if (p.equals(base) || p.startsWith(base + "/")) return new Saf(u.getUri(), id.substring(0, c), r);
                }
            } catch (Exception ignored) { }
            return null;
        }

        /** Opens the system picker at this folder. */
        static Intent ask(File dir) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            String id = idOf(dir);
            if (C.SDK >= 26 && id != null) {
                Uri at;
                if (id.startsWith("primary:Android/"))
                    at = DocumentsContract.buildDocumentUriUsingTree(DocumentsContract.buildTreeDocumentUri(AUTH, "primary:Android"), id);
                else at = DocumentsContract.buildDocumentUri(AUTH, id);
                i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, at);
            }
            return i;
        }

        private String id(File f) {
            String rel = f.getAbsolutePath().substring(volumeRoot.getPath().length());
            return volume + ":" + (rel.startsWith("/") ? rel.substring(1) : rel);
        }

        @Override
        ArrayList<FileItem> list(File dir) throws IOException {
            ArrayList<FileItem> out = new ArrayList<>();
            Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id(dir));
            String[] cols = {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};
            try (Cursor c = app.getContentResolver().query(u, cols, null, null, null)) {
                if (c == null) throw new IOException("לא ניתן לפתוח את התיקיה");
                while (c.moveToNext()) {
                    if (c.getString(0) == null) continue;
                    out.add(new FileItem(this, new File(dir, c.getString(0)), Document.MIME_TYPE_DIR.equals(c.getString(1)),
                            c.getLong(2), c.getLong(3)));
                }
            } catch (RuntimeException e) {
                throw new IOException("לא ניתן לפתוח את התיקיה");
            }
            return out;
        }

        @Override
        InputStream open(File f) throws IOException {
            try {
                InputStream in = app.getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id(f)));
                if (in != null) return in;
            } catch (RuntimeException ignored) { }
            throw new IOException("לא ניתן לקרוא את " + f.getName());
        }
    }

    // ------------------------------------------------------------ blocked folders

    /** Android/data and Android/obb, closed to all apps since Android 11. */
    static boolean isPrivate(File f) {
        String p = f.getPath().toLowerCase(java.util.Locale.ROOT);
        return C.SDK >= 30 && (p.matches(".*/android/(data|obb)(/.*)?"));
    }

    /** Can the user open this folder through the system picker? The system refuses Android/data itself since Android 13. */
    static boolean canAsk(File f) {
        if (C.SDK < 21) return false;
        if (isPrivate(f)) return C.SDK <= 32;
        Storage.Vol v = Storage.of(app, f);
        return v != null && !v.primary;
    }

    private static final String[] TOP = {"apex", "bin", "cache", "config", "cust", "data", "dev", "etc", "mnt", "odm", "oem", "opt",
            "proc", "product", "sbin", "sdcard", "storage", "sys", "system", "system_ext", "vendor"};

    /** System folders that may be entered but not listed: show the sub-folders that are known to exist. */
    static ArrayList<FileItem> known(File dir) {
        String[] names;
        switch (dir.getPath()) {
            case "/": names = TOP; break;
            case "/storage": names = new String[]{"emulated", "self"}; break;
            case "/storage/emulated": names = new String[]{"0"}; break;
            case "/data": names = new String[]{"app", "data", "local", "media"}; break;
            case "/data/local": names = new String[]{"tmp"}; break;
            case "/mnt": names = new String[]{"sdcard", "media_rw", "vendor"}; break;
            default: names = new String[0];
        }
        ArrayList<FileItem> out = new ArrayList<>();
        for (String n : names) {
            File f = new File(dir, n);
            if (f.isDirectory()) out.add(new FileItem(f));
        }
        if (dir.getPath().equals("/storage"))
            for (Storage.Vol v : Storage.list(app, false)) if (dir.equals(v.root.getParentFile())) out.add(new FileItem(v.root));
        return out;
    }
}
