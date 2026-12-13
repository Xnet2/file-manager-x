package com.custom.files;

import android.content.Context;
import android.content.res.XmlResourceParser;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;

import org.xmlpull.v1.XmlPullParser;

import java.util.ArrayList;

/** Drawables for Android 4.4, which has no vector icons, ripples or tinted widgets. */
final class OldUi {
    private static final String NS = "http://schemas.android.com/apk/res/android";

    abstract static class Base extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override public void setAlpha(int a) { p.setAlpha(a); }

        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); invalidateSelf(); }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------ vector icons

    private static final class Shape {
        final ArrayList<Path> paths = new ArrayList<>();
        final ArrayList<Integer> colors = new ArrayList<>();
        float w = 24, h = 24;
        boolean mirror;
    }

    private static final SparseArray<Shape> SHAPES = new SparseArray<>();

    /** Draws res/drawable/ic_*.xml by reading the XML itself. */
    static final class Icon extends Base {
        private final Shape s;

        Icon(Context c, int res) {
            Shape x = SHAPES.get(res);
            if (x == null) SHAPES.put(res, x = read(c, res));
            s = x;
        }

        private static Shape read(Context c, int res) {
            Shape s = new Shape();
            XmlResourceParser x = c.getResources().getXml(res);
            try {
                for (int e = x.next(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
                    if (e != XmlPullParser.START_TAG) continue;
                    if ("vector".equals(x.getName())) {
                        s.w = x.getAttributeFloatValue(NS, "viewportWidth", 24);
                        s.h = x.getAttributeFloatValue(NS, "viewportHeight", 24);
                        s.mirror = x.getAttributeBooleanValue(NS, "autoMirrored", false);
                    } else if ("path".equals(x.getName())) {
                        final Path path = new Path();
                        PathData.parse(x.getAttributeValue(NS, "pathData"), new PathData.Sink() {
                            @Override public void move(float a, float b) { path.moveTo(a, b); }

                            @Override public void line(float a, float b) { path.lineTo(a, b); }

                            @Override public void cubic(float a, float b, float d, float e, float f, float g) { path.cubicTo(a, b, d, e, f, g); }

                            @Override public void close() { path.close(); }
                        });
                        s.paths.add(path);
                        s.colors.add(x.getAttributeIntValue(NS, "fillColor", 0xFF000000));
                    }
                }
            } catch (Exception ignored) {
            } finally {
                x.close();
            }
            return s;
        }

        @Override public int getIntrinsicWidth() { return Ui.dp(s.w); }

        @Override public int getIntrinsicHeight() { return Ui.dp(s.h); }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            int save = c.save();
            c.translate(b.left, b.top);
            c.scale(b.width() / s.w, b.height() / s.h);
            if (s.mirror) { // the whole app is right-to-left
                c.translate(s.w, 0);
                c.scale(-1, 1);
            }
            int alpha = p.getAlpha();
            for (int i = 0; i < s.paths.size(); i++) {
                p.setColor(s.colors.get(i));
                p.setAlpha(alpha);
                c.drawPath(s.paths.get(i), p);
            }
            c.restoreToCount(save);
        }
    }

    // ------------------------------------------------------------ touch feedback

    /** Content with a colored layer while the finger is down. */
    static final class Press extends Drawable {
        private final Drawable content, overlay;
        private boolean pressed;

        Press(Drawable content, Drawable overlay) {
            this.content = content;
            this.overlay = overlay;
        }

        @Override public boolean isStateful() { return true; }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean on = false;
            for (int s : state) if (s == android.R.attr.state_pressed) { on = true; break; }
            if (on == pressed) return false;
            pressed = on;
            invalidateSelf();
            return true;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            if (content != null) content.setBounds(b);
            overlay.setBounds(b);
        }

        @Override
        public void draw(Canvas c) {
            if (content != null) content.draw(c);
            if (pressed) overlay.draw(c);
        }

        @Override public void setAlpha(int a) { if (content != null) content.setAlpha(a); }

        @Override public void setColorFilter(ColorFilter f) { if (content != null) content.setColorFilter(f); }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------ seek bar, check box

    /** Thin rounded line, filled from the left by level (0–10000). */
    static final class Line extends Base {
        private final RectF r = new RectF();
        int color, back = 0x55888888;

        Line(int color) { this.color = color; }

        @Override protected boolean onLevelChange(int level) { invalidateSelf(); return true; }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float h = Ui.dp(4), y = b.exactCenterY();
            r.set(b.left, y - h / 2, b.right, y + h / 2);
            p.setColor(back);
            c.drawRoundRect(r, h / 2, h / 2, p);
            r.right = b.left + b.width() * getLevel() / 10000f;
            p.setColor(color);
            if (r.width() > 0) c.drawRoundRect(r, h / 2, h / 2, p);
        }
    }

    static final class Check extends Base {
        private final int color;
        private final RectF r = new RectF();
        private boolean on;

        Check(int color) { this.color = color; }

        @Override public int getIntrinsicWidth() { return Ui.dp(32); }

        @Override public int getIntrinsicHeight() { return Ui.dp(32); }

        @Override public boolean isStateful() { return true; }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean x = false;
            for (int s : state) if (s == android.R.attr.state_checked) { x = true; break; }
            if (x == on) return false;
            on = x;
            invalidateSelf();
            return true;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Ui.dp(9), x = b.exactCenterX(), y = b.exactCenterY(), k = Ui.dp(1);
            r.set(x - s, y - s, x + s, y + s);
            p.setStrokeWidth(Ui.dp(2));
            p.setColor(on ? color : Ui.TEXT2);
            p.setStyle(on ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            c.drawRoundRect(r, Ui.dp(2), Ui.dp(2), p);
            if (!on) return;
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            c.drawLine(x - 5 * k, y, x - 1.5f * k, y + 4 * k, p);
            c.drawLine(x - 1.5f * k, y + 4 * k, x + 6 * k, y - 4 * k, p);
        }
    }
}
