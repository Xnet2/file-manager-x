package com.custom.files;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Finding mounted drives in the system's mount table. Plain Java, so it can be tested on a computer. */
final class Volumes {
    /** Folders under /storage and /mnt that are the phone's own storage seen from another side, or not storage at all. */
    private static final HashSet<String> SKIP = new HashSet<>(Arrays.asList("self", "runtime", "secure", "asec", "obb", "user",
            "pass_through", "androidwritable", "installer", "expand", "appfuse", "container", "vendor", "product", "scratch",
            "shell", "private", "enc_media", "pre_reboot_dexopt", "windows", "shared", "sys", "persist"));
    private static final HashSet<String> DISK = new HashSet<>(Arrays.asList("vfat", "exfat", "texfat", "sdfat", "ntfs", "ntfs3",
            "ufsd", "tntfs", "fuseblk", "fuse", "sdcardfs", "esdfs", "hfsplus", "ext4", "ext3", "f2fs", "iso9660", "udf"));

    static boolean candidate(String path) {
        if (!path.startsWith("/storage/") && !path.startsWith("/mnt/")) return false;
        for (String s : path.substring(1).split("/")) {
            String l = s.toLowerCase(Locale.ROOT);
            if (SKIP.contains(l) || l.contains("emulated") || l.contains("knox")) return false;
        }
        return true;
    }

    /** Paths of external drives, from the text of /proc/mounts. */
    static List<String> fromMounts(String text) {
        ArrayList<String> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String[] f = line.trim().split("\\s+");
            if (f.length < 3 || !f[1].startsWith("/")) continue;
            String p = f[1].replace("\\040", " ");
            if (DISK.contains(f[2]) && candidate(p) && !out.contains(p)) out.add(p);
        }
        return out;
    }

    static String name(String path) { return path.substring(path.lastIndexOf('/') + 1); }

    /** The same drive again: same path, a folder inside it (or around it), or the raw copy under /mnt/media_rw. */
    static boolean same(String a, String b) {
        return a.equals(b) || a.startsWith(b + "/") || b.startsWith(a + "/") || name(a).equalsIgnoreCase(name(b));
    }

    /** Root of the drive that holds a file which is not on the internal storage, or null. */
    static String rootOf(String file) {
        String[] s = file.split("/");
        if (s.length < 4) return null;
        String r = "/" + s[1] + "/" + s[2];
        if (r.equals("/mnt/media_rw")) r += "/" + s[3];
        return candidate(r) ? r : null;
    }

    /** "extSdCard", "sdcard1", "external_sd" — but not "sda1", which is a USB disk. */
    static boolean cardName(String path) { return name(path).toLowerCase(Locale.ROOT).matches(".*(sdcard|_sd|extsd|tfcard|^sd\\d?$).*"); }

    static boolean usb(String s) {
        String l = s == null ? "" : s.toLowerCase(Locale.ROOT);
        return l.contains("usb") || l.contains("udisk") || l.contains("otg");
    }
}
