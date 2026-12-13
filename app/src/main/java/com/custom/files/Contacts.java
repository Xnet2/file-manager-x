package com.custom.files;

import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Contact backup files (VCF): a searchable list, and a simple form to edit one contact. */
final class Contacts extends LinearLayout implements MainActivity.Screen {
    private final MainActivity a;
    private final File f;
    private final boolean editable;
    private final TextView subtitle, empty;
    private final EditText search;
    private final ProgressBar progress;
    private final ImageView add;
    private final ArrayList<Vcf.Card> sorted = new ArrayList<>(), shown = new ArrayList<>();
    private Vcf vcf;
    private Charset cs = StandardCharsets.UTF_8;

    private final BaseAdapter ad = new BaseAdapter() {
        @Override public int getCount() { return shown.size(); }

        @Override public Object getItem(int p) { return shown.get(p); }

        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int p, View cv, ViewGroup parent) {
            LinearLayout r = (LinearLayout) cv;
            if (r == null) {
                r = Ui.hbox(a);
                Ui.pad(r, 16, 0, 16, 0);
                r.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, Ui.dp(68)));
                r.setBackground(Ui.rippleRect());
                TextView c = Ui.text(a, "", 18, Ui.PRIMARY, Ui.MEDIUM);
                c.setGravity(Gravity.CENTER);
                c.setTextAlignment(TEXT_ALIGNMENT_CENTER);
                c.setBackground(Ui.oval(Ui.PRIMARY_SOFT));
                r.addView(c, Ui.lp(Ui.dp(44), Ui.dp(44)));
                LinearLayout t = Ui.vbox(a);
                t.setPaddingRelative(Ui.dp(14), 0, 0, 0);
                t.addView(Ui.line(a, "", 16, Ui.TEXT, Ui.REGULAR));
                t.addView(Ui.line(a, "", 13, Ui.TEXT2, Ui.REGULAR));
                r.addView(t, Ui.lp(0, Ui.WRAP, 1));
            }
            Vcf.Card c = shown.get(p);
            String n = c.title();
            ((TextView) r.getChildAt(0)).setText(n.substring(0, n.offsetByCodePoints(0, 1)));
            LinearLayout t = (LinearLayout) r.getChildAt(1);
            ((TextView) t.getChildAt(0)).setText(n);
            TextView s = (TextView) t.getChildAt(1);
            s.setTextDirection(TEXT_DIRECTION_LTR);
            s.setText(c.phone());
            s.setVisibility(c.phone().isEmpty() ? GONE : VISIBLE);
            return r;
        }
    };

    Contacts(MainActivity a, File f) {
        super(a);
        this.a = a;
        this.f = f;
        editable = f.canWrite() && !Zip.isTemp(a, f);
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.SURFACE);
        LinearLayout bar = Ui.appBar(a);
        bar.addView(Ui.iconBtn(a, R.drawable.ic_back, Ui.TEXT, "חזרה", v -> a.onBackPressed()));
        LinearLayout tv = Ui.vbox(a);
        Ui.pad(tv, 6, 0, 4, 0);
        tv.addView(Ui.line(a, f.getName(), 18, Ui.TEXT, Ui.MEDIUM));
        subtitle = Ui.line(a, "טוען…", 12.5f, Ui.TEXT2, Ui.REGULAR);
        subtitle.setTextDirection(TEXT_DIRECTION_RTL);
        tv.addView(subtitle);
        bar.addView(tv, Ui.lp(0, Ui.WRAP, 1));
        add = Ui.iconBtn(a, R.drawable.ic_add, Ui.TEXT, "איש קשר חדש", v -> a.push(new Edit(null)));
        add.setVisibility(GONE);
        bar.addView(add);
        bar.addView(Ui.iconBtn(a, R.drawable.ic_more, Ui.TEXT, "אפשרויות", v -> menu()));
        addView(bar, Ui.lp(Ui.MATCH, Ui.dp(60)));

        LinearLayout field = Ui.hbox(a);
        field.setBackground(Ui.round(Ui.BG, 24));
        Ui.pad(field, 14, 0, 14, 0);
        field.addView(Ui.img(a, R.drawable.ic_search, Ui.TEXT3), Ui.lp(Ui.dp(20), Ui.dp(20)));
        search = new EditText(a);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setTextSize(15.5f);
        search.setTextColor(Ui.TEXT);
        search.setHintTextColor(Ui.TEXT3);
        search.setHint("חיפוש לפי שם או מספר");
        search.setPaddingRelative(Ui.dp(10), 0, 0, 0);
        search.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        field.addView(search, Ui.lp(0, Ui.WRAP, 1));
        addView(field, Ui.margins(Ui.lp(Ui.MATCH, Ui.dp(46)), 14, 8, 14, 8));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }

            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override public void afterTextChanged(Editable s) { filter(); }
        });

        FrameLayout content = new FrameLayout(a);
        ListView lv = new ListView(a);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        lv.setFastScrollEnabled(true);
        lv.setAdapter(ad);
        lv.setOnItemClickListener((parent, v, p, id) -> a.push(new Edit(shown.get(p))));
        content.addView(lv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        empty = Ui.text(a, "", 15, Ui.TEXT2);
        empty.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        empty.setVisibility(GONE);
        content.addView(empty, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        progress = new ProgressBar(a);
        progress.setIndeterminateTintList(Ui.csl(Ui.PRIMARY));
        content.addView(progress, new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(40), Gravity.CENTER));
        addView(content, Ui.lp(Ui.MATCH, 0, 1));

        MainActivity.BG.execute(() -> {
            Vcf v = null;
            Charset[] used = {StandardCharsets.UTF_8};
            try { v = Vcf.parse(decode(Files.readAllBytes(f.toPath()), used)); } catch (Throwable ignored) { } // also out of memory
            if (v != null) for (Vcf.Card c : v.cards) c.title();
            final Vcf fv = v;
            MainActivity.H.post(() -> {
                progress.setVisibility(GONE);
                if (fv == null) {
                    subtitle.setText("");
                    empty.setText("לא ניתן לקרוא את הקובץ");
                    empty.setVisibility(VISIBLE);
                    return;
                }
                vcf = fv;
                cs = used[0];
                add.setVisibility(editable ? VISIBLE : GONE);
                refresh();
            });
        });
    }

    /** UTF-8 first; old Hebrew files fall back to windows-1255. */
    private static String decode(byte[] data, Charset[] used) {
        int off = data.length > 2 && data[0] == (byte) 0xEF && data[1] == (byte) 0xBB && data[2] == (byte) 0xBF ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data, off, data.length - off)).toString();
        } catch (Exception e) {
            try { used[0] = Charset.forName("windows-1255"); } catch (Exception x) { used[0] = StandardCharsets.ISO_8859_1; }
            return new String(data, used[0]);
        }
    }

    private void refresh() {
        sorted.clear();
        sorted.addAll(vcf.cards);
        Collections.sort(sorted, (x, y) -> Fx.natural(x.title(), y.title()));
        filter();
    }

    private static String digits(String s) { return s.replaceAll("[^0-9]", ""); }

    private void filter() {
        if (vcf == null) return;
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT), qd = digits(q);
        boolean number = !qd.isEmpty() && q.matches("[0-9+*#() -]+");
        shown.clear();
        for (Vcf.Card c : sorted) {
            boolean hit = q.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(q);
            if (!hit && number) for (Vcf.Prop t : c.allOf("TEL")) if (digits(Vcf.text(t, c.version())).contains(qd)) { hit = true; break; }
            if (hit) shown.add(c);
        }
        ad.notifyDataSetChanged();
        int n = sorted.size();
        subtitle.setText((n == 1 ? "איש קשר אחד" : Fx.num(n) + " אנשי קשר") + (editable ? "" : " · לקריאה בלבד"));
        empty.setText(q.isEmpty() ? "אין אנשי קשר בקובץ" : "לא נמצאו תוצאות");
        empty.setVisibility(shown.isEmpty() ? VISIBLE : GONE);
    }

    private void menu() {
        ArrayList<Dialogs.Item> m = new ArrayList<>();
        m.add(new Dialogs.Item(R.drawable.ic_contact, "ייבוא לאנשי הקשר בטלפון", () -> Fx.open(a, f, true)));
        m.add(new Dialogs.Item(R.drawable.ic_share, "שיתוף", () -> Fx.share(a, Collections.singletonList(f))));
        if (a.prefs.viewText) m.add(new Dialogs.Item(R.drawable.ic_text, "פתיחה כטקסט", () -> {
            a.onBackPressed(); // one editor at a time, so they cannot overwrite each other
            a.push(new Viewers.Text(a, f));
        }));
        m.add(new Dialogs.Item(R.drawable.ic_info, "פרטים", () -> Dialogs.details(a, Collections.singletonList(f))));
        Dialogs.sheet(a, f.getName(), null, m);
    }

    /** Write to a side file first, so a failure in the middle never damages the backup. */
    private void save(String done) {
        refresh();
        final String text = vcf.write();
        final Charset c = cs;
        Ops.run(a, "שומר…", op -> {
            File tmp = new File(f.getParentFile(), "." + f.getName() + ".tmp");
            try {
                try (FileOutputStream o = new FileOutputStream(tmp)) {
                    o.write(text.getBytes(c));
                    o.getFD().sync();
                }
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                tmp.delete();
            }
            op.scan(f);
        }, (op, err) -> a.toast(err != null ? "השמירה נכשלה, הקובץ לא השתנה" : done));
    }

    @Override public boolean onBack() { return false; }

    @Override public void onShow() { a.setBars(Ui.SURFACE, true); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); onShow(); }

    // ================================================================= one contact

    final class Edit extends LinearLayout implements MainActivity.Screen {
        private final Vcf.Card card; // null = new contact
        private final EditText first, last, company, note;
        private final ArrayList<EditText> fields = new ArrayList<>();
        private final ArrayList<Vcf.Prop> props = new ArrayList<>(); // matches `fields`; null = new line
        private final ArrayList<String> kinds = new ArrayList<>(), before = new ArrayList<>();
        private final LinearLayout phones, mails;
        private final String start;
        private boolean leaving;

        Edit(Vcf.Card c) {
            super(Contacts.this.a);
            card = c;
            setOrientation(VERTICAL);
            setBackgroundColor(Ui.BG);
            setClickable(true);
            LinearLayout bar = Ui.appBar(a);
            bar.addView(Ui.iconBtn(a, R.drawable.ic_back, Ui.TEXT, "חזרה", v -> a.onBackPressed()));
            TextView t = Ui.line(a, c == null ? "איש קשר חדש" : editable ? "עריכת איש קשר" : "איש קשר", 19, Ui.TEXT, Ui.MEDIUM);
            t.setPaddingRelative(Ui.dp(6), 0, 0, 0);
            bar.addView(t, Ui.lp(0, Ui.WRAP, 1));
            if (c != null && editable) bar.addView(Ui.iconBtn(a, R.drawable.ic_delete, Ui.DANGER, "מחיקה", v -> delete()));
            if (editable) bar.addView(Ui.button(a, "שמור", true, v -> store()), Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), 4, 0, 10, 0));
            addView(bar, Ui.lp(Ui.MATCH, Ui.dp(60)));
            ScrollView sv = new ScrollView(a);
            LinearLayout col = Ui.vbox(a);
            Ui.pad(col, 16, 8, 16, 16);
            sv.addView(col);
            addView(sv, Ui.lp(Ui.MATCH, 0, 1));

            String[] n = c == null ? new String[]{"", ""} : c.names();
            first = input(col, "שם פרטי", n[0], InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
            last = input(col, "שם משפחה", n[1], InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
            phones = Ui.vbox(a);
            col.addView(phones);
            if (c != null) for (Vcf.Prop p : c.allOf("TEL")) line(phones, "TEL", p);
            if (phones.getChildCount() == 0 && editable) line(phones, "TEL", null);
            if (editable) col.addView(more("הוספת מספר", phones, "TEL"));
            mails = Ui.vbox(a);
            col.addView(mails);
            if (c != null) for (Vcf.Prop p : c.allOf("EMAIL")) line(mails, "EMAIL", p);
            if (editable) col.addView(more("הוספת דואר אלקטרוני", mails, "EMAIL"));
            company = input(col, "חברה", c == null ? "" : c.company(), 0);
            Vcf.Prop nt = c == null ? null : c.first("NOTE");
            note = input(col, "הערה", nt == null ? "" : Vcf.text(nt, c.version()), InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            start = state();
        }

        private TextView more(String s, LinearLayout box, String kind) {
            TextView b = Ui.button(a, "+ " + s, false, v -> line(box, kind, null).requestFocus());
            b.setLayoutParams(Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), 0, 4, 0, 0));
            return b;
        }

        private EditText input(LinearLayout box, String label, String value, int type) {
            TextView l = Ui.text(a, label, 13, Ui.TEXT2, Ui.MEDIUM);
            box.addView(l, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), 4, 14, 4, 5));
            EditText e = new EditText(a);
            e.setInputType(InputType.TYPE_CLASS_TEXT | type);
            style(e, value);
            box.addView(e, Ui.lp(Ui.MATCH, Ui.WRAP));
            return e;
        }

        private void style(EditText e, String value) {
            e.setText(value);
            e.setTextSize(16);
            e.setTextColor(Ui.TEXT);
            e.setBackground(Ui.stroke(Ui.SURFACE, Ui.FIELD_LINE, 12));
            Ui.pad(e, 14, 12, 14, 12);
            e.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
            e.setEnabled(editable);
        }

        /** A phone number or an e-mail address. */
        private EditText line(LinearLayout box, String kind, Vcf.Prop p) {
            LinearLayout wrap = Ui.vbox(a);
            String label = p == null ? (kind.equals("TEL") ? "נייד" : "דואר אלקטרוני") : Vcf.label(p);
            wrap.addView(Ui.text(a, label, 13, Ui.TEXT2, Ui.MEDIUM), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), 4, 14, 4, 5));
            LinearLayout r = Ui.hbox(a);
            EditText e = new EditText(a);
            e.setInputType(kind.equals("TEL") ? InputType.TYPE_CLASS_PHONE : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            String value = p == null ? "" : Vcf.text(p, card.version());
            style(e, value);
            e.setTextDirection(TEXT_DIRECTION_LTR); // "+972…" reads correctly
            r.addView(e, Ui.lp(0, Ui.WRAP, 1));
            if (p != null && kind.equals("TEL")) r.addView(Ui.iconBtn(a, R.drawable.ic_call, Ui.PRIMARY, "חיוג", v -> {
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", e.getText().toString().replace("tel:", ""), null))); }
                catch (Exception x) { a.toast("לא ניתן לחייג במכשיר זה"); }
            }));
            if (editable) r.addView(Ui.iconBtn(a, R.drawable.ic_close, Ui.TEXT3, "הסרה", v -> {
                e.setText("");
                wrap.setVisibility(GONE);
            }));
            wrap.addView(r);
            box.addView(wrap);
            fields.add(e);
            props.add(p);
            kinds.add(kind);
            before.add(value);
            return e;
        }

        private static final String SEP = "\u0001";

        private String state() {
            StringBuilder sb = new StringBuilder();
            for (EditText e : new EditText[]{first, last, company, note}) sb.append(e.getText()).append(SEP);
            for (int i = 0; i < fields.size(); i++) {
                String s = fields.get(i).getText().toString().trim();
                if (props.get(i) != null || !s.isEmpty()) sb.append(s).append(SEP);
            }
            return sb.toString();
        }

        private void store() {
            if (state().equals(start)) { leave(); return; }
            String f1 = first.getText().toString().trim(), l1 = last.getText().toString().trim();
            boolean any = !f1.isEmpty() || !l1.isEmpty() || !company.getText().toString().trim().isEmpty();
            for (EditText e : fields) if (!e.getText().toString().trim().isEmpty()) any = true;
            if (!any) { a.toast("יש למלא שם או מספר"); return; }
            Vcf.Card c = card != null ? card : vcf.newCard();
            c.setNames(f1, l1);
            for (int i = 0; i < fields.size(); i++) {
                String s = fields.get(i).getText().toString().trim();
                Vcf.Prop p = props.get(i);
                if (s.equals(before.get(i).trim())) continue;
                if (s.isEmpty()) { c.props.remove(p); continue; }
                if (p == null) {
                    p = Vcf.newProp(kinds.get(i), c.version());
                    c.addProp(p);
                }
                Vcf.set(p, Vcf.one(s), c.version());
            }
            c.setCompany(company.getText().toString().trim());
            c.setNote(note.getText().toString().trim());
            if (c.first("FN") == null) { // required by the format
                c.changed();
                Vcf.Prop fn = new Vcf.Prop();
                fn.name = "FN";
                Vcf.set(fn, Vcf.one(c.title()), c.version());
                c.addProp(fn);
            }
            c.changed();
            if (card == null) vcf.cards.add(c);
            leave();
            save("נשמר");
        }

        private void delete() {
            Dialogs.confirm(a, "למחוק את " + card.title() + "?", "איש הקשר יימחק מהקובץ הזה בלבד, ולא מהטלפון.", "מחק", true, null, x -> {
                vcf.cards.remove(card);
                leave();
                save("נמחק");
            });
        }

        private void leave() {
            leaving = true;
            a.onBackPressed();
        }

        @Override
        public boolean onBack() {
            if (leaving || !editable || state().equals(start)) return false;
            ArrayList<Dialogs.Item> m = new ArrayList<>();
            m.add(new Dialogs.Item(R.drawable.ic_save, "שמור וצא", this::store));
            m.add(new Dialogs.Item(R.drawable.ic_close, "צא בלי לשמור", this::leave).danger());
            Dialogs.sheet(a, "יש שינויים שלא נשמרו", null, m);
            return true;
        }

        @Override public void onShow() { a.setBars(Ui.SURFACE, true); }
    }
}
