package com.custom.files;

import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Drag the content down from its top to refresh. */
final class PullFrame extends FrameLayout {
    interface Rule { boolean ok(); }

    private final Runnable refresh;
    private final Rule allowed;
    private final FrameLayout badge;
    private final ImageView icon;
    private final int slop;
    private final Runnable hide = this::hideBadge;
    private float downX, downY, startY;
    private boolean tracking, dragging, busy;

    PullFrame(MainActivity a, Rule allowed, Runnable refresh) {
        super(a);
        this.refresh = refresh;
        this.allowed = allowed;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        badge = new FrameLayout(a);
        badge.setBackground(Ui.stroke(Ui.SURFACE, Ui.DIVIDER, 22));
        C.elev(badge, Ui.dp(4));
        icon = Ui.img(a, R.drawable.ic_refresh, Ui.PRIMARY);
        badge.addView(icon, new LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.CENTER));
        badge.setVisibility(GONE);
    }

    /** Call after the content was added, so the badge is drawn above it. */
    void ready() {
        addView(badge, new LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    private boolean canStart(MotionEvent e) {
        // the strip on the left belongs to the fast-scroll handle
        return !busy && allowed.ok() && e.getX() > Ui.dp(36) && !SheetFrame.scrollsUp(this, e.getRawX(), e.getRawY());
    }

    private void track(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = false;
                tracking = canStart(e);
                downX = e.getX();
                downY = e.getY();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!dragging) tracking = false;
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!tracking) return;
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging) {
                    if (dy < -slop || Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) { tracking = false; return; }
                    if (dy <= slop) return;
                    if (!allowed.ok()) { tracking = false; return; } // e.g. a long press started marking meanwhile
                    dragging = true;
                    startY = e.getY();
                    badge.animate().cancel();
                    icon.animate().cancel();
                    badge.setVisibility(VISIBLE);
                }
                place(Math.min(Ui.dp(96), Math.max(0, e.getY() - startY) * 0.5f));
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && badge.getAlpha() >= 1f) start();
                    else hideBadge();
                }
                tracking = dragging = false;
                break;
        }
    }

    /** Fully visible = far enough to refresh. */
    private void place(float y) {
        badge.setTranslationY(y - Ui.dp(44));
        badge.setAlpha(Math.min(1f, y / Ui.dp(64)));
        icon.setRotation(y / Ui.dp(64) * 270);
    }

    private void start() {
        busy = true;
        badge.animate().translationY(Ui.dp(16)).setDuration(150).start();
        icon.animate().rotationBy(720).setDuration(900).start();
        MainActivity.H.removeCallbacks(hide);
        MainActivity.H.postDelayed(hide, 900);
        refresh.run();
    }

    private void hideBadge() {
        busy = false;
        badge.animate().translationY(-Ui.dp(44)).alpha(0f).setDuration(180).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> { if (!dragging) badge.setVisibility(GONE); }).start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { track(e); return dragging; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) track(e);
        return true;
    }
}
