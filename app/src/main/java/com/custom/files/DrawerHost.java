package com.custom.files;

import android.graphics.Rect;
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

import java.util.Collections;

/**
 * Root layout that lets the side menu follow the finger: swipe from the right edge to open it,
 * swipe back to the right to close it.
 */
final class DrawerHost extends FrameLayout {
    private final MainActivity a;
    private final int slop, minFling;
    private VelocityTracker vt;
    private int pointer = -1;       // finger being followed, -1 = none
    private float downX, downY, dragX;
    private boolean dragging;

    DrawerHost(MainActivity a) {
        super(a);
        this.a = a;
        ViewConfiguration vc = ViewConfiguration.get(a);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 4;
    }

    /** Width of the strip on the right where an opening swipe may start. */
    private int edge() {
        int inset = 0;
        if (Build.VERSION.SDK_INT >= 29) {
            WindowInsets wi = getRootWindowInsets();
            if (wi != null) inset = wi.getSystemGestureInsets().right; // taken by the system "back" swipe
        }
        return inset + Ui.dp(40);
    }

    private boolean canStart(MotionEvent e) {
        if (a.drawer.open) return true; // close from anywhere
        View t = a.top();
        if (!(t instanceof HomeScreen) && !(t instanceof BrowserScreen)) return false;
        if (a.mini.getVisibility() == VISIBLE && e.getY() >= a.mini.getTop()) return false; // swiping it closes the player
        return e.getX() >= getWidth() - edge() && !scrollsSideways(this, e.getRawX(), e.getRawY());
    }

    /** The path bar and the search field keep their own sideways scrolling. */
    private static boolean scrollsSideways(ViewGroup g, float x, float y) {
        int[] p = new int[2];
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v.getVisibility() != VISIBLE) continue;
            v.getLocationOnScreen(p);
            if (x < p[0] || x >= p[0] + v.getWidth() || y < p[1] || y >= p[1] + v.getHeight()) continue;
            if ((v instanceof HorizontalScrollView || v instanceof EditText) && v.canScrollHorizontally(1)) return true;
            if (v instanceof ViewGroup && scrollsSideways((ViewGroup) v, x, y)) return true;
        }
        return false;
    }

    private void track(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                if (!canStart(e)) return;
                pointer = e.getPointerId(0);
                downX = e.getX();
                downY = e.getY();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!dragging) reset(); // two fingers: not our gesture
                break;
            case MotionEvent.ACTION_MOVE: {
                int i = pointer < 0 ? -1 : e.findPointerIndex(pointer);
                if (i < 0) return;
                vt.addMovement(e);
                float dx = e.getX(i) - downX, dy = e.getY(i) - downY;
                if (!dragging) {
                    float forward = a.drawer.open ? dx : -dx;
                    if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) { reset(); return; } // vertical scroll
                    if (forward <= slop || Math.abs(dx) < Math.abs(dy) * 1.5f) return;
                    dragging = true;
                    dragX = e.getX(i);
                    a.hideKeyboard();
                    a.drawer.dragStart();
                }
                a.drawer.dragBy(e.getX(i) - dragX);
                dragX = e.getX(i);
                break;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(e.getActionIndex()) == pointer) finish();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                finish();
                break;
        }
    }

    private void finish() {
        if (dragging) {
            vt.computeCurrentVelocity(1000);
            float v = vt.getXVelocity(pointer);
            a.drawer.dragEnd(Math.abs(v) > minFling ? (v < 0 ? 1 : -1) : 0);
        }
        reset();
    }

    private void reset() {
        dragging = false;
        pointer = -1;
        if (vt != null) { vt.recycle(); vt = null; }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        track(e);
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // DOWN was already seen in onInterceptTouchEvent
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) track(e);
        return true;
    }

    /** On phones with gesture navigation, keep a strip of the home screen's right edge for the menu. */
    static void reserveEdge(View home) {
        if (Build.VERSION.SDK_INT < 29) return;
        int w = home.getWidth(), mid = home.getHeight() / 2, half = Ui.dp(100); // the system allows 200dp at most
        home.setSystemGestureExclusionRects(Collections.singletonList(new Rect(w - Ui.dp(40), mid - half, w, mid + half)));
    }
}
