package com.custom.files;

import java.io.File;

/** One row in a listing. Attributes are read with a single stat() call. */
final class FileItem {
    final File file;
    String name;
    final boolean dir;
    final long size, modified;
    final int kind;
    volatile int count = -1;      // folder child count, filled in the background
    boolean selected;
    boolean showParent;           // search / category results show where the file lives
    String origPath;              // recycle bin: original location
    long trashTime;

    FileItem(File f) {
        file = f;
        name = f.getName();
        long[] st = C.stat(f);
        dir = st[0] == 1;
        size = dir ? 0 : st[1];
        modified = st[2];
        kind = dir ? Fx.K_DIR : Fx.kind(name);
    }

    File cover;                   // media folder groups: first file, used as thumbnail
    int coverKind;

    /** A folder group in a media category ("Music (14)"). */
    FileItem(File dir, int count, long size, long modified, File cover, int coverKind) {
        file = dir;
        name = dir.getName();
        this.dir = true;
        this.size = size;
        this.modified = modified;
        this.count = count;
        this.cover = cover;
        this.coverKind = coverKind;
        kind = Fx.K_DIR;
    }

    Src src;                      // reached through root or a system permission, not as a normal file

    FileItem(Src src, File f, boolean dir, long size, long modified) {
        this.src = src;
        file = f;
        name = f.getName();
        this.dir = dir;
        this.size = dir ? 0 : size;
        this.modified = modified;
        kind = dir ? Fx.K_DIR : Fx.kind(name);
    }

    String zipPath;               // a row inside an archive: its path there (`file` is then not a real file)

    FileItem(File zip, String path, boolean dir, long size, long modified) {
        file = new File(zip, path);
        name = file.getName();
        zipPath = path;
        this.dir = dir;
        this.size = size;
        this.modified = modified;
        kind = dir ? Fx.K_DIR : Fx.kind(name);
    }

    /** From a MediaStore row: no disk access needed. */
    FileItem(File f, long size, long modified) {
        file = f;
        name = f.getName();
        dir = false;
        this.size = size;
        this.modified = modified;
        kind = Fx.kind(name);
    }
}
