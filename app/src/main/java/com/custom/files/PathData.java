package com.custom.files;

/** Parser for the path format of vector icons (SVG "d"). Plain Java, so it can be tested on a computer. */
final class PathData {
    interface Sink {
        void move(float x, float y);
        void line(float x, float y);
        void cubic(float x1, float y1, float x2, float y2, float x, float y);
        void close();
    }

    private final String s;
    private int i;

    private PathData(String s) { this.s = s; }

    private void skip() {
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',' || s.charAt(i) == '\n' || s.charAt(i) == '\r' || s.charAt(i) == '\t')) i++;
    }

    private boolean more() {
        skip();
        if (i >= s.length()) return false;
        char c = s.charAt(i);
        return c == '-' || c == '+' || c == '.' || c >= '0' && c <= '9';
    }

    private float num() {
        skip();
        int from = i;
        boolean dot = false, exp = false;
        for (; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-' || c == '+') { if (i > from && Character.toLowerCase(s.charAt(i - 1)) != 'e') break; }
            else if (c == '.') { if (dot) break; dot = true; }
            else if (c == 'e' || c == 'E') { if (exp) break; exp = true; dot = true; }
            else if (c < '0' || c > '9') break;
        }
        return Float.parseFloat(s.substring(from, i));
    }

    /** Arc flags may be glued together ("11" = two flags). */
    private boolean flag() {
        skip();
        return s.charAt(i++) == '1';
    }

    static void parse(String data, Sink out) { new PathData(data).run(out); }

    private void run(Sink out) {
        float x = 0, y = 0, sx = 0, sy = 0, cx = 0, cy = 0; // current point, start of the shape, last control point
        char cmd = 0, prev = 0;
        while (true) {
            skip();
            if (i >= s.length()) return;
            if (!more()) cmd = s.charAt(i++);
            else if (cmd == 'M') cmd = 'L';
            else if (cmd == 'm') cmd = 'l';
            boolean rel = Character.isLowerCase(cmd);
            float ox = rel ? x : 0, oy = rel ? y : 0;
            char u = Character.toUpperCase(cmd);
            switch (u) {
                case 'M': x = ox + num(); y = oy + num(); sx = x; sy = y; out.move(x, y); break;
                case 'L': x = ox + num(); y = oy + num(); out.line(x, y); break;
                case 'H': x = ox + num(); out.line(x, y); break;
                case 'V': y = oy + num(); out.line(x, y); break;
                case 'C':
                case 'S': {
                    float x1, y1;
                    if (u == 'C') { x1 = ox + num(); y1 = oy + num(); }
                    else if (prev == 'C' || prev == 'S') { x1 = 2 * x - cx; y1 = 2 * y - cy; }
                    else { x1 = x; y1 = y; }
                    cx = ox + num(); cy = oy + num();
                    x = ox + num(); y = oy + num();
                    out.cubic(x1, y1, cx, cy, x, y);
                    break;
                }
                case 'A': {
                    float rx = num(), ry = num(), rot = num();
                    boolean large = flag(), sweep = flag();
                    float ex = ox + num(), ey = oy + num();
                    arc(out, x, y, ex, ey, rx, ry, rot, large, sweep);
                    x = ex; y = ey;
                    break;
                }
                case 'Z': out.close(); x = sx; y = sy; cmd = 0; break;
                default: return; // not used by this app's icons
            }
            prev = u;
        }
    }

    /** Elliptic arc → cubic curves (the standard SVG conversion). */
    private static void arc(Sink out, double x0, double y0, double x1, double y1, double rx, double ry, double rot, boolean large, boolean sweep) {
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (rx == 0 || ry == 0) { out.line((float) x1, (float) y1); return; }
        if (x0 == x1 && y0 == y1) return;
        double f = Math.toRadians(rot), cos = Math.cos(f), sin = Math.sin(f);
        double dx = (x0 - x1) / 2, dy = (y0 - y1) / 2, px = cos * dx + sin * dy, py = -sin * dx + cos * dy;
        double l = px * px / (rx * rx) + py * py / (ry * ry);
        if (l > 1) { rx *= Math.sqrt(l); ry *= Math.sqrt(l); }
        double n = rx * rx * ry * ry - rx * rx * py * py - ry * ry * px * px, d = rx * rx * py * py + ry * ry * px * px;
        double k = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, n / d));
        double qx = k * rx * py / ry, qy = -k * ry * px / rx;
        double mx = cos * qx - sin * qy + (x0 + x1) / 2, my = sin * qx + cos * qy + (y0 + y1) / 2;
        double a0 = Math.atan2((py - qy) / ry, (px - qx) / rx), a1 = Math.atan2((-py - qy) / ry, (-px - qx) / rx), da = a1 - a0;
        if (sweep && da < 0) da += 2 * Math.PI;
        if (!sweep && da > 0) da -= 2 * Math.PI;
        int steps = (int) Math.ceil(Math.abs(da) / (Math.PI / 2) - 1e-6);
        double st = da / steps, t = 4.0 / 3 * Math.tan(st / 4);
        for (int i = 0; i < steps; i++) {
            double a = a0 + i * st, b = a + st;
            double c1x = rx * (Math.cos(a) - t * Math.sin(a)), c1y = ry * (Math.sin(a) + t * Math.cos(a));
            double c2x = rx * (Math.cos(b) + t * Math.sin(b)), c2y = ry * (Math.sin(b) - t * Math.cos(b));
            double ex = rx * Math.cos(b), ey = ry * Math.sin(b);
            out.cubic((float) (cos * c1x - sin * c1y + mx), (float) (sin * c1x + cos * c1y + my),
                    (float) (cos * c2x - sin * c2y + mx), (float) (sin * c2x + cos * c2y + my),
                    (float) (cos * ex - sin * ey + mx), (float) (sin * ex + cos * ey + my));
        }
    }
}
