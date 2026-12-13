package com.custom.files;

import android.app.Dialog;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Wraps a bottom sheet so it can be closed by dragging it down. */
final class SheetFrame extends FrameLayout {
    private static final float DIM = 0.32f;
    private final Dialog dialog;
    private final View sheet;
    private final int slop, minFling;
    private VelocityTracker vt;
    private float downX, downY, startY;
    private boolean tracking, dragging, closing;

    SheetFrame(Context c, Dialog dialog, View sheet) {
        super(c);
        this.dialog = dialog;
        this.sheet = sheet;
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 6;
        addView(sheet, new LayoutParams(Ui.MATCH, Ui.WRAP));
    }

    /** A list inside the sheet that is not at its top keeps the gesture for scrolling. */
    private static boolean scrollsUp(ViewGroup g, float x, float y) {
        int[] p = new int[2];
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v.getVisibility() != VISIBLE) continue;
            v.getLocationOnScreen(p);
            if (x < p[0] || x >= p[0] + v.getWidth() || y < p[1] || y >= p[1] + v.getHeight()) continue;
            if (v.canScrollVertically(-1)) return true;
            if (v instanceof ViewGroup && scrollsUp((ViewGroup) v, x, y)) return true;
        }
        return false;
    }

    private void track(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                if (closing || scrollsUp(this, e.getRawX(), e.getRawY())) return;
                tracking = true;
                downX = e.getX();
                downY = e.getY();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!dragging) reset();
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!tracking) return;
                vt.addMovement(e);
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging) {
                    if (dy < -slop || Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) { reset(); return; }
                    if (dy <= slop) return;
                    dragging = true;
                    startY = e.getY();
                    sheet.animate().cancel();
                }
                move(Math.max(0, e.getY() - startY));
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getYVelocity(), y = sheet.getTranslationY();
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (up && v > -minFling && (v > minFling || y > Math.min(sheet.getHeight() * 0.3f, Ui.dp(160)))) close();
                    else sheet.animate().translationY(0).setDuration(160).setInterpolator(new DecelerateInterpolator())
                            .setUpdateListener(a -> dim()).start();
                }
                reset();
                break;
        }
    }

    private void move(float y) {
        sheet.setTranslationY(y);
        dim();
    }

    private void dim() {
        Window w = dialog.getWindow();
        if (w != null && sheet.getHeight() > 0) w.setDimAmount(DIM * (1f - Math.min(1f, sheet.getTranslationY() / sheet.getHeight())));
    }

    private void close() {
        closing = true;
        Window w = dialog.getWindow();
        if (w != null) w.setWindowAnimations(0); // it already slid out
        sheet.animate().translationY(sheet.getHeight()).setDuration(140).setUpdateListener(a -> dim())
                .withEndAction(() -> { try { dialog.dismiss(); } catch (Exception ignored) { } }).start();
    }

    private void reset() {
        tracking = dragging = false;
        if (vt != null) { vt.recycle(); vt = null; }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return closing || super.dispatchTouchEvent(e); // no taps while sliding out
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        track(e);
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) track(e);
        return true;
    }
}
