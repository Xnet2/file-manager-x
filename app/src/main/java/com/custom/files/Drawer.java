package com.custom.files;

import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

/** Side navigation panel (slides in from the right in RTL). */
final class Drawer extends FrameLayout {
    private final MainActivity a;
    private final View scrim;
    private final ScrollView panel;
    private final LinearLayout col;
    boolean open;

    Drawer(MainActivity a) {
        super(a);
        this.a = a;
        scrim = new View(a);
        scrim.setBackgroundColor(0x66000000);
        scrim.setOnClickListener(v -> close());
        addView(scrim, new LayoutParams(Ui.MATCH, Ui.MATCH));
        panel = new ScrollView(a);
        panel.setBackgroundColor(Ui.SURFACE);
        C.elev(panel, Ui.dp(16));
        panel.setVerticalScrollBarEnabled(false);
        col = Ui.vbox(a);
        Ui.pad(col, 0, 0, 0, 16);
        panel.addView(col);
        int w = Math.min(Ui.dp(310), (int) (a.getResources().getDisplayMetrics().widthPixels * 0.84f));
        addView(panel, new LayoutParams(w, Ui.MATCH, Gravity.START));
        setVisibility(GONE);
    }

    void show() {
        tab = TAB_STORAGE;
        build();
        panel.scrollTo(0, 0);
        open = true;
        setVisibility(VISIBLE);
        int w = panel.getLayoutParams().width;
        panel.setTranslationX(w); // RTL: hidden off the right edge
        scrim.setAlpha(0f);
        panel.animate().translationX(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        scrim.animate().alpha(1f).setDuration(220).start();
    }

    void close() {
        if (!open) return;
        open = false;
        panel.animate().translationX(panel.getWidth()).setDuration(180).start();
        scrim.animate().alpha(0f).setDuration(180).withEndAction(() -> setVisibility(GONE)).start();
    }

    // ------------------------------------------------------------ swipe (see DrawerHost)

    void dragStart() {
        panel.animate().cancel();
        scrim.animate().cancel();
        if (open) return;
        if (getVisibility() != VISIBLE) { // otherwise it was caught while closing: continue from there
            tab = TAB_STORAGE;
            build();
            panel.scrollTo(0, 0);
            panel.setTranslationX(panel.getLayoutParams().width);
            scrim.setAlpha(0f);
            setVisibility(VISIBLE);
        }
    }

    void dragBy(float dx) {
        int w = panel.getLayoutParams().width;
        float x = Math.max(0, Math.min(w, panel.getTranslationX() + dx));
        panel.setTranslationX(x);
        scrim.setAlpha(1f - x / w);
    }

    /** fling: 1 = flung open, -1 = flung closed, 0 = released slowly (the nearer side wins). */
    void dragEnd(int fling) {
        open = fling != 0 ? fling > 0 : panel.getTranslationX() < panel.getLayoutParams().width / 2f;
        if (open) {
            panel.animate().translationX(0).setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
            scrim.animate().alpha(1f).setDuration(160).start();
        } else {
            open = true;
            close();
        }
    }

    private void header(String s) {
        TextView t = Ui.text(a, s, 13, Ui.TEXT2, Ui.MEDIUM);
        Ui.pad(t, 22, 16, 22, 6);
        col.addView(t);
    }

    private void item(int icon, int color, String title, String sub, Runnable r) {
        LinearLayout row = Ui.hbox(a);
        Ui.pad(row, 22, 0, 16, 0);
        row.setBackground(Ui.rippleRect());
        row.addView(Ui.img(a, icon, color), Ui.lp(Ui.dp(22), Ui.dp(22)));
        LinearLayout t = Ui.vbox(a);
        t.setPaddingRelative(Ui.dp(20), 0, 0, 0);
        t.addView(Ui.line(a, title, 15, Ui.TEXT, Ui.REGULAR));
        if (sub != null) {
            TextView s = Ui.line(a, sub, 12, Ui.TEXT2, Ui.REGULAR);
            s.setTextDirection(View.TEXT_DIRECTION_RTL);
            t.addView(s);
        }
        row.addView(t, Ui.lp(0, Ui.WRAP, 1));
        row.setOnClickListener(v -> {
            close();
            a.goHome();
            r.run();
        });
        col.addView(row, Ui.lp(Ui.MATCH, Ui.dp(sub == null ? 50 : 58)));
    }

    private static final int TAB_STORAGE = 0, TAB_FAV = 1, TAB_HISTORY = 2;
    private static final String[] TAB_NAMES = {"אחסון", "מועדפים", "היסטוריה"};
    private static final int[] TAB_ICONS = {R.drawable.ic_phone, R.drawable.ic_star, R.drawable.ic_history};
    private int tab;

    private void tabs() {
        LinearLayout seg = Ui.hbox(a);
        seg.setBackground(Ui.round(Ui.BG, 16));
        Ui.pad(seg, 4, 4, 4, 4);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int k = i;
            boolean on = tab == i;
            LinearLayout b = Ui.vbox(a);
            b.setGravity(Gravity.CENTER);
            b.setBackground(on ? Ui.round(Ui.PRIMARY_SOFT, 13) : Ui.ripple(0x00FFFFFF, 13));
            b.addView(Ui.img(a, TAB_ICONS[i], on ? Ui.PRIMARY : Ui.TEXT2), Ui.lp(Ui.dp(22), Ui.dp(22)));
            TextView t = Ui.text(a, TAB_NAMES[i], 12.5f, on ? Ui.PRIMARY : Ui.TEXT2, Ui.MEDIUM);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            b.addView(t, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), 0, 3, 0, 0));
            b.setOnClickListener(v -> { if (tab != k) { tab = k; build(); panel.scrollTo(0, 0); } });
            seg.addView(b, Ui.lp(0, Ui.dp(56), 1));
        }
        col.addView(seg, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), 12, 12, 12, 4));
    }

    private static String nameOf(MainActivity a, File f) {
        Storage.Vol v = Storage.of(a, f);
        if (v != null && v.root.equals(f)) return v.label;
        return f.getName().isEmpty() ? f.getPath() : f.getName();
    }

    private void pin(String path, boolean on) {
        a.prefs.setBookmarked(path, on);
        if (a.top() instanceof HomeScreen) ((HomeScreen) a.top()).refreshFavs();
        build();
    }

    /** The folder that is open behind the menu, with a button to pin it. */
    private void currentFolder() {
        if (!(a.top() instanceof BrowserScreen)) return;
        File f = ((BrowserScreen) a.top()).currentDir();
        if (f == null) return;
        boolean on = a.prefs.isBookmarked(f.getPath());
        LinearLayout c = Ui.hbox(a);
        c.setBackground(Ui.stroke(Ui.SURFACE, Ui.DIVIDER, 16));
        Ui.pad(c, 12, 10, 8, 10);
        ImageView art = new ImageView(a);
        C.icon(art, R.drawable.ic_folder_big);
        c.addView(art, Ui.lp(Ui.dp(34), Ui.dp(34)));
        LinearLayout t = Ui.vbox(a);
        t.setPaddingRelative(Ui.dp(12), 0, Ui.dp(6), 0);
        t.addView(Ui.text(a, "התיקיה הנוכחית", 12, Ui.TEXT2));
        t.addView(Ui.line(a, nameOf(a, f), 15, Ui.TEXT, Ui.MEDIUM));
        c.addView(t, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout b = Ui.hbox(a);
        b.setBackground(on ? Ui.ripple(Ui.PRIMARY_SOFT, 18) : Ui.ripple(Ui.PRIMARY, 18));
        Ui.pad(b, 10, 0, 14, 0);
        int ink = on ? Ui.PRIMARY : 0xFFFFFFFF;
        b.addView(Ui.img(a, R.drawable.ic_pin, ink), Ui.lp(Ui.dp(18), Ui.dp(18)));
        TextView l = Ui.text(a, on ? "נעוץ" : "נעץ", 13.5f, ink, Ui.MEDIUM);
        l.setPaddingRelative(Ui.dp(5), 0, 0, 0);
        b.addView(l);
        b.setOnClickListener(v -> pin(f.getPath(), !on));
        c.addView(b, Ui.lp(Ui.WRAP, Ui.dp(36)));
        col.addView(c, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), 12, 8, 12, 4));
    }

    private void folder(String p, int icon, int color, boolean pinned) {
        File f = new File(p), parent = f.getParentFile();
        item(icon, color, nameOf(a, f), Storage.pretty(a, parent == null ? f : parent), () -> {
            if (f.isDirectory() || Src.of(f) != null) a.push(BrowserScreen.dir(a, f));
            else a.toast("התיקיה לא קיימת");
        });
        LinearLayout row = (LinearLayout) col.getChildAt(col.getChildCount() - 1);
        Ui.pad(row, 22, 0, 6, 0);
        row.addView(Ui.iconBtn(a, R.drawable.ic_pin, pinned ? Ui.PRIMARY : Ui.TEXT3, pinned ? "ביטול נעיצה" : "נעיצה במועדפים", v -> pin(p, !pinned)));
    }

    private void note(String s) {
        TextView t = Ui.text(a, s, 14, Ui.TEXT2);
        t.setLineSpacing(0, 1.2f);
        Ui.pad(t, 22, 20, 22, 12);
        col.addView(t);
    }

    private void build() {
        col.removeAllViews();
        LinearLayout head = Ui.hbox(a);
        Ui.pad(head, 22, 28, 22, 16);
        head.setBackgroundColor(Ui.PRIMARY_SOFT);
        FrameLayout tile = new FrameLayout(a);
        tile.setBackground(Ui.round(Ui.PRIMARY, 14));
        tile.addView(Ui.img(a, R.drawable.ic_folder, 0xFFFFFFFF), new LayoutParams(Ui.dp(26), Ui.dp(26), Gravity.CENTER));
        head.addView(tile, Ui.lp(Ui.dp(48), Ui.dp(48)));
        LinearLayout ht = Ui.vbox(a);
        ht.setPaddingRelative(Ui.dp(14), 0, 0, 0);
        ht.addView(Ui.text(a, Flavor.NAME, 19, Ui.TEXT, Ui.BOLD));
        ht.addView(Ui.text(a, "מהיר, נקי ובעברית", 12.5f, Ui.TEXT2));
        head.addView(ht);
        col.addView(head);
        tabs();
        currentFolder();

        if (tab == TAB_FAV) {
            ArrayList<String> bm = a.prefs.bookmarks();
            for (String p : bm) folder(p, R.drawable.ic_star, Ui.AMBER, true);
            if (bm.isEmpty()) note("עוד אין תיקיות נעוצות.\nכשנמצאים בתוך תיקיה, פותחים את התפריט הזה ולוחצים \"נעץ\".");
            return;
        }
        if (tab == TAB_HISTORY) {
            ArrayList<String> rec = a.prefs.history ? a.prefs.recent() : new ArrayList<>();
            for (String p : rec) folder(p, R.drawable.ic_history, Ui.TEXT2, a.prefs.isBookmarked(p));
            if (!a.prefs.history) note("ההיסטוריה כבויה. אפשר להפעיל אותה בהגדרות.");
            else if (rec.isEmpty()) note("כאן יופיעו התיקיות האחרונות שנפתחו.");
            else {
                TextView b = Ui.button(a, "ניקוי ההיסטוריה", false, v -> { a.prefs.clearRecent(); build(); });
                col.addView(b, Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), 10, 10, 10, 0));
            }
            return;
        }
        item(R.drawable.ic_home, Ui.TEXT2, "מסך הבית", null, () -> { });
        File here = a.top() instanceof BrowserScreen ? ((BrowserScreen) a.top()).currentDir() : null;
        for (Storage.Vol v : Storage.list(a, false)) {
            String sub = v.total > 0 ? Fx.size(v.free) + " פנויים מתוך " + Fx.size(v.total) : null;
            item(v.primary ? R.drawable.ic_phone : R.drawable.ic_sd, Ui.TEXT2, v.label, sub, () -> a.push(BrowserScreen.dir(a, v.root)));
            File last = BrowserScreen.LAST.get(v.root.getPath()); // where the user was on this drive
            if (last == null || last.equals(v.root) || last.equals(here)) continue;
            item(R.drawable.ic_history, Ui.PRIMARY, "חזרה אל " + last.getName(), Storage.pretty(a, last.getParentFile()), () -> {
                if (last.isDirectory() || Src.of(last) != null) a.push(BrowserScreen.dir(a, last));
                else a.toast("התיקיה לא קיימת");
            });
            Ui.pad(col.getChildAt(col.getChildCount() - 1), 46, 0, 16, 0);
        }
        if (a.prefs.systemStorage)
            item(R.drawable.ic_system, Ui.TEXT2, "אחסון מערכת", "/", () -> a.push(BrowserScreen.dir(a, new File("/"))));

        header("ספריות");
        int[] order = {Media.IMAGES, Media.AUDIO, Media.VIDEO, Media.DOCS, Media.APPS, Media.RECENT};
        for (int c : order) if (!(Flavor.NO_VIDEO && c == Media.VIDEO)) item(Media.ICON[c], Media.COLOR[c], Media.TITLES[c], null, () -> a.push(BrowserScreen.cat(a, c)));

        header("כלים");
        item(R.drawable.ic_delete, Ui.TEXT2, "סל מיחזור", null, () -> a.push(BrowserScreen.trash(a)));
        item(R.drawable.ic_pie, Ui.TEXT2, "ניתוח אחסון", null, () -> a.push(new AnalysisScreen(a, Storage.primaryRoot(a))));
        item(R.drawable.ic_settings, Ui.TEXT2, "הגדרות", null, () -> a.push(new SettingsScreen(a)));
    }
}
