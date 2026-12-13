package com.custom.files;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Contact files (vCard 2.1 / 3.0 / 4.0). Every line that was not edited is written back exactly as it
 * was read, so pictures, birthdays and anything else this app does not show are never lost.
 */
final class Vcf {
    static final class Prop {
        String raw;            // original text, may span several lines, without the last line break
        String name = "";      // upper case, without the group ("item1.TEL" → "TEL")
        String params = "";    // upper case, with a leading ';' when not empty
        String value = "";     // still encoded

        boolean qp() { return params.contains("QUOTED-PRINTABLE"); }
    }

    static final class Card {
        final ArrayList<Prop> props = new ArrayList<>();
        private String title, phone;

        Prop first(String name) {
            for (Prop p : props) if (p.name.equals(name)) return p;
            return null;
        }

        ArrayList<Prop> allOf(String name) {
            ArrayList<Prop> l = new ArrayList<>();
            for (Prop p : props) if (p.name.equals(name)) l.add(p);
            return l;
        }

        String version() {
            Prop v = first("VERSION");
            return v == null ? "3.0" : v.value.trim();
        }

        /** {first name, last name} */
        String[] names() {
            Prop n = first("N");
            if (n != null) {
                List<String> f = fields(n, version());
                String last = f.size() > 0 ? f.get(0).trim() : "", firstName = f.size() > 1 ? f.get(1).trim() : "";
                if (!last.isEmpty() || !firstName.isEmpty()) return new String[]{firstName, last};
            }
            Prop fn = first("FN");
            return new String[]{fn == null ? "" : text(fn, version()).trim(), ""};
        }

        String title() {
            if (title == null) {
                Prop fn = first("FN");
                title = fn == null ? "" : text(fn, version()).trim();
                if (title.isEmpty()) { String[] n = names(); title = (n[0] + " " + n[1]).trim(); }
                if (title.isEmpty() && first("ORG") != null) title = company();
                if (title.isEmpty()) title = phone();
                if (title.isEmpty()) title = "ללא שם";
            }
            return title;
        }

        String phone() {
            if (phone == null) {
                Prop t = first("TEL");
                phone = t == null ? "" : text(t, version()).trim();
                if (phone.startsWith("tel:")) phone = phone.substring(4);
            }
            return phone;
        }

        String company() {
            Prop o = first("ORG");
            if (o == null) return "";
            List<String> f = fields(o, version());
            return f.isEmpty() ? "" : f.get(0).trim();
        }

        void changed() { title = phone = null; }

        void setNames(String firstName, String last) {
            String[] old = names();
            if (old[0].equals(firstName) && old[1].equals(last)) return;
            List<String> f = first("N") == null ? new ArrayList<>() : fields(first("N"), version());
            while (f.size() < 5) f.add("");
            f.set(0, last);
            f.set(1, firstName);
            put("N", f);
            ArrayList<String> full = new ArrayList<>();
            for (int i : new int[]{3, 1, 2, 0, 4}) if (!f.get(i).trim().isEmpty()) full.add(f.get(i).trim()); // prefix first middle last suffix
            put("FN", one(String.join(" ", full)));
            changed();
        }

        void setCompany(String s) {
            if (company().equals(s)) return;
            List<String> f = first("ORG") == null ? new ArrayList<>() : fields(first("ORG"), version());
            if (f.isEmpty()) f.add("");
            f.set(0, s);
            put("ORG", f);
            changed();
        }

        void setNote(String s) {
            Prop n = first("NOTE");
            if ((n == null ? "" : text(n, version())).equals(s)) return;
            if (s.isEmpty()) props.remove(n);
            else put("NOTE", one(s));
        }

        private void put(String name, List<String> fields) {
            Prop p = first(name);
            boolean empty = String.join("", fields).trim().isEmpty();
            if (p == null) {
                if (empty) return;
                p = new Prop();
                p.name = name;
                addProp(p);
            } else if (empty && !name.equals("N") && !name.equals("FN")) { props.remove(p); return; }
            set(p, fields, version());
        }

        void addProp(Prop p) { props.add(p); }
    }

    final ArrayList<Card> cards = new ArrayList<>();

    static List<String> one(String s) {
        ArrayList<String> l = new ArrayList<>();
        l.add(s);
        return l;
    }

    // ------------------------------------------------------------ reading

    static Vcf parse(String s) {
        Vcf v = new Vcf();
        Card card = null;
        Prop last = null;
        StringBuilder raw = null;
        int pos = 0, n = s.length();
        while (pos < n) {
            int e = s.indexOf('\n', pos);
            if (e < 0) e = n;
            String line = s.substring(pos, e > pos && s.charAt(e - 1) == '\r' ? e - 1 : e);
            pos = e + 1;
            if (card == null) {
                if (line.trim().toUpperCase(Locale.ROOT).endsWith("BEGIN:VCARD")) { card = new Card(); last = null; }
                continue;
            }
            boolean soft = last != null && raw.length() > 0 && raw.charAt(raw.length() - 1) == '=' && last.qp();
            boolean cont = last != null && (soft || line.isEmpty() || line.charAt(0) == ' ' || line.charAt(0) == '\t' || line.indexOf(':') < 0);
            if (!cont) {
                if (last != null) finish(last, raw);
                last = null;
                if (line.trim().equalsIgnoreCase("END:VCARD")) { v.cards.add(card); card = null; continue; }
                int c = line.indexOf(':');
                if (c < 0) continue;
                last = new Prop();
                raw = new StringBuilder(line);
                String head = line.substring(0, colon(line, c));
                int semi = head.indexOf(';');
                String nm = semi < 0 ? head : head.substring(0, semi);
                last.name = nm.substring(nm.lastIndexOf('.') + 1).trim().toUpperCase(Locale.ROOT);
                last.params = semi < 0 ? "" : head.substring(semi).toUpperCase(Locale.ROOT);
                card.props.add(last);
            } else raw.append("\r\n").append(line);
        }
        if (card != null) { // file cut in the middle: keep what there is
            if (last != null) finish(last, raw);
            if (!card.props.isEmpty()) v.cards.add(card);
        }
        return v;
    }

    /** First ':' that is not inside a quoted parameter. */
    private static int colon(String line, int def) {
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') q = !q;
            else if (c == ':' && !q) return i;
        }
        return def;
    }

    private static void finish(Prop p, StringBuilder raw) {
        p.raw = raw.toString();
        int c = colon(p.raw, p.raw.indexOf(':'));
        String v = p.raw.substring(c + 1);
        if (p.name.equals("PHOTO") || p.name.equals("LOGO") || p.name.equals("SOUND") || p.name.equals("KEY")) return;
        if (p.qp()) v = v.replace("=\r\n", "").replace("\r\n", "");
        else v = v.replace("\r\n ", "").replace("\r\n\t", "").replace("\r\n", "");
        p.value = v;
    }

    private static Charset charset(String params) {
        int i = params.indexOf("CHARSET=");
        if (i >= 0) {
            String c = params.substring(i + 8);
            int e = c.indexOf(';');
            try { return Charset.forName((e < 0 ? c : c.substring(0, e)).replace("\"", "").trim()); } catch (Exception ignored) { }
        }
        return StandardCharsets.UTF_8;
    }

    private static String decoded(Prop p) {
        if (!p.qp()) return p.value;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        String s = p.value;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '=' && i + 2 < s.length() && hex(s.charAt(i + 1)) >= 0 && hex(s.charAt(i + 2)) >= 0) {
                b.write(hex(s.charAt(i + 1)) * 16 + hex(s.charAt(i + 2)));
                i += 2;
            } else if (c < 128) b.write(c);
            else { byte[] x = String.valueOf(c).getBytes(charset(p.params)); b.write(x, 0, x.length); }
        }
        return new String(b.toByteArray(), charset(p.params));
    }

    private static int hex(char c) { return Character.digit(c, 16); }

    private static String unescape(String s, String version) {
        if (s.indexOf('\\') < 0) return s;
        boolean old = version.startsWith("2");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char d = s.charAt(i + 1);
                if (d == ';' || d == ',' || d == '\\' || d == ':') { sb.append(d); i++; continue; }
                if ((d == 'n' || d == 'N') && !old) { sb.append('\n'); i++; continue; }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    static String text(Prop p, String version) {
        return unescape(decoded(p), version).replace("\r\n", "\n");
    }

    /** Structured value split on ';' that is not escaped. */
    static List<String> fields(Prop p, String version) {
        ArrayList<String> out = new ArrayList<>();
        String s = decoded(p);
        int from = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') i++;
            else if (c == ';') { out.add(unescape(s.substring(from, i), version)); from = i + 1; }
        }
        out.add(unescape(s.substring(Math.min(from, s.length())), version));
        return out;
    }

    // ------------------------------------------------------------ editing

    /** Replace a value; the property keeps its group and type (mobile, home …). */
    static void set(Prop p, List<String> fields, String version) {
        boolean old = version.startsWith("2");
        StringBuilder v = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) v.append(';');
            String f = fields.get(i).replace("\r\n", "\n").replace("\\", "\\\\").replace(";", "\\;");
            if (!old) f = f.replace(",", "\\,").replace("\n", "\\n");
            v.append(f);
        }
        String head = p.raw == null ? p.name : p.raw.substring(0, colon(p.raw, p.raw.indexOf(':')));
        StringBuilder h = new StringBuilder();
        for (String part : head.split(";")) { // encoding and charset are decided again below
            String u = part.toUpperCase(Locale.ROOT);
            if (h.length() > 0 && (u.startsWith("ENCODING=") || u.startsWith("CHARSET=") || u.equals("QUOTED-PRINTABLE"))) continue;
            if (h.length() > 0) h.append(';');
            h.append(part);
        }
        String value = v.toString();
        boolean plain = true;
        for (int i = 0; i < value.length(); i++) if (value.charAt(i) > 126 || value.charAt(i) < 32) { plain = false; break; }
        if (old && !plain) {
            h.append(";CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE");
            value = quote(value);
        }
        p.raw = h + ":" + value;
        int semi = h.indexOf(";");
        p.params = semi < 0 ? "" : h.substring(semi).toUpperCase(Locale.ROOT);
        p.value = value.replace("=\r\n", "");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder();
        int line = 0;
        for (byte b : s.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8)) {
            int c = b & 255;
            String t = c > 32 && c < 127 && c != '=' ? String.valueOf((char) c) : String.format(Locale.US, "=%02X", c);
            if (line + t.length() > 72) { sb.append("=\r\n"); line = 0; }
            sb.append(t);
            line += t.length();
        }
        return sb.toString();
    }

    Card newCard() {
        Card c = new Card();
        Prop v = new Prop();
        v.name = "VERSION";
        v.value = cards.isEmpty() ? "3.0" : cards.get(0).version();
        v.raw = "VERSION:" + v.value;
        c.props.add(v);
        return c;
    }

    static Prop newProp(String name, String version) {
        Prop p = new Prop();
        p.name = name;
        if (name.equals("TEL")) p.raw = version.startsWith("2") ? "TEL;CELL:" : "TEL;TYPE=CELL:";
        else p.raw = name + ":";
        return p;
    }

    String write() {
        StringBuilder sb = new StringBuilder();
        for (Card c : cards) {
            sb.append("BEGIN:VCARD\r\n");
            for (Prop p : c.props) sb.append(p.raw).append("\r\n");
            sb.append("END:VCARD\r\n");
        }
        return sb.toString();
    }

    /** "נייד", "בית" … from the TYPE parameters. */
    static String label(Prop p) {
        String t = p.params;
        if (t.contains("FAX")) return "פקס";
        if (t.contains("CELL")) return "נייד";
        if (t.contains("HOME")) return "בית";
        if (t.contains("WORK")) return "עבודה";
        return p.name.equals("EMAIL") ? "דואר אלקטרוני" : "טלפון";
    }
}
