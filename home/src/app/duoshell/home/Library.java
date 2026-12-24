// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The page after the last: every app, sorted into glass folders by what it is for. */
@SuppressLint("ViewConstructor")
final class Library extends FrameLayout {
    interface Host {
        void open(App app);
        void menu(App app);
        void search();
        /** The page follows a finger that drags it back, by `dx`; at the end it goes or stays. */
        void drag(float dx, boolean end, float speed);
    }

    private static final int[] ORDER = {R.string.group_social, R.string.group_entertainment, R.string.group_games,
        R.string.group_productivity, R.string.group_creativity, R.string.group_shopping, R.string.group_finance,
        R.string.group_travel, R.string.group_reading, R.string.group_utilities, R.string.group_other};

    private final Activity a;
    private final Typeface face;
    private final Host host;
    private final LinearLayout rows;
    private final int slop;
    private float downX, downY;
    private boolean dragging;
    private VelocityTracker speed;

    Library(Activity a, Typeface face, Host host) {
        super(a);
        this.a = a;
        this.face = face;
        this.host = host;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        setBackgroundColor(0x33000014);
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        TextView search = text(16);
        search.setText(R.string.library);
        search.setGravity(Gravity.CENTER);
        Drawable glass = a.getDrawable(R.drawable.ic_search);
        glass.setBounds(0, 0, dp(15), dp(15));
        FrameLayout bar = new FrameLayout(a);
        search.setCompoundDrawablesRelative(glass, null, null, null);
        search.setCompoundDrawablePadding(dp(7));
        bar.addView(search, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        Glass.still(a, bar, dp(23));
        bar.setOnClickListener(v -> host.search());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(46));
        at.setMargins(dp(20), dp(4), dp(20), dp(10));
        all.addView(bar, at);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(24));
        rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        all.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        addView(all, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), dp(12) + i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), 0);
            return i;
        });
    }

    private int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private TextView text(float size) {
        TextView v = new TextView(a);
        v.setTextSize(size);
        v.setTextColor(Color.WHITE);
        v.setTypeface(face);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    /** `uses` counts what was opened from here; it stays on the phone. */
    void show(List<App> apps, SharedPreferences uses, int width) {
        rows.removeAllViews();
        if (apps.isEmpty()) return;
        Map<Integer, List<App>> groups = new LinkedHashMap<>();
        List<App> often = new ArrayList<>(apps), recent = new ArrayList<>(apps);
        often.sort((x, y) -> Integer.compare(uses.getInt(y.component.flattenToShortString(), 0), uses.getInt(x.component.flattenToShortString(), 0)));
        recent.sort((x, y) -> Long.compare(y.installed, x.installed));
        groups.put(R.string.group_suggestions, new ArrayList<>(often.subList(0, Math.min(4, often.size()))));
        groups.put(R.string.group_recent, new ArrayList<>(recent.subList(0, Math.min(12, recent.size()))));
        for (int g : ORDER) {
            List<App> in = new ArrayList<>();
            for (App app : apps) if (app.group == g) in.add(app);
            if (!in.isEmpty()) groups.put(g, in);
        }
        int columns = width > dp(560) ? 4 : 2, gap = dp(22), card = Math.min(dp(190), (width - (columns + 1) * gap) / columns);
        LinearLayout row = null;
        int k = 0;
        for (Map.Entry<Integer, List<App>> g : groups.entrySet()) {
            if (k++ % columns == 0) {
                row = new LinearLayout(a);
                row.setPadding(gap / 2, 0, gap / 2, 0);
                rows.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            row.addView(folder(a.getString(g.getKey()), g.getValue(), card), new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        }
        for (; k % columns != 0; k++) row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private View folder(String title, List<App> in, int card) {
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER_HORIZONTAL);
        all.setPadding(0, 0, 0, dp(14));
        FrameLayout box = new FrameLayout(a);
        Glass.still(a, box, dp(30));
        int pad = card / 11, icon = (card - 3 * pad) / 2;
        int large = in.size() > 4 ? 3 : in.size();
        for (int i = 0; i < large; i++) put(box, in.get(i), icon, pad + i % 2 * (icon + pad), pad + i / 2 * (icon + pad));
        if (in.size() > 4) {
            // The fourth place shows what else is in it, and opens it.
            FrameLayout more = new FrameLayout(a);
            int small = icon * 45 / 100, space = icon - 2 * small;
            for (int i = 0; i < 4 && i + 3 < in.size(); i++) {
                ImageView v = new ImageView(a);
                v.setImageDrawable(in.get(i + 3).icon.getConstantState().newDrawable(getResources()));
                LayoutParams at = new LayoutParams(small, small);
                at.leftMargin = i % 2 * (small + space);
                at.topMargin = i / 2 * (small + space);
                more.addView(v, at);
            }
            more.setContentDescription(title);
            Glass.springs(more);
            more.setOnClickListener(v -> openFolder(title, in));
            LayoutParams at = new LayoutParams(icon, icon);
            at.leftMargin = at.topMargin = 2 * pad + icon;
            box.addView(more, at);
        }
        box.setOnClickListener(v -> openFolder(title, in));
        all.addView(box, new LinearLayout.LayoutParams(card, card));
        TextView name = text(13);
        name.setText(title);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, 0);
        name.setShadowLayer(dp(2), 0, dp(1), 0x80000000);
        all.addView(name, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return all;
    }

    private void put(FrameLayout box, App app, int size, int x, int y) {
        ImageView v = new ImageView(a);
        v.setImageDrawable(app.icon.getConstantState().newDrawable(getResources()));
        v.setContentDescription(app.name);
        Glass.springs(v);
        v.setOnClickListener(w -> host.open(app));
        v.setOnLongClickListener(w -> { host.menu(app); return true; });
        LayoutParams at = new LayoutParams(size, size);
        at.leftMargin = x;
        at.topMargin = y;
        box.addView(v, at);
    }

    private void openFolder(String title, List<App> in) {
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(dp(10), dp(18), dp(10), dp(14));
        TextView head = text(20);
        head.setText(title);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, 0, 0, dp(12));
        all.addView(head);
        Dialog[] d = new Dialog[1];
        LinearLayout row = null;
        int k = 0;
        for (App app : in) {
            if (k++ % 4 == 0) {
                row = new LinearLayout(a);
                all.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(6), 0, dp(8));
            ImageView v = new ImageView(a);
            v.setImageDrawable(app.icon.getConstantState().newDrawable(getResources()));
            cell.addView(v, new LinearLayout.LayoutParams(dp(56), dp(56)));
            TextView name = text(12);
            name.setText(app.name);
            name.setGravity(Gravity.CENTER);
            name.setPadding(dp(2), dp(4), dp(2), 0);
            cell.addView(name, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            Glass.springs(cell);
            cell.setOnClickListener(w -> { d[0].dismiss(); host.open(app); });
            cell.setOnLongClickListener(w -> { d[0].dismiss(); host.menu(app); return true; });
            row.addView(cell, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        }
        for (; k % 4 != 0; k++) row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        d[0] = Glass.sheet(a, all, Math.min(dp(360), a.getResources().getDisplayMetrics().widthPixels * 92 / 100), Gravity.CENTER);
    }

    // ---- the swipe back ----

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
        }
        if (speed != null) speed.addMovement(raw(e));
        return super.dispatchTouchEvent(e);
    }

    /** The view moves under the finger, so its own coordinates would not do. */
    private static MotionEvent raw(MotionEvent e) {
        MotionEvent r = MotionEvent.obtain(e);
        r.setLocation(e.getRawX(), e.getRawY());
        return r;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getRawX();
            downY = e.getRawY();
            dragging = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float dx = e.getRawX() - downX;
            if (dx > slop && dx > 1.5f * Math.abs(e.getRawY() - downY)) dragging = true;
        }
        return dragging;
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        float dx = e.getRawX() - downX;
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_MOVE) {
            if (!dragging && dx > slop && dx > 1.5f * Math.abs(e.getRawY() - downY)) dragging = true;
            if (dragging) host.drag(Math.max(0, dx), false, 0);
        } else if (dragging && (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL)) {
            dragging = false;
            speed.computeCurrentVelocity(1000);
            host.drag(Math.max(0, dx), true, speed.getXVelocity());
        }
        return true;
    }
}
