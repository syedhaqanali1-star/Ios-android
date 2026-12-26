// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

/** Pages side by side, one at a time. A page that leaves draws back a little and fades. */
@SuppressLint("ViewConstructor")
final class Pager extends HorizontalScrollView {
    interface Watcher {
        /** `at` is the place between the pages: 1.5 is half way from the second to the third. */
        void moved(float at);
        void sized();
    }

    int page = 1;
    private final Watcher watcher;
    private final LinearLayout strip;
    private float back;  // how far the pages stand back, each on its own card
    private float downX;
    private boolean waits;  // for the pages to have their places
    private VelocityTracker speed;

    Pager(Context c, Watcher watcher) {
        super(c);
        this.watcher = watcher;
        strip = new LinearLayout(c);
        addView(strip);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
    }

    /** Between two pages. */
    boolean isMoving() {
        return getWidth() == 0 || Math.abs(getScrollX() - page * getWidth()) > 4;
    }

    int count() {
        return strip.getChildCount();
    }

    View view(int i) {
        return strip.getChildAt(i);
    }

    void clear() {
        strip.removeAllViews();
    }

    void add(View v) {
        strip.addView(v, new LinearLayout.LayoutParams(getWidth(), getHeight()));
    }

    void back(float u) {
        back = u;
        place();
    }

    void removeLast() {
        strip.removeViewAt(count() - 1);
        if (page < count()) return;
        page = count() - 1;
        stay();
    }

    /** After the pages were laid anew. */
    void stay() {
        page = Math.max(0, Math.min(count() - 1, page));
        waits = true;
        requestLayout();
    }

    void turn(int to) {
        if (count() == 0) {  // the pages are not there yet: stay() goes to it
            page = Math.max(0, to);
            return;
        }
        page = Math.max(0, Math.min(count() - 1, to));
        smoothScrollTo(page * getWidth(), 0);
        place();
    }

    private void place() {
        if (getWidth() == 0) return;
        float at = getScrollX() / (float) getWidth();
        for (int i = 0; i < count(); i++) {
            float far = Math.min(1, Math.abs(at - i));
            View v = view(i);
            float s = (1 - 0.10f * far) * (1 - back) + 0.88f * back;
            v.setScaleX(s);
            v.setScaleY(s);
            v.setAlpha(1 - 0.65f * far * (1 - back));
        }
        watcher.moved(at);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!waits || count() == 0) return;
        waits = false;
        scrollTo(page * getWidth(), 0);
        post(this::place);
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldL, int oldT) {
        super.onScrollChanged(l, t, oldL, oldT);
        place();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        post(watcher::sized);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
        }
        if (speed != null) speed.addMovement(e);
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void fling(int velocity) { }  // a page at a time, below

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        boolean used = super.onTouchEvent(e);
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
            float moved = e.getX() - downX, v = 0, d = getResources().getDisplayMetrics().density;
            if (speed != null) {
                speed.computeCurrentVelocity(1000);
                v = speed.getXVelocity();
            }
            boolean far = Math.abs(moved) > getWidth() / 3f || Math.abs(v) > 400 * d && Math.abs(moved) > 24 * d;
            turn(what == MotionEvent.ACTION_UP && far ? page + (moved < 0 ? 1 : -1) : page);
        }
        return used;
    }
}
