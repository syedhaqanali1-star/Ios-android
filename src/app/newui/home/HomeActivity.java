// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The home screen. Pages the user arranges, with folders and a dock; left of them the Today page;
 * all apps a swipe up; the search a swipe down.
 */
public final class HomeActivity extends Activity {
    static final int ICON = 58;

    /** What is being carried, and where it was taken from. */
    private static final class Carried {
        Store.Item item;
        int page = -1, place = -1, dock = -1;
        boolean moved;
        float x, y;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>();
    private final Map<View, String> dots = new HashMap<>();
    private final Runnable read = this::read, dotsLater = () -> main.post(this::showDots);
    private Ui ui;
    private String look;
    private Store store;
    private Stage stage;
    private FrameLayout folder;
    private View veil, home;
    private Pager pager;
    private Today today;
    private Horizon horizon;
    private Top top;
    private Drawer drawer;
    private Search search;
    private LinearLayout dock;
    private TextView marks, remove, makeDefault;
    private float open;  // how far the drawer is
    private boolean searching, inFront;
    private int loading;
    private Rect bars = new Rect();
    private Carried carried;
    private long turnAt;

    private final LauncherApps.Callback changes = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { load(); }
        @Override public void onPackageAdded(String p, UserHandle u) { load(); }
        @Override public void onPackageChanged(String p, UserHandle u) { load(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { load(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { load(); }
    };
    private final BroadcastReceiver minute = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick(); }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        look = Prefs.look(this);
        ui = new Ui(this);
        getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), ui.picture));
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        inks(this, ui.t.over != 0xFFFFFFFF);
        store = new Store(this, Prefs.columns(this));
        setContentView(build());
        getSystemService(LauncherApps.class).registerCallback(changes, main);
        read();
    }

    /** Dark or white signs in the phone's own bars. */
    static void inks(Activity a, boolean dark) {
        View d = a.getWindow().getDecorView();
        int now = d.getSystemUiVisibility(), both = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        d.setSystemUiVisibility(dark ? now | both : now & ~both);
    }

    @Override
    protected void onDestroy() {
        getSystemService(LauncherApps.class).unregisterCallback(changes);
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        inFront = true;
        if (!look.equals(Prefs.look(this))) {
            recreate();
            return;
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(minute, f);
        today.start();
        Notes.watch(dotsLater);
        showDots();
        tick();
    }

    private void tick() {
        if (horizon != null) horizon.invalidate();
        if (top != null) top.now();
    }

    @Override
    protected void onStop() {
        inFront = false;
        try {
            unregisterReceiver(minute);
        } catch (IllegalArgumentException e) {
            // It was built again before it showed.
        }
        today.stop();
        Notes.unwatch(dotsLater);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean mine = Prefs.isDefaultHome(this);
        makeDefault.setVisibility(mine ? View.GONE : View.VISIBLE);
        if (mine && !Prefs.of(this).getBoolean("dressed-silk", false)) {
            Prefs.of(this).edit().putBoolean("dressed-silk", true).apply();
            SettingsActivity.dress(this);
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        boolean covered = searching || folder.getVisibility() == View.VISIBLE || open > 0;
        close(inFront);
        if (inFront && !covered) pager.turn(1);
    }

    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (searching || folder.getVisibility() == View.VISIBLE || open > 0) close(true);
        else if (pager.page != 1) pager.turn(1);
        else if (!Prefs.isDefaultHome(this)) finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Today.BIND || request == Today.CONFIGURE) today.result(request, result);
    }

    private void close(boolean slowly) {
        if (searching) searching(false, "");
        if (folder.getVisibility() == View.VISIBLE) closeFolder();
        if (open > 0) {
            if (slowly) slide(0);
            else drawer(0);
        }
    }

    // ---- the apps ----

    private void load() {
        main.removeCallbacks(read);
        main.postDelayed(read, 1500);
    }

    private void read() {
        int turn = ++loading;
        String style = Prefs.text(this, Prefs.ICONS);
        new Thread(() -> {
            List<App> found = Apps.read(this, ui.dp(ICON), style, Prefs.accent(this));
            main.post(() -> {
                if (turn != loading || isDestroyed()) return;
                apps.clear();
                apps.addAll(found);
                store.load(apps);
                drawer.show(apps);
                show();
            });
        }, "apps").start();
    }

    private void open(App app) {
        Prefs.used(this, app);
        try {
            getSystemService(LauncherApps.class).startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    // ---- the picture ----

    private View build() {
        stage = new Stage(this);
        LinearLayout col = ui.column();
        home = col;
        makeDefault = ui.text(getString(R.string.make_default), 15, ui.t.ink);
        makeDefault.setTypeface(ui.bold);
        makeDefault.setGravity(Gravity.CENTER);
        ui.glass(makeDefault, 22);
        makeDefault.setOnClickListener(v -> ui.go(new Intent(Settings.ACTION_HOME_SETTINGS)));
        col.addView(makeDefault, Ui.at(Ui.FULL, ui.dp(44), ui.dp(22), ui.dp(6), ui.dp(22), ui.dp(4)));
        today = new Today(ui);
        pager = new Pager(this, new Pager.Watcher() {
            @Override public void moved(float at) { marks(at); }
            @Override public void sized() { show(); }
        });
        col.addView(pager, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        marks = ui.text("", 10, ui.t.over);
        marks.setGravity(Gravity.CENTER);
        marks.setLetterSpacing(0.4f);
        marks.setOnClickListener(v -> slide(1));
        col.addView(marks, Ui.at(Ui.FULL, ui.dp(26)));
        dock = ui.row();
        dock.setPadding(ui.dp(10), ui.dp(11), ui.dp(10), ui.dp(11));
        ui.glass(dock, 34);
        col.addView(dock, Ui.at(Ui.FULL, ui.dp(ICON + 22), ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(8)));
        col.setOnApplyWindowInsetsListener((v, i) -> {
            bars.set(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getStableInsetBottom());
            v.setPadding(bars.left, bars.top + ui.dp(4), bars.right, bars.bottom + ui.dp(4));
            return i;
        });
        stage.addView(col);

        remove = ui.text(getString(R.string.drop_remove), 15, ui.t.ink);
        remove.setTypeface(ui.bold);
        remove.setGravity(Gravity.CENTER);
        remove.setPadding(ui.dp(28), 0, ui.dp(28), 0);
        ui.glass(remove, 24);
        remove.setVisibility(View.GONE);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.WRAP, ui.dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        at.topMargin = ui.dp(44);
        stage.addView(remove, at);

        // Under whatever comes over the home screen, the picture out of focus.
        veil = new View(this);
        BitmapDrawable soft = new BitmapDrawable(getResources(), ui.soft);
        soft.setFilterBitmap(true);
        veil.setBackground(new LayerDrawable(new Drawable[] {soft, new ColorDrawable(ui.t.veil)}));
        veil.setVisibility(View.GONE);
        stage.addView(veil);

        drawer = new Drawer(ui, Prefs.columns(this), new Drawer.Host() {
            @Override public void open(App app) { HomeActivity.this.open(app); }
            @Override public void hold(App app, View icon) {
                Carried c = new Carried();
                c.item = new Store.Item(app);
                carry(c, icon);
            }
            @Override public void search() { searching(true, ""); }
        });
        drawer.setVisibility(View.INVISIBLE);  // laid out already, so that the first swipe is as quick as the others
        stage.addView(drawer);
        folder = new FrameLayout(this);
        folder.setVisibility(View.GONE);
        folder.setOnClickListener(v -> closeFolder());
        stage.addView(folder);
        search = new Search(ui, new Search.Host() {
            @Override public void open(App app) { HomeActivity.this.open(app); }
            @Override public void hold(App app, View icon) { menu(app, null); }
            @Override public void close() { searching(false, ""); }
            @Override public List<App> apps() { return apps; }
        });
        search.setVisibility(View.GONE);
        stage.addView(search);
        stage.setOnDragListener((v, e) -> drag(e));
        return stage;
    }

    /** The pages, from the arrangement. */
    private void show() {
        if (pager.getWidth() == 0 || apps.isEmpty()) return;
        dots.clear();
        pager.clear();
        pager.add(today);
        for (int p = 0; p < store.pages.size(); p++) pager.add(page(p));
        pager.stay();
        dock.removeAllViews();
        for (int i = 0; i < store.dock.size(); i++) {
            int place = i;
            Store.Item item = store.dock.get(i);
            View icon = icon(item);
            FrameLayout cell = new FrameLayout(this);
            cell.addView(icon, new FrameLayout.LayoutParams(ui.dp(ICON), ui.dp(ICON), Gravity.CENTER));
            touch(cell, icon, item, -1, -1, place);
            dock.addView(cell, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        }
        dock.setAlpha(store.dock.isEmpty() ? 0.4f : 1);
        showDots();
    }

    /** The search bar under the first page's apps. */
    private int foot(int page) {
        return page == 0 && Prefs.cards(this) ? ui.dp(64) : 0;
    }

    private int head(int page) {
        if (page == 0 && Prefs.cards(this)) {
            int room = pager.getHeight() - foot(0);
            return Math.max(room * 45 / 100, room - Store.UNDER * ui.dp(ICON + 38));
        }
        // The clock takes what six rows of icons with their names leave over.
        return page == 0 ? Math.max(pager.getHeight() * 22 / 100, Math.min(ui.dp(226), pager.getHeight() - Store.ROWS * ui.dp(ICON + 27))) : ui.dp(8);
    }

    private View page(int p) {
        FrameLayout page = new FrameLayout(this);
        int head = head(p), rows = store.places(p) / store.columns, side = ui.dp(10);
        int w = (pager.getWidth() - 2 * side) / store.columns, h = (pager.getHeight() - head - foot(p)) / rows;
        if (p == 0 && Prefs.cards(this)) {
            top = new Top(ui, head, v -> { options(); return true; });
            top.now();
            page.addView(top, new FrameLayout.LayoutParams(Ui.FULL, head));
            LinearLayout find = ui.row();
            find.setPadding(ui.dp(20), 0, ui.dp(8), 0);
            ui.pane(find, 26);
            ui.press(find);
            find.setContentDescription(getString(R.string.search_hint));
            find.addView(ui.icon(R.drawable.ic_search, ui.t.accent, 0), Ui.at(ui.dp(20), ui.dp(20)));
            TextView hint = ui.text(getString(R.string.search_dots), 17, ui.t.faint);
            hint.setPadding(ui.dp(14), 0, 0, 0);
            find.addView(hint, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            ImageView mic = ui.icon(R.drawable.ic_mic, ui.t.ink, 11);
            mic.setContentDescription(getString(R.string.speak));
            mic.setOnClickListener(v -> Top.speak(ui));
            find.addView(mic, Ui.at(ui.dp(44), ui.dp(44)));
            find.setOnClickListener(v -> searching(true, ""));
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.FULL, ui.dp(52), Gravity.BOTTOM);
            at.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(4));
            page.addView(find, at);
        } else if (p == 0) {
            horizon = new Horizon(ui, Math.min(1, head / (float) ui.dp(226)));
            horizon.taps(() -> ui.go(new Intent(AlarmClock.ACTION_SHOW_ALARMS)),
                    () -> ui.go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
            horizon.setOnLongClickListener(v -> { options(); return true; });
            page.addView(horizon, new FrameLayout.LayoutParams(Ui.FULL, head));
        }
        Store.Item[] items = store.pages.get(p);
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) continue;
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(w, h);
            at.leftMargin = side + i % store.columns * w;
            at.topMargin = head + i / store.columns * h;
            page.addView(cell(items[i], p, i, h), at);
        }
        page.setOnLongClickListener(v -> { options(); return true; });
        return page;
    }

    private View cell(Store.Item item, int page, int place, int h) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER);
        View icon = icon(item);
        int size = Math.min(ui.dp(ICON), h - ui.dp(26));
        cell.addView(icon, Ui.at(size, size));
        if (Prefs.on(this, Prefs.LABELS)) {
            TextView name = ui.text(item.title(), 12, ui.t.over);
            name.setGravity(Gravity.CENTER);
            name.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), 0);
            if (ui.t.over == 0xFFFFFFFF) name.setShadowLayer(ui.dp(2), 0, ui.dp(1), 0x66000000);
            cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
        }
        touch(cell, icon, item, page, place, -1);
        return cell;
    }

    private void touch(View cell, View icon, Store.Item item, int page, int place, int inDock) {
        cell.setContentDescription(item.title());
        ui.press(cell);
        cell.setOnClickListener(v -> {
            if (item.folder()) openFolder(item);
            else open(item.apps.get(0));
        });
        cell.setOnLongClickListener(v -> {
            Carried c = new Carried();
            c.item = item;
            c.page = page;
            c.place = place;
            c.dock = inDock;
            carry(c, icon);
            return true;
        });
    }

    /** An app's icon, or a folder's: glass with the first four in it. With a dot where there is something new. */
    private View icon(Store.Item item) {
        FrameLayout f = new FrameLayout(this);
        StringBuilder in = new StringBuilder(" ");
        for (App a : item.apps) in.append(a.pkg()).append(' ');
        if (item.folder()) {
            FrameLayout box = new FrameLayout(this);
            ui.pane(box, 19);
            int small = ui.dp(20), gap = ui.dp(4), from = (ui.dp(ICON) - 2 * small - gap) / 2;
            for (int i = 0; i < Math.min(4, item.apps.size()); i++) {
                ImageView v = new ImageView(this);
                v.setImageDrawable(item.apps.get(i).icon.getConstantState().newDrawable(getResources()));
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(small, small);
                at.leftMargin = from + i % 2 * (small + gap);
                at.topMargin = from + i / 2 * (small + gap);
                box.addView(v, at);
            }
            f.addView(box, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        } else {
            ImageView v = new ImageView(this);
            v.setImageDrawable(item.apps.get(0).icon.getConstantState().newDrawable(getResources()));
            f.addView(v, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        }
        View dot = new View(this);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(0xFFFF5B5B);
        d.setStroke(ui.dp(1.5f), 0xFFFFFFFF);
        dot.setBackground(d);
        dot.setVisibility(View.GONE);
        f.addView(dot, new FrameLayout.LayoutParams(ui.dp(13), ui.dp(13), Gravity.TOP | Gravity.END));
        dots.put(dot, in.toString());
        return f;
    }

    private void showDots() {
        Set<String> now = Notes.apps();
        for (Map.Entry<View, String> e : dots.entrySet()) {
            boolean on = false;
            for (String p : now) on |= e.getValue().contains(" " + p + " ");
            e.getKey().setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void marks(float at) {
        int here = Math.round(at);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < pager.count(); i++) s.append(i == 0 ? here == 0 ? "\u25C6" : "\u25C7" : i == here ? "\u25CF" : "\u25CB");
        marks.setText(s);
        marks.setContentDescription(getString(R.string.page, here, pager.count() - 1));
    }

    // ---- the drawer ----

    /** The drawer comes `u` of its way; the home screen draws back behind it. */
    private void drawer(float u) {
        open = Math.max(0, Math.min(1, u));
        boolean any = open > 0;
        if (!any && drawer.getVisibility() == View.VISIBLE) drawer.top();  // ready for the next time
        drawer.setVisibility(any ? View.VISIBLE : View.INVISIBLE);
        drawer.setTranslationY((1 - open) * stage.getHeight() * 0.9f);
        drawer.setAlpha(Math.min(1, open * 1.6f));
        veil(open);
    }

    private void veil(float u) {
        veil.setVisibility(u > 0 ? View.VISIBLE : View.GONE);
        veil.setAlpha(Math.min(1, u * 1.3f));
        home.setAlpha(1 - u);
        home.setScaleX(1 - 0.07f * u);
        home.setScaleY(1 - 0.07f * u);
    }

    private void slide(float to) {
        ValueAnimator a = ValueAnimator.ofFloat(open, to);
        a.setDuration(Math.round(120 + 200 * Math.abs(to - open)));
        a.setInterpolator(new DecelerateInterpolator(1.8f));
        a.addUpdateListener(x -> drawer((float) x.getAnimatedValue()));
        a.start();
    }

    private void searching(boolean on, String text) {
        if (on == searching) return;
        searching = on;
        if (on) {
            drawer.setVisibility(View.INVISIBLE);
            search.setVisibility(View.VISIBLE);
            search.setAlpha(0);
            search.setTranslationY(-ui.dp(24));
            search.animate().alpha(1).translationY(0).setDuration(200).start();
            veil(1);
            search.start(text);
        } else {
            search.stop();
            search.setVisibility(View.GONE);
            drawer(open);
        }
    }

    /** The whole screen. Up and down are its own; what is on it gets the rest. */
    @SuppressLint("ViewConstructor")
    private final class Stage extends FrameLayout {
        private final int slop;
        private float downX, downY, startY, from;
        private boolean pulling, down;
        private VelocityTracker speed;

        Stage(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (speed != null) speed.recycle();
                speed = VelocityTracker.obtain();
            }
            if (speed != null) speed.addMovement(e);
            return super.dispatchTouchEvent(e);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                pulling = false;
                return false;
            }
            if (e.getActionMasked() != MotionEvent.ACTION_MOVE || searching || carried != null || folder.getVisibility() == VISIBLE) return false;
            float dx = Math.abs(e.getX() - downX), dy = e.getY() - downY;
            if (Math.abs(dy) < slop || Math.abs(dy) < 1.3f * dx) return false;
            if (open > 0 ? dy > 0 && !drawer.grid.canScrollVertically(-1) : pager.page > 0) {
                pulling = true;
                down = open == 0 && dy > 0;
                from = open;
                startY = downY + Math.signum(dy) * slop;
            }
            return pulling;
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent e) {
            if (!pulling) return true;
            float up = (startY - e.getY()) / (getHeight() * 0.75f);
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_MOVE) {
                if (!down) drawer(from + up);
            } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
                pulling = false;
                speed.computeCurrentVelocity(1000);
                float v = -speed.getYVelocity() / ui.dp(1);
                if (down) {
                    if (-up > 0.06f && what == MotionEvent.ACTION_UP) pulled();
                } else {
                    if (what == MotionEvent.ACTION_UP) drawer(from + up);  // where it was let go, however late that is known
                    slide(v > 350 || v > -350 && open > (from > 0 ? 0.75f : 0.25f) ? 1 : 0);
                }
            }
            return true;
        }
    }

    @SuppressLint("WrongConstant")
    private void pulled() {
        if (!"notes".equals(Prefs.text(this, Prefs.PULL))) {
            searching(true, "");
            return;
        }
        try {
            Object bar = getSystemService("statusbar");
            bar.getClass().getMethod("expandNotificationsPanel").invoke(bar);
        } catch (ReflectiveOperationException | RuntimeException e) {
            searching(true, "");
        }
    }

    // ---- folders ----

    private void openFolder(Store.Item item) {
        folder.removeAllViews();
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(12), ui.dp(16), ui.dp(12), ui.dp(14));
        ui.clear(box, 34);
        box.setClickable(true);
        EditText name = ui.style(new EditText(this), item.name, 22, ui.t.ink);
        name.setTypeface(ui.bold);
        name.setGravity(Gravity.CENTER);
        name.setBackground(null);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setSelectAllOnFocus(true);
        name.setOnFocusChangeListener((v, on) -> {
            String s = name.getText().toString().trim();
            if (on || s.isEmpty() || s.equals(item.name)) return;
            item.name = s;
            store.save();
            show();
        });
        box.addView(name, Ui.at(Ui.FULL, ui.dp(44)));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout rows = ui.column();
        scroll.addView(rows);
        LinearLayout row = null;
        int n = item.apps.size();
        for (int i = 0; i < (n + 3) / 4 * 4; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                rows.addView(row, Ui.at(Ui.FULL, Ui.WRAP));
            }
            LinearLayout cell = ui.column();
            if (i < n) {
                App app = item.apps.get(i);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, ui.dp(9), 0, ui.dp(9));
                View icon = icon(new Store.Item(app));
                cell.addView(icon, Ui.at(ui.dp(ICON), ui.dp(ICON)));
                TextView t = ui.text(app.name, 12, ui.t.ink);
                t.setGravity(Gravity.CENTER);
                t.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), 0);
                cell.addView(t, Ui.at(Ui.FULL, Ui.WRAP));
                ui.press(cell);
                cell.setOnClickListener(v -> open(app));
                cell.setOnLongClickListener(v -> { menu(app, item); return true; });
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
        int high = Math.min((n + 3) / 4 * ui.dp(ICON + 40), stage.getHeight() / 2);
        box.addView(scroll, Ui.at(Ui.FULL, high));
        folder.addView(box, new FrameLayout.LayoutParams(Math.min(ui.dp(370), stage.getWidth() - ui.dp(36)), Ui.WRAP, Gravity.CENTER));
        folder.setVisibility(View.VISIBLE);
        folder.setFocusableInTouchMode(true);
        folder.requestFocus();
        box.setScaleX(0.8f);
        box.setScaleY(0.8f);
        box.setAlpha(0);
        box.animate().scaleX(1).scaleY(1).alpha(1).setDuration(200).setInterpolator(new DecelerateInterpolator(2)).start();
        veil(1);
        showDots();
    }

    private void closeFolder() {
        folder.requestFocus();  // the name is kept as the field loses it
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(folder.getWindowToken(), 0);
        folder.setVisibility(View.GONE);
        folder.removeAllViews();
        veil(open);
    }

    // ---- carrying ----

    private void carry(Carried c, View icon) {
        icon.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        int size = Math.round(ui.dp(ICON) * 1.15f);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.scale(size / (float) Math.max(1, icon.getWidth()), size / (float) Math.max(1, icon.getHeight()));
        icon.draw(canvas);
        View.DragShadowBuilder shadow = new View.DragShadowBuilder() {
            @Override public void onProvideShadowMetrics(android.graphics.Point s, android.graphics.Point at) {
                s.set(size, size);
                at.set(size / 2, size * 7 / 10);
            }
            @Override public void onDrawShadow(Canvas to) { to.drawBitmap(b, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG)); }
        };
        carried = c;
        c.x = stage.downX;
        c.y = stage.downY;
        if (!stage.startDragAndDrop(ClipData.newPlainText("", ""), shadow, c, 0)) carried = null;
    }

    private boolean drag(DragEvent e) {
        Carried c = carried;
        if (e.getAction() == DragEvent.ACTION_DRAG_ENDED) {
            carried = null;
            remove.setVisibility(View.GONE);
            store.save();
            show();
            return true;
        }
        if (c == null) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION:
                if (!c.moved && Math.hypot(e.getX() - c.x, e.getY() - c.y) > ui.dp(14)) {
                    c.moved = true;
                    if (open > 0) slide(0);
                    if (pager.page == 0) pager.turn(1);
                    remove.setText(c.page < 0 && c.dock < 0 ? R.string.drop_cancel : R.string.drop_remove);
                    remove.setVisibility(View.VISIBLE);
                    if (!Store.empty(store.pages.get(store.pages.size() - 1))) {  // one page more to carry it to
                        store.pages.add(new Store.Item[store.places(store.pages.size())]);
                        pager.add(page(store.pages.size() - 1));
                        marks(pager.page);
                    }
                }
                if (c.moved) edge(e.getX());
                remove.setAlpha(over(remove, e) ? 1 : 0.75f);
                break;
            case DragEvent.ACTION_DROP:
                carried = null;
                if (c.moved || Math.hypot(e.getX() - c.x, e.getY() - c.y) > ui.dp(14)) drop(c, e);
                else main.post(() -> held(c));
                break;
            default:
                break;
        }
        return true;
    }

    /** Held at the side, the next page comes. */
    private void edge(float x) {
        long now = android.os.SystemClock.uptimeMillis();
        int way = x < ui.dp(26) ? -1 : x > stage.getWidth() - ui.dp(26) ? 1 : 0;
        if (way == 0) {
            turnAt = 0;
        } else if (turnAt == 0) {
            turnAt = now + 450;
        } else if (now > turnAt && pager.page + way >= 1 && pager.page + way < pager.count()) {
            pager.turn(pager.page + way);
            turnAt = now + 900;
        }
    }

    private boolean over(View v, DragEvent e) {
        int[] a = new int[2], b = new int[2];
        v.getLocationInWindow(a);
        stage.getLocationInWindow(b);
        float x = e.getX() - a[0] + b[0], y = e.getY() - a[1] + b[1];
        return v.getVisibility() == View.VISIBLE && x >= 0 && y >= 0 && x < v.getWidth() && y < v.getHeight();
    }

    private void drop(Carried c, DragEvent e) {
        if (over(remove, e)) {
            take(c);
            return;
        }
        if (over(dock, e)) {
            int[] a = new int[2];
            dock.getLocationInWindow(a);
            if (c.dock < 0 && store.dock.size() >= Store.DOCK) {
                android.widget.Toast.makeText(this, R.string.dock_full, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            take(c);
            int n = store.dock.size(), at = Math.max(0, Math.min(n, Math.round((e.getX() - a[0]) / dock.getWidth() * (n + 1) - 0.5f)));
            store.dock.add(at, c.item);
            return;
        }
        int page = pager.page - 1;
        if (page < 0 || !over(pager, e)) return;
        int[] a = new int[2], b = new int[2];
        pager.getLocationInWindow(a);
        stage.getLocationInWindow(b);
        int head = head(page), rows = store.places(page) / store.columns, side = ui.dp(10);
        float x = e.getX() + b[0] - a[0] - side, y = e.getY() + b[1] - a[1] - head;
        float w = (pager.getWidth() - 2f * side) / store.columns, h = (pager.getHeight() - head - foot(page)) / (float) rows;
        int col = Math.max(0, Math.min(store.columns - 1, (int) (x / w))), line = Math.max(0, Math.min(rows - 1, (int) (y / h)));
        int place = line * store.columns + col;
        if (page == c.page && place == c.place) return;
        Store.Item[] at = store.pages.get(page);
        Store.Item there = at[place];
        // Onto the middle of an app or folder: together. Beside it: they change places.
        boolean middle = Math.abs(x - (col + 0.5f) * w) < w * 0.30f && !c.item.folder();
        if (there != null && middle) {
            take(c);
            if (there.folder()) {
                if (!there.apps.contains(c.item.apps.get(0))) there.apps.add(c.item.apps.get(0));
            } else if (there.apps.get(0) != c.item.apps.get(0)) {
                List<App> both = new ArrayList<>(there.apps);
                both.addAll(c.item.apps);
                at[place] = new Store.Item(getString(there.apps.get(0).group), both);
            }
            return;
        }
        take(c);
        at[place] = c.item;
        if (there == null) return;
        if (c.page >= 0) store.pages.get(c.page)[c.place] = there;
        else if (c.dock >= 0) store.dock.add(Math.min(c.dock, store.dock.size()), there);
        else store.add(there);
    }

    /** From where it was. */
    private void take(Carried c) {
        if (c.page >= 0) store.pages.get(c.page)[c.place] = null;
        else if (c.dock >= 0) store.dock.remove(c.item);
    }

    /** Held and let go without being carried: its menu. */
    private void held(Carried c) {
        if (!c.item.folder()) {
            menu(c.item.apps.get(0), null);
            return;
        }
        ui.menu(c.item.name, new CharSequence[] {getString(R.string.open), getString(R.string.ungroup)}, i -> {
            if (i == 0) {
                openFolder(c.item);
                return;
            }
            take(c);
            for (App a : c.item.apps) store.add(new Store.Item(a));
            store.save();
            show();
        });
    }

    private void menu(App app, Store.Item in) {
        LauncherApps launcher = getSystemService(LauncherApps.class);
        List<ShortcutInfo> shortcuts = new ArrayList<>();
        try {
            if (launcher.hasShortcutHostPermission()) {
                List<ShortcutInfo> found = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setPackage(app.pkg())
                        .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC), Process.myUserHandle());
                if (found != null) shortcuts.addAll(found.subList(0, Math.min(5, found.size())));
            }
        } catch (IllegalStateException | SecurityException e) {
            shortcuts.clear();
        }
        List<CharSequence> names = new ArrayList<>();
        List<Runnable> does = new ArrayList<>();
        for (ShortcutInfo s : shortcuts) {
            names.add(s.getShortLabel() == null ? s.getId() : s.getShortLabel());
            does.add(() -> {
                try {
                    launcher.startShortcut(s, null, null);
                } catch (RuntimeException e) {
                    ui.failed();
                }
            });
        }
        if (in != null) {
            names.add(getString(R.string.out_of_folder));
            does.add(() -> {
                in.apps.remove(app);
                store.add(new Store.Item(app));
                closeFolder();
                store.save();
                show();
            });
        } else if (!store.has(app)) {
            names.add(getString(R.string.add_home));
            does.add(() -> {
                store.add(new Store.Item(app));
                store.save();
                show();
            });
        } else {
            names.add(getString(R.string.off_home));
            does.add(() -> {
                for (Store.Item[] page : store.pages) for (int i = 0; i < page.length; i++) if (page[i] != null && page[i].apps.remove(app) && page[i].apps.isEmpty()) page[i] = null;
                store.dock.removeIf(i -> i.apps.remove(app) && i.apps.isEmpty());
                store.save();
                show();
            });
        }
        Uri pkg = Uri.fromParts("package", app.pkg(), null);
        names.add(getString(R.string.app_info));
        does.add(() -> ui.go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)));
        names.add(getString(R.string.uninstall));
        does.add(() -> ui.go(new Intent(Intent.ACTION_DELETE, pkg)));
        ui.menu(app.name, names.toArray(new CharSequence[0]), i -> does.get(i).run());
    }

    private void options() {
        ui.menu(getString(R.string.app_name), new CharSequence[] {getString(R.string.customize), getString(R.string.all_apps), getString(R.string.phone_settings)}, i -> {
            if (i == 0) startActivity(new Intent(this, SettingsActivity.class));
            else if (i == 1) slide(1);
            else ui.go(new Intent(Settings.ACTION_SETTINGS));
        });
    }
}
