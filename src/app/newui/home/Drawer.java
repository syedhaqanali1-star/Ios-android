// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** All apps, a swipe up from the home screen: kinds to choose from on top, letters down the side, the search below. */
@SuppressLint("ViewConstructor")
final class Drawer extends FrameLayout {
    interface Host {
        void open(App app, View from);
        void hold(App app, View icon);
        void search();
    }

    private static final int[] KINDS = {R.string.group_social, R.string.group_games, R.string.group_entertainment, R.string.group_productivity,
        R.string.group_creativity, R.string.group_shopping, R.string.group_finance, R.string.group_travel, R.string.group_reading, R.string.group_utilities, R.string.group_other};

    private final Ui ui;
    private final Host host;
    private final List<App> all = new ArrayList<>(), shown = new ArrayList<>();
    private final LinearLayout chips;
    private final TextView letters;
    private final HorizontalScrollView bar;
    final GridView grid;
    private final Grid adapter = new Grid();
    private final List<Character> index = new ArrayList<>();
    private int kind;
    private java.util.Map<String, Integer> counts = new java.util.HashMap<>();

    Drawer(Ui ui, int columns, Host host) {
        super(ui.a);
        this.ui = ui;
        this.host = host;
        LinearLayout col = ui.column();
        View grip = new View(ui.a);
        ui.lit(grip, 3);
        grip.setAlpha(0.5f);
        LinearLayout.LayoutParams at = Ui.at(ui.dp(38), ui.dp(5), 0, ui.dp(12), 0, ui.dp(12));
        at.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(grip, at);
        chips = ui.row();
        chips.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        bar = new HorizontalScrollView(ui.a);
        bar.setHorizontalScrollBarEnabled(false);
        bar.addView(chips);
        col.addView(bar, Ui.at(Ui.FULL, ui.dp(42)));
        grid = new GridView(ui.a);
        grid.setNumColumns(columns);
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(OVER_SCROLL_NEVER);
        grid.setSelector(android.R.color.transparent);
        grid.setClipToPadding(false);
        grid.setPadding(ui.dp(12), ui.dp(10), ui.dp(24), ui.dp(20));
        grid.setAdapter(adapter);
        letters = ui.text("", 11, ui.t.over);
        letters.setSingleLine(false);
        letters.setGravity(Gravity.CENTER);
        letters.setTypeface(ui.bold);
        letters.setLineSpacing(0, 1.32f);
        letters.setAlpha(0.8f);
        letters.setOnTouchListener((v, e) -> { slide(e); return true; });
        FrameLayout middle = new FrameLayout(ui.a);
        middle.addView(grid, new LayoutParams(Ui.FULL, Ui.FULL));
        middle.addView(letters, new LayoutParams(ui.dp(26), Ui.WRAP, Gravity.END | Gravity.CENTER_VERTICAL));
        col.addView(middle, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        LinearLayout find = ui.row();
        find.setGravity(Gravity.CENTER);
        ui.clear(find, 26);
        find.addView(ui.icon(R.drawable.ic_search, ui.t.ink, 0), Ui.at(ui.dp(17), ui.dp(17), 0, 0, ui.dp(9), 0));
        find.addView(ui.text(ui.a.getString(R.string.search_hint), 16, ui.t.ink));
        find.setOnClickListener(v -> host.search());
        col.addView(find, Ui.at(Ui.FULL, ui.dp(50), ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(14)));
        addView(col, new LayoutParams(Ui.FULL, Ui.FULL));
        setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
    }

    void show(List<App> apps) {
        all.clear();
        all.addAll(apps);
        choose(kind);
    }

    void count(java.util.Map<String, Integer> now) {
        if (now.equals(counts)) return;
        counts = now;
        adapter.notifyDataSetChanged();
    }

    void top() {
        grid.setSelection(0);
        if (kind != 0) choose(0);
        bar.scrollTo(0, 0);
    }

    private void choose(int which) {
        kind = which;
        shown.clear();
        for (App a : all) if (which == 0 || a.group == which) shown.add(a);
        chips.removeAllViews();
        chip(0, R.string.all);
        for (int k : KINDS) for (App a : all) if (a.group == k) { chip(k, k); break; }
        index.clear();
        for (App a : shown) {
            char c = letter(a);
            if (index.isEmpty() || index.get(index.size() - 1) != c) index.add(c);
        }
        StringBuilder s = new StringBuilder();
        for (char c : index) s.append(s.length() == 0 ? "" : "\n").append(c);
        letters.setText(s);
        letters.setVisibility(index.size() > 5 ? VISIBLE : GONE);
        adapter.notifyDataSetChanged();
        grid.setSelection(0);
    }

    private static char letter(App a) {
        char c = a.name.isEmpty() ? '#' : Character.toUpperCase(java.text.Normalizer.normalize(a.name, java.text.Normalizer.Form.NFD).charAt(0));
        return Character.isLetter(c) ? c : '#';
    }

    private void chip(int which, int name) {
        boolean on = which == kind;
        TextView v = ui.text(ui.a.getString(name), 14, on ? (ui.t.light ? 0xFFFFFFFF : 0xFF10131A) : ui.t.ink);
        if (on) v.setTypeface(ui.bold);
        v.setGravity(Gravity.CENTER);
        v.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        if (on) ui.lit(v, 18);
        else ui.clear(v, 18);
        ui.press(v);
        v.setOnClickListener(x -> choose(which));
        chips.addView(v, Ui.at(Ui.WRAP, ui.dp(36), ui.dp(4), 0, ui.dp(4), 0));
    }

    private void slide(MotionEvent e) {
        if (index.isEmpty() || letters.getHeight() == 0) return;
        int k = Math.max(0, Math.min(index.size() - 1, (int) (e.getY() / letters.getHeight() * index.size())));
        for (int i = 0; i < shown.size(); i++) {
            if (letter(shown.get(i)) == index.get(k)) {
                grid.setSelection(i);
                break;
            }
        }
        letters.setAlpha(e.getActionMasked() == MotionEvent.ACTION_UP ? 0.8f : 1);
    }

    private final class Grid extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout cell = (LinearLayout) old;
            if (cell == null) {
                cell = ui.column();
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, ui.dp(9), 0, ui.dp(9));
                FrameLayout box = new FrameLayout(ui.a);
                box.setClipChildren(false);
                box.addView(new ImageView(ui.a), new LayoutParams(Ui.FULL, Ui.FULL));
                LayoutParams at = new LayoutParams(Ui.WRAP, ui.dp(20), Gravity.TOP | Gravity.END);
                at.topMargin = at.rightMargin = -ui.dp(4);
                box.addView(HomeActivity.badge(ui), at);
                cell.setClipChildren(false);
                cell.addView(box, Ui.at(ui.dp(HomeActivity.ICON), ui.dp(HomeActivity.ICON)));
                TextView name = ui.text("", 12, ui.t.over);
                name.setGravity(Gravity.CENTER);
                name.setPadding(ui.dp(3), ui.dp(7), ui.dp(3), 0);
                cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
                ui.press(cell);
            }
            App app = shown.get(i);
            FrameLayout box = (FrameLayout) cell.getChildAt(0);
            ImageView icon = (ImageView) box.getChildAt(0);
            HomeActivity.number((TextView) box.getChildAt(1), counts.getOrDefault(app.pkg(), 0));
            Drawable d = app.icon;
            icon.setImageDrawable(d);
            ((TextView) cell.getChildAt(1)).setText(app.name);
            cell.setOnClickListener(v -> host.open(app, icon));
            cell.setOnLongClickListener(v -> { host.hold(app, icon); return true; });
            return cell;
        }
    }
}
