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

/** All apps, a swipe up from the home screen: pages of apps and folders, or one long list with kinds on top and letters down the side; the search below. */
@SuppressLint("ViewConstructor")
final class Drawer extends FrameLayout {
    interface Host {
        void open(App app, View from);
        void hold(App app, View icon);
        void hold(Store.Item folder, View icon);
        void folder(Store.Item folder);
        View icon(Store.Item item, int size, java.util.Map<TextView, String> dots);
        void settings();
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
    private final GridView grid;
    private final Pager pages;
    private final Dots marks;
    private final LinearLayout list, sheets;
    private final java.util.Map<TextView, String> dots = new java.util.HashMap<>();
    private List<List<Store.Item>> view = new ArrayList<>();
    Shelf shelf;
    private final Grid adapter = new Grid();
    private final List<Character> index = new ArrayList<>();
    private int kind;
    private java.util.Map<String, Integer> counts = new java.util.HashMap<>();

    Drawer(Ui ui, int columns, Host host) {
        super(ui.a);
        this.ui = ui;
        this.host = host;
        LinearLayout col = ui.column();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        head.setPadding(0, 0, ui.dp(20), 0);
        ImageView more = ui.icon(R.drawable.ic_more, ui.t.over, 11);
        more.setContentDescription(ui.a.getString(R.string.more_of));
        ui.press(more);
        more.setOnClickListener(v -> more());
        head.addView(more, Ui.at(ui.dp(46), ui.dp(46)));
        col.addView(head, Ui.at(Ui.FULL, ui.dp(48)));
        list = ui.column();
        sheets = ui.column();
        pages = new Pager(ui.a, new Pager.Watcher() {
            @Override public void moved(float at) { turned(at); }
            @Override public void sized() { lay(); }
        });
        pages.page = 0;
        marks = new Dots(ui);
        sheets.addView(pages, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        sheets.addView(marks, Ui.at(Ui.FULL, ui.dp(34)));
        chips = ui.row();
        chips.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        bar = new HorizontalScrollView(ui.a);
        bar.setHorizontalScrollBarEnabled(false);
        bar.addView(chips);
        list.addView(bar, Ui.at(Ui.FULL, ui.dp(42)));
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
        list.addView(middle, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        FrameLayout body = new FrameLayout(ui.a);
        body.addView(list, new LayoutParams(Ui.FULL, Ui.FULL));
        body.addView(sheets, new LayoutParams(Ui.FULL, Ui.FULL));
        col.addView(body, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        LinearLayout find = ui.row();
        find.setPadding(ui.dp(18), 0, ui.dp(6), 0);
        ui.glass(find, 27);
        ui.press(find);
        find.addView(ui.icon(R.drawable.ic_search, ui.t.ink, 0), Ui.at(ui.dp(20), ui.dp(20), 0, 0, ui.dp(12), 0));
        find.addView(ui.text(ui.a.getString(R.string.search), 17, ui.t.faint), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ImageView mic = ui.icon(R.drawable.ic_mic, ui.t.ink, 11);
        mic.setContentDescription(ui.a.getString(R.string.speak));
        mic.setOnClickListener(v -> Top.speak(ui));
        find.addView(mic, Ui.at(ui.dp(44), ui.dp(44)));
        find.setOnClickListener(v -> host.search());
        LinearLayout.LayoutParams low = Ui.at(ui.dp(268), ui.dp(54), 0, ui.dp(8), 0, ui.dp(12));
        low.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(find, low);
        addView(col, new LayoutParams(Ui.FULL, Ui.FULL));
        setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
    }

    void show(List<App> apps) {
        all.clear();
        all.addAll(apps);
        again();
    }

    /** After something was put elsewhere, or is to be shown in another way. */
    void again() {
        shelf = new Shelf(ui.a, all);
        boolean one = Prefs.on(ui.a, Prefs.LIST);
        list.setVisibility(one ? VISIBLE : GONE);
        sheets.setVisibility(one ? GONE : VISIBLE);
        if (one) choose(kind);
        else lay();
    }

    void count(java.util.Map<String, Integer> now) {
        if (now.equals(counts)) return;
        counts = now;
        adapter.notifyDataSetChanged();
        numbers();
    }

    private void numbers() {
        for (java.util.Map.Entry<TextView, String> e : dots.entrySet()) {
            int n = 0;
            for (java.util.Map.Entry<String, Integer> p : counts.entrySet()) if (e.getValue().contains(" " + p.getKey() + " ")) n += p.getValue();
            HomeActivity.number(e.getKey(), n);
        }
    }

    void top() {
        grid.setSelection(0);
        if (kind != 0) choose(0);
        bar.scrollTo(0, 0);
        if (pages.count() > 0 && pages.page != 0) {
            pages.page = 0;
            pages.stay();
        }
    }

    /** Whether a pull down is not the list's own. */
    boolean atTop() {
        return list.getVisibility() != VISIBLE || !grid.canScrollVertically(-1);
    }

    private void more() {
        boolean one = Prefs.on(ui.a, Prefs.LIST), own = Shelf.own(ui.a);
        List<CharSequence> names = new ArrayList<>();
        List<Runnable> does = new ArrayList<>();
        if (!one && (own || Shelf.kept(ui.a))) {
            names.add(ui.a.getString(own ? R.string.sort_name : R.string.sort_own));
            does.add(() -> Shelf.own(ui.a, !own));
        }
        names.add(ui.a.getString(one ? R.string.as_pages : R.string.as_list));
        does.add(() -> Prefs.of(ui.a).edit().putBoolean(Prefs.LIST, !one).commit());
        names.add(ui.a.getString(R.string.customize));
        does.add(host::settings);
        ui.menu(ui.a.getString(R.string.all_apps), names.toArray(new CharSequence[0]), i -> {
            does.get(i).run();
            again();
        });
    }

    // ---- in pages ----

    private static final int ACROSS = 4;

    private int down() {
        return Math.max(2, Math.min(6, pages.getHeight() / ui.dp(92)));
    }

    private void lay() {
        if (pages.getWidth() == 0 || shelf == null || list.getVisibility() == VISIBLE) return;
        view = shelf.view(ACROSS * down());
        dots.clear();
        pages.clear();
        for (int i = 0; i < view.size(); i++) pages.add(new FrameLayout(ui.a));
        pages.stay();
        fill(pages.page);
    }

    private void turned(float at) {
        marks.set(pages.count(), at);
        int p = Math.round(at);
        fill(p);
        // The ones beside it as soon as there is time, so that the first swipe finds them.
        post(() -> fill(p + 1));
        post(() -> fill(p - 1));
    }

    /** A page gets its apps only as it comes near: a phone full of apps would take long all at once. */
    private void fill(int p) {
        if (p < 0 || p >= pages.count() || p >= view.size()) return;
        FrameLayout page = (FrameLayout) pages.view(p);
        if (page.getChildCount() > 0) return;
        int side = ui.dp(12), w = (pages.getWidth() - 2 * side) / ACROSS, h = pages.getHeight() / down(), size = ui.dp(HomeActivity.ICON);
        for (int i = 0; i < view.get(p).size(); i++) {
            Store.Item item = view.get(p).get(i);
            LinearLayout cell = ui.column();
            cell.setGravity(Gravity.CENTER);
            cell.setClipChildren(false);
            View icon = host.icon(item, size, dots);
            cell.addView(icon, Ui.at(size, size));
            TextView name = ui.text(item.title(), 13, ui.t.over);
            name.setGravity(Gravity.CENTER);
            name.setPadding(ui.dp(3), ui.dp(8), ui.dp(3), 0);
            cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
            ui.press(cell);
            cell.setOnClickListener(v -> {
                if (item.folder()) host.folder(item);
                else host.open(item.apps.get(0), icon);
            });
            cell.setOnLongClickListener(v -> {
                if (item.folder()) host.hold(item, icon);
                else host.hold(item.apps.get(0), icon);
                return true;
            });
            LayoutParams at = new LayoutParams(w, h);
            at.leftMargin = side + i % ACROSS * w;
            at.topMargin = i / ACROSS * h;
            page.addView(cell, at);
        }
        numbers();
    }

    // ---- in one list ----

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
                at.topMargin = at.rightMargin = 0;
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
