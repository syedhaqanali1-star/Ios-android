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
    /** How large an app's icon is; the user's choice, taken up as the home screen is made. */
    static int ICON = 58;

    /** What is being carried, and where it was taken from. */
    private static final class Carried {
        Store.Item item;
        int page = -1, place = -1, dock = -1;
        boolean moved;
        float x, y;
        Store.Item shelf;  // the folder in the list of all apps, or the app there, that this is a copy of
        Rect at;       // where on the screen it is held
        Bitmap seen;   // and how it looks
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>();
    private final Map<TextView, String> dots = new HashMap<>();
    private final Runnable read = this::read, dotsLater = () -> main.post(this::showDots);
    private Ui ui;
    private String look;
    private Store store;
    private Stage stage;
    private FrameLayout folder;
    private View veil, home;
    private Pager pager;
    private Today today;
    private Widgets widgets;
    private Top top;
    private Frame frame;
    private Drawer drawer;
    private Search search;
    private LinearLayout dock;
    private TextView remove, makeDefault;
    private Dots marks;
    private LinearLayout tools, heads;
    private ImageView first, bin;
    private boolean editing;  // the pages stand back, with what can be done to them below
    private float open;  // how far the drawer is
    private boolean searching, inFront, web;
    private int loading;
    private Rect bars = new Rect();
    private Carried carried;
    private long turnAt;
    private final java.util.Set<Store.Item> asked = new java.util.HashSet<>();  // the copied widgets that were asked for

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
        ICON = Prefs.icon(this);
        ui = new Ui(this);
        getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), ui.picture));
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        inks(this, ui.t.over != 0xFFFFFFFF);
        store = new Store(this);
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
        getSystemService(android.hardware.display.DisplayManager.class).registerDisplayListener(screens, main);
        Dex.check(this);
        widgets.start();
        today.start();
        Notes.watch(dotsLater);
        showDots();
        tick();
    }

    private void tick() {
        if (top != null) top.now();
        if (inFront) offer();
    }

    @Override
    protected void onStop() {
        inFront = false;
        try {
            getSystemService(android.hardware.display.DisplayManager.class).unregisterDisplayListener(screens);
            unregisterReceiver(minute);
        } catch (IllegalArgumentException e) {
            // It was built again before it showed.
        }
        widgets.stop();
        if (frame != null) frame.close();
        Notes.unwatch(dotsLater);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean mine = Prefs.isDefaultHome(this);
        offer();
        if (mine && !Prefs.of(this).getBoolean("dressed-silk", false)) {
            Prefs.of(this).edit().putBoolean("dressed-silk", true).apply();
            SettingsActivity.dress(this);
        }
    }

    /** Over the pages: what would make this the home screen, or the desktop for a monitor that has none yet. */
    private void offer() {
        boolean mine = Prefs.isDefaultHome(this);
        android.view.Display big = Dex.screen(this);
        boolean desk = mine && big != null && DesktopActivity.open == null;
        makeDefault.setText(desk ? R.string.open_desktop : R.string.make_default);
        makeDefault.setOnClickListener(v -> {
            if (desk) Dex.begin(this, big.getDisplayId());
            else ui.go(new Intent(Settings.ACTION_HOME_SETTINGS));
            main.postDelayed(this::offer, 2500);
            main.postDelayed(this::offer, 7000);
        });
        makeDefault.setVisibility(mine && !desk ? View.GONE : View.VISIBLE);
    }

    private final android.hardware.display.DisplayManager.DisplayListener screens = new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { for (int s : new int[] {1200, 6000, 12000, 20000}) main.postDelayed(HomeActivity.this::offer, s); }
        @Override public void onDisplayRemoved(int id) { main.postDelayed(HomeActivity.this::offer, 300); }
        @Override public void onDisplayChanged(int id) { }
    };

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        boolean covered = editing || searching || folder.getVisibility() == View.VISIBLE || open > 0;
        close(inFront);
        if (inFront && !covered) pager.turn(1);
    }

    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (open > 0 && !searching && folder.getVisibility() == View.VISIBLE) closeFolder();  // back to the list it is in
        else if (editing || searching || folder.getVisibility() == View.VISIBLE || open > 0 || frame != null) close(true);
        else if (pager.page != 1) pager.turn(1);
        else if (!Prefs.isDefaultHome(this)) finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Widgets.BIND || request == Widgets.CONFIGURE) {
            widgets.result(request, result);
            if (Prefs.of(this).getBoolean("bring", false)) main.postDelayed(this::next, 700);
        }
    }

    private void close(boolean slowly) {
        if (frame != null) frame.close();
        edit(false);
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
                bring();
                if (Prefs.of(this).getBoolean("shelf-new", false)) {
                    Plan.shelf(this, apps);
                    Prefs.of(this).edit().remove("shelf-new").commit();
                }
                drawer.show(seen());
                show();
            });
        }, "apps").start();
    }

    /** Opens an app, whose screen grows out of its icon where that is known. */
    private void open(App app, View from) {
        Prefs.used(this, app);
        try {
            android.graphics.Rect at = null;
            android.os.Bundle how = null;
            if (from != null && from.getWidth() > 0) {
                int[] xy = new int[2];
                from.getLocationOnScreen(xy);
                at = new android.graphics.Rect(xy[0], xy[1], xy[0] + from.getWidth(), xy[1] + from.getHeight());
                how = android.app.ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.getWidth(), from.getHeight()).toBundle();
            }
            getSystemService(LauncherApps.class).startMainActivity(app.component, Process.myUserHandle(), at, how);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    // ---- the picture ----

    private View build() {
        stage = new Stage(this);
        stage.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout col = ui.column();
        home = col;
        makeDefault = ui.text(getString(R.string.make_default), 15, ui.t.ink);
        makeDefault.setTypeface(ui.bold);
        makeDefault.setGravity(Gravity.CENTER);
        ui.glass(makeDefault, 22);
        col.addView(makeDefault, Ui.at(Ui.FULL, ui.dp(44), ui.dp(22), ui.dp(6), ui.dp(22), ui.dp(4)));
        widgets = new Widgets(ui);
        top = new Top(ui, () -> {
            web = true;
            searching(true, "");
        }, this::engine);
        today = new Today(ui, widgets);
        pager = new Pager(this, new Pager.Watcher() {
            @Override public void moved(float at) { marks(at); }
            @Override public void sized() { show(); }
        });
        col.addView(pager, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        marks = new Dots(ui);
        marks.home = true;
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

        tools();

        // Under whatever comes over the home screen, the picture out of focus.
        veil = new View(this);
        BitmapDrawable soft = new BitmapDrawable(getResources(), ui.soft);
        soft.setFilterBitmap(true);
        veil.setBackground(new LayerDrawable(new Drawable[] {soft, new ColorDrawable(ui.t.veil)}));
        veil.setVisibility(View.GONE);
        stage.addView(veil);

        drawer = new Drawer(ui, Math.min(5, Prefs.columns(this)), new Drawer.Host() {
            @Override public void open(App app, View from) { HomeActivity.this.open(app, from); }
            @Override public void hold(App app, View icon) {
                Carried c = new Carried();
                c.item = new Store.Item(app);
                c.shelf = c.item;
                carry(c, icon);
            }
            @Override public void hold(Store.Item folder, View icon) {
                Carried c = new Carried();
                c.item = new Store.Item(folder.name, folder.apps);
                c.shelf = folder;
                carry(c, icon);
            }
            @Override public void folder(Store.Item folder) { openFolder(folder); }
            @Override public View icon(Store.Item item, int size, Map<TextView, String> dots) { return HomeActivity.this.icon(item, size, dots); }
            @Override public void settings() { startActivity(new Intent(HomeActivity.this, SettingsActivity.class)); }
            @Override public void search() { searching(true, ""); }
        });
        drawer.setVisibility(View.INVISIBLE);  // laid out already, so that the first swipe is as quick as the others
        stage.addView(drawer);
        folder = new FrameLayout(this);
        folder.setVisibility(View.GONE);
        folder.setOnClickListener(v -> closeFolder());
        stage.addView(folder);
        search = new Search(ui, new Search.Host() {
            @Override public void open(App app) { HomeActivity.this.open(app, null); }
            @Override public void hold(App app, View icon) { menu(app, null, where(icon), null, false); }
            @Override public void close() { searching(false, ""); }
            @Override public List<App> apps() { return seen(); }
            @Override public void engine() { HomeActivity.this.engine(); }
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
        top.clear();
        pager.clear();
        pager.add(today);
        for (int p = 0; p < store.pages.size(); p++) pager.add(page(p));
        if (editing) pager.add(plusPage());
        pager.stay();
        dock.removeAllViews();
        for (int i = 0; i < store.dock.size(); i++) {
            int place = i;
            Store.Item item = store.dock.get(i);
            View icon = icon(item, ui.dp(ICON));
            FrameLayout cell = new FrameLayout(this);
            cell.addView(icon, new FrameLayout.LayoutParams(ui.dp(ICON), ui.dp(ICON), Gravity.CENTER));
            touch(cell, icon, item, -1, -1, place);
            dock.addView(cell, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        }
        dock.setAlpha(store.dock.isEmpty() ? 0.4f : 1);
        top.now();
        showDots();
        if (editing) dress();
    }

    private View page(int p) {
        FrameLayout page = new FrameLayout(this);
        int side = ui.dp(10), w = (pager.getWidth() - 2 * side) / store.columns, h = pager.getHeight() / store.rows;
        Store.Item[] items = store.pages.get(p);
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) continue;
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(w * items[i].w, h * items[i].h);
            at.leftMargin = side + i % store.columns * w;
            at.topMargin = i / store.columns * h;
            page.addView(items[i].large() ? large(items[i], p, i, w * items[i].w, h * items[i].h) : items[i].wide() ? wide(items[i], p, i, w * items[i].w, h * items[i].h) : cell(items[i], p, i, h), at);
        }
        page.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            edit(true);
            return true;
        });
        return page;
    }

    /** Notices a long press on what is in it, also on another app's widget, which keeps its touches to itself. */
    private final class Held extends FrameLayout {
        private final Runnable held;
        private float x, y;

        Held(Runnable then) {
            super(HomeActivity.this);
            held = then;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) {
                x = e.getX();
                y = e.getY();
                postDelayed(held, ViewConfiguration.getLongPressTimeout() + 60);
            } else if (what != MotionEvent.ACTION_MOVE || Math.hypot(e.getX() - x, e.getY() - y) > ui.dp(10)) {
                removeCallbacks(held);
            }
            super.dispatchTouchEvent(e);
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(held);
            super.onDetachedFromWindow();
        }
    }

    /** A card, a widget, or the place where one is to come. */
    private View large(Store.Item item, int page, int place, int w, int h) {
        Held[] box = new Held[1];
        box[0] = new Held(() -> {
            if (carried != null || pager.isMoving()) return;
            Carried c = new Carried();
            c.item = item;
            c.page = page;
            c.place = place;
            carry(c, box[0]);
        });
        View in = null;
        if (item.widget != 0) in = widgets.view(item.widget, w - ui.dp(12), h - ui.dp(12));
        else if (!"hole".equals(item.card)) in = top.make(item.card, h);
        if (in == null) {
            android.appwidget.AppWidgetProviderInfo known = widgets.find(item.provider);
            LinearLayout hole = ui.column();
            hole.setGravity(Gravity.CENTER);
            ui.pane(hole, 26);
            ui.press(hole);
            hole.setAlpha(0.8f);
            TextView plus = ui.text("+", 26, ui.t.accent);
            plus.setGravity(Gravity.CENTER);
            hole.addView(plus);
            TextView name = ui.text(known != null ? known.loadLabel(getPackageManager()) : getString(R.string.choose_widget), 13, ui.t.ink);
            name.setGravity(Gravity.CENTER);
            name.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), 0);
            hole.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
            hole.setOnClickListener(v -> fill(item));
            in = hole;
        }
        boolean own = item.widget == 0 && !"hole".equals(item.card);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL);
        if (!own) at.setMargins(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        box[0].addView(in, at);
        return box[0];
    }

    /** Puts a widget, or one of the cards, where there is a place for one. */
    private void fill(Store.Item item) {
        android.appwidget.AppWidgetProviderInfo known = widgets.find(item.provider);
        if (known != null) {
            widgets.add(known, id -> filled(item, null, id));
            return;
        }
        widgets.choose(getString(R.string.widget_for, item.w, item.h), kind -> filled(item, kind, 0), i -> widgets.add(i, id -> filled(item, null, id)));
    }

    private void filled(Store.Item item, String card, int widget) {
        item.card = card;
        item.widget = widget;
        item.provider = null;
        store.save();
        show();
    }

    /** The widgets of a copied home screen: at once where Android lets this one show them, else asked for one after the other. */
    private void bring() {
        boolean any = false;
        for (Store.Item[] page : store.pages) for (Store.Item i : page) {
            if (i == null || !"hole".equals(i.card) || i.provider == null) continue;
            android.appwidget.AppWidgetProviderInfo known = widgets.find(i.provider);
            int id = known == null ? 0 : widgets.quietly(known);
            if (id == 0) continue;
            i.card = null;
            i.widget = id;
            i.provider = null;
            any = true;
        }
        if (any) store.save();
        if (Prefs.of(this).getBoolean("bring", false)) main.postDelayed(this::next, 900);
    }

    private void next() {
        if (!inFront || isDestroyed() || widgets.busy()) return;
        for (Store.Item[] page : store.pages) for (Store.Item i : page) {
            if (i == null || !"hole".equals(i.card) || i.provider == null || asked.contains(i)) continue;
            android.appwidget.AppWidgetProviderInfo known = widgets.find(i.provider);
            if (known == null) continue;
            asked.add(i);
            widgets.add(known, id -> {
                filled(i, null, id);
                main.postDelayed(this::next, 500);
            });
            return;
        }
        Prefs.of(this).edit().remove("bring").apply();
    }

    /** Another search engine: its sign on the bar. */
    private void engine() {
        look = Prefs.look(this);
        show();
    }

    private void addWidget() {
        float w = (pager.getWidth() - 2f * ui.dp(10)) / store.columns, h = pager.getHeight() / (float) store.rows;
        widgets.choose(getString(R.string.add_widget), kind -> {
            for (int k = 0; k < Top.KINDS.length; k++) if (Top.KINDS[k].equals(kind)) place(new Store.Item(kind, 0, Math.min(store.columns, Top.SIZES[k][0]), Top.SIZES[k][1]));
        }, i -> widgets.add(i, id -> {
            int[] size = widgets.size(i, w, h, store.columns, store.rows);
            place(new Store.Item(null, id, size[0], size[1]));
        }));
    }

    /** On the page that shows where there is room, else on the first that has some. */
    private void place(Store.Item item) {
        int page = Math.max(0, Math.min(store.pages.size() - 1, pager.page - 1));
        if (!store.near(page, 0, item)) store.add(item);
        for (int p = 0; p < store.pages.size(); p++) for (Store.Item i : store.pages.get(p)) if (i == item) page = p;
        store.save();
        show();
        pager.page = page + 1;
        pager.stay();
    }

    /** The frame round a widget by whose sides it is made larger and smaller. */
    private final class Frame extends View {
        private final Store.Item item;
        private final int page;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int place, side = -1;  // left, top, right, bottom

        Frame(Store.Item item, int page, int place) {
            super(HomeActivity.this);
            this.item = item;
            this.page = page;
            this.place = place;
        }

        private float w() { return (pager.getWidth() - 2f * ui.dp(10)) / store.columns; }

        private float h() { return pager.getHeight() / store.rows; }

        private android.graphics.RectF box() {
            int[] a = new int[2], b = new int[2];
            pager.getLocationInWindow(a);
            getLocationInWindow(b);
            float x = a[0] - b[0] + ui.dp(10) + place % store.columns * w(), y = a[1] - b[1] + place / store.columns * h();
            return new android.graphics.RectF(x + ui.dp(3), y + ui.dp(3), x + item.w * w() - ui.dp(3), y + item.h * h() - ui.dp(3));
        }

        private float[][] knobs(android.graphics.RectF r) {
            return new float[][] {{r.left, r.centerY()}, {r.centerX(), r.top}, {r.right, r.centerY()}, {r.centerX(), r.bottom}};
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawColor(0x40000000);
            android.graphics.RectF r = box();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ui.dp(2.5f));
            p.setColor(ui.t.accent);
            c.drawRoundRect(r, ui.dp(28), ui.dp(28), p);
            for (float[] k : knobs(r)) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(k[0], k[1], ui.dp(9), p);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(ui.t.accent);
                c.drawCircle(k[0], k[1], ui.dp(9), p);
            }
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent e) {
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) {
                side = -1;
                float near = ui.dp(44);
                float[][] all = knobs(box());
                for (int i = 0; i < 4; i++) {
                    float d = (float) Math.hypot(all[i][0] - e.getX(), all[i][1] - e.getY());
                    if (d < near) {
                        near = d;
                        side = i;
                    }
                }
                if (side < 0 && !box().contains(e.getX(), e.getY())) close();
            } else if (what == MotionEvent.ACTION_MOVE && side >= 0) {
                android.graphics.RectF r = box();
                int col = place % store.columns, line = place / store.columns, w = item.w, h = item.h;
                float x0 = r.left - ui.dp(3) - col * w(), y0 = r.top - ui.dp(3) - line * h();
                int x = Math.round((e.getX() - x0) / w()), y = Math.round((e.getY() - y0) / h());
                if (side == 0) { int right = col + w; col = Math.max(0, Math.min(right - 1, x)); w = right - col; }
                if (side == 2) w = Math.max(1, Math.min(store.columns, x) - col);
                if (side == 1) { int foot = line + h; line = Math.max(0, Math.min(foot - 1, y)); h = foot - line; }
                if (side == 3) h = Math.max(1, Math.min(store.rows, y) - line);
                int to = line * store.columns + col;
                Store.Item[] at = store.pages.get(page);
                if ((w != item.w || h != item.h || to != place) && store.free(at, to, w, h, item)) {
                    at[place] = null;
                    at[to] = item;
                    place = to;
                    item.w = w;
                    item.h = h;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    show();
                    invalidate();
                }
            }
            return true;
        }

        void close() {
            if (frame != this) return;
            frame = null;
            stage.removeView(this);
            store.save();
        }
    }

    /** A folder over several places: up to nine of its apps to open right there, the last place for the rest. */
    private View wide(Store.Item item, int page, int place, int w, int h) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER);
        boolean named = Prefs.on(this, Prefs.LABELS);
        int side = Math.min(w - ui.dp(16), h - ui.dp(named ? 34 : 14)), n = item.apps.size(), across = n > 4 || item.w > 2 ? 3 : 2, pad = Math.round(side * 0.075f);
        int step = (side - 2 * pad) / across, size = Math.min(ui.dp(ICON), Math.round(step * 0.80f)), room = across * across, down = n < 3 ? step / 2 : 0;  // two stand in its middle
        FrameLayout box = new FrameLayout(this);
        ui.pane(box, 30);
        touch(box, box, item, page, place, -1);
        for (int i = 0; i < Math.min(room, n); i++) {
            boolean rest = i == room - 1 && n > room;
            View icon = rest ? icon(new Store.Item("", item.apps.subList(i, n)), size) : icon(new Store.Item(item.apps.get(i)), size);
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(size, size);
            at.leftMargin = pad + i % across * step + (step - size) / 2;
            at.topMargin = pad + down + i / across * step + (step - size) / 2;
            box.addView(icon, at);
            App app = item.apps.get(i);
            icon.setContentDescription(rest ? item.name : app.name);
            ui.press(icon);
            icon.setOnClickListener(v -> {
                if (rest) openFolder(item);
                else open(app, icon);
            });
            icon.setOnLongClickListener(v -> box.performLongClick());
        }
        cell.addView(box, Ui.at(side, side));
        if (named) {
            TextView name = ui.text(item.name, 12, ui.t.over);
            name.setGravity(Gravity.CENTER);
            name.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), 0);
            if (ui.t.over == 0xFFFFFFFF) name.setShadowLayer(ui.dp(2), 0, ui.dp(1), 0x66000000);
            cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
        }
        return cell;
    }

    private View cell(Store.Item item, int page, int place, int h) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER);
        int size = Math.min(Math.min(ui.dp(ICON), h - ui.dp(26)), (pager.getWidth() - 2 * ui.dp(10)) / store.columns - ui.dp(6));
        View icon = icon(item, size);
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
            else open(item.apps.get(0), icon);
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
    private View icon(Store.Item item, int size) {
        return icon(item, size, dots);
    }

    private View icon(Store.Item item, int size, Map<TextView, String> dots) {
        FrameLayout f = new FrameLayout(this);
        StringBuilder in = new StringBuilder(" ");
        for (App a : item.apps) in.append(a.pkg()).append(' ');
        if (item.folder()) {
            FrameLayout box = new FrameLayout(this);
            ui.pane(box, 19);
            int n = item.apps.size(), across = n > 4 ? 3 : 2;
            int small = Math.round(size * (across == 3 ? 0.225f : 0.345f)), gap = Math.round(size * (across == 3 ? 0.055f : 0.07f)), from = (size - across * small - (across - 1) * gap) / 2;
            for (int i = 0; i < Math.min(across * across, n); i++) {
                ImageView v = new ImageView(this);
                v.setImageDrawable(item.apps.get(i).icon.getConstantState().newDrawable(getResources()));
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(small, small);
                at.leftMargin = n == 1 ? (size - small) / 2 : from + i % across * (small + gap);
                at.topMargin = n < 3 ? (size - small) / 2 : from + i / across * (small + gap);
                box.addView(v, at);
            }
            f.addView(box, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        } else {
            ImageView v = new ImageView(this);
            v.setImageDrawable(item.apps.get(0).icon.getConstantState().newDrawable(getResources()));
            f.addView(v, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        }
        TextView dot = badge(ui);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.WRAP, ui.dp(20), Gravity.TOP | Gravity.END);
        at.topMargin = at.rightMargin = 0;
        f.setClipChildren(false);
        f.addView(dot, at);
        dots.put(dot, in.toString());
        return f;
    }

    /** The number of new things on an icon's corner. */
    static TextView badge(Ui ui) {
        TextView v = ui.text("", 11, 0xFFFFFFFF);
        v.setTypeface(ui.bold);
        v.setGravity(Gravity.CENTER);
        v.setMinWidth(ui.dp(20));
        v.setPadding(ui.dp(5), 0, ui.dp(5), 0);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFFFF7468, 0xFFEE3B3B});
        d.setCornerRadius(ui.dp(10));
        d.setStroke(ui.dp(1), 0x66FFFFFF);
        v.setBackground(d);
        v.setVisibility(View.GONE);
        return v;
    }

    static void number(TextView v, int n) {
        v.setText(n > 99 ? "99+" : String.valueOf(n));
        v.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    }

    private void showDots() {
        Map<String, Integer> now = Notes.counts();
        for (Map.Entry<TextView, String> e : dots.entrySet()) {
            int n = 0;
            for (Map.Entry<String, Integer> p : now.entrySet()) if (e.getValue().contains(" " + p.getKey() + " ")) n += p.getValue();
            number(e.getKey(), n);
        }
        drawer.count(now);
    }

    private void marks(float at) {
        marks.set(pager.count(), at);
        if (editing) heads();
        marks.setContentDescription(getString(R.string.page, Math.round(at), pager.count() - 1));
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
            search.start(text, web);
            web = false;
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

        private boolean on(View v, float x, float y) {
            int[] a = new int[2], b = new int[2];
            v.getLocationInWindow(a);
            getLocationInWindow(b);
            float in = x + b[0] - a[0], down = y + b[1] - a[1];
            return in >= 0 && down >= 0 && in < v.getWidth() * v.getScaleX() && down < v.getHeight() * v.getScaleY();
        }

        private boolean scrolls(View v, float x, float y, int way) {
            int[] a = new int[2], b = new int[2];
            v.getLocationInWindow(a);
            getLocationInWindow(b);
            float in = x + b[0] - a[0], down = y + b[1] - a[1];
            if (v.getVisibility() != VISIBLE || in < 0 || down < 0 || in >= v.getWidth() || down >= v.getHeight()) return false;
            if (v != pager && v.canScrollVertically(way)) return true;
            if (!(v instanceof android.view.ViewGroup)) return false;
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (scrolls(g.getChildAt(i), x, y, way)) return true;
            return false;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                pulling = false;
                return false;
            }
            // Standing back, a tap on a page brings it to the front again, whatever is on it.
            if (editing && e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - downX, e.getY() - downY) < slop && on(pager, downX, downY)) {
                if (pager.page > store.pages.size()) plus();
                else edit(false);
                return true;
            }
            if (e.getActionMasked() != MotionEvent.ACTION_MOVE || editing || searching || carried != null || frame != null || folder.getVisibility() == VISIBLE) return false;
            float dx = Math.abs(e.getX() - downX), dy = e.getY() - downY;
            if (Math.abs(dy) < slop || Math.abs(dy) < 1.3f * dx) return false;
            if (open == 0 && scrolls(pager, downX, downY, dy > 0 ? -1 : 1)) return false;  // a widget's own list
            if (open > 0 ? dy > 0 && drawer.atTop() : pager.page > 0) {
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
            if (editing && e.getActionMasked() == MotionEvent.ACTION_UP) edit(false);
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
        name.setHint(R.string.folder_name);
        name.setHintTextColor(ui.t.faint);
        name.setOnFocusChangeListener((v, on) -> {
            String s = name.getText().toString().trim();
            if (on || s.isEmpty() || s.equals(item.name)) return;
            item.name = s;
            if (drawer.shelf != null && drawer.shelf.has(item)) {
                drawer.shelf.name(item, s);
                drawer.again();
                return;
            }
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
                View icon = icon(new Store.Item(app), ui.dp(ICON));
                cell.addView(icon, Ui.at(ui.dp(ICON), ui.dp(ICON)));
                TextView t = ui.text(app.name, 12, ui.t.ink);
                t.setGravity(Gravity.CENTER);
                t.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), 0);
                cell.addView(t, Ui.at(Ui.FULL, Ui.WRAP));
                ui.press(cell);
                cell.setOnClickListener(v -> open(app, icon));
                cell.setOnLongClickListener(v -> { menu(app, item, where(icon), null, false); return true; });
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
        if (item.name.isEmpty()) main.postDelayed(() -> {  // it has yet to be named
            if (!name.isAttachedToWindow()) return;
            name.requestFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(name, 0);
        }, 300);
        if (open > 0) drawer.getChildAt(0).setAlpha(0);
        else veil(1);
        showDots();
    }

    private void closeFolder() {
        folder.requestFocus();  // the name is kept as the field loses it
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(folder.getWindowToken(), 0);
        folder.setVisibility(View.GONE);
        folder.removeAllViews();
        drawer.getChildAt(0).setAlpha(1);
        veil(open);
    }

    // ---- carrying ----

    private void carry(Carried c, View icon) {
        icon.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        boolean large = c.item.large();
        int size = large ? Math.round(icon.getWidth() * 0.94f) : Math.round(ui.dp(ICON) * 1.15f), tall = large ? Math.round(icon.getHeight() * 0.94f) : size;
        Bitmap b = Bitmap.createBitmap(size, tall, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.scale(size / (float) Math.max(1, icon.getWidth()), tall / (float) Math.max(1, icon.getHeight()));
        try {
            icon.draw(canvas);
        } catch (RuntimeException e) {  // a widget with a picture that only the graphics chip can draw
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(ui.t.accent & 0xFFFFFF | 0x80000000);
            canvas.drawRoundRect(0, 0, icon.getWidth(), icon.getHeight(), ui.dp(26), ui.dp(26), p);
        }
        View.DragShadowBuilder shadow = new View.DragShadowBuilder() {
            @Override public void onProvideShadowMetrics(android.graphics.Point s, android.graphics.Point at) {
                s.set(size, tall);
                at.set(size / 2, large ? tall / 2 : size * 7 / 10);
            }
            @Override public void onDrawShadow(Canvas to) { to.drawBitmap(b, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG)); }
        };
        carried = c;
        c.at = where(icon);
        c.seen = b;
        edit(false);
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
            if (c.item.widget != 0) widgets.delete(c.item.widget);
            return;
        }
        if (over(dock, e)) {
            if (c.item.large()) return;
            int[] a = new int[2];
            dock.getLocationInWindow(a);
            if (c.dock < 0 && store.dock.size() >= Store.DOCK) {
                android.widget.Toast.makeText(this, R.string.dock_full, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            take(c);
            c.item.w = c.item.h = 1;
            int n = store.dock.size(), at = Math.max(0, Math.min(n, Math.round((e.getX() - a[0]) / dock.getWidth() * (n + 1) - 0.5f)));
            store.dock.add(at, c.item);
            return;
        }
        int page = pager.page - 1;
        if (page < 0 || !over(pager, e)) return;
        int[] a = new int[2], b = new int[2];
        pager.getLocationInWindow(a);
        stage.getLocationInWindow(b);
        int side = ui.dp(10), rows = store.rows;
        float x = e.getX() + b[0] - a[0] - side, y = e.getY() + b[1] - a[1];
        float w = (pager.getWidth() - 2f * side) / store.columns, h = pager.getHeight() / (float) rows;
        if (c.item.large() || c.item.wide()) {
            int left = Math.max(0, Math.min(store.columns - c.item.w, Math.round(x / w - c.item.w / 2f))), up = Math.max(0, Math.min(rows - c.item.h, Math.round(y / h - c.item.h / 2f)));
            if (page == c.page && up * store.columns + left == c.place) return;
            if (!store.lay(page, up * store.columns + left, c.item)) android.widget.Toast.makeText(this, R.string.no_room, android.widget.Toast.LENGTH_SHORT).show();
            else if (page != c.page) take(c);
            return;
        }
        int col = Math.max(0, Math.min(store.columns - 1, (int) (x / w))), line = Math.max(0, Math.min(rows - 1, (int) (y / h)));
        int place = line * store.columns + col;
        if (page == c.page && place == c.place) return;
        Store.Item on = store.covered(store.pages.get(page))[place];
        if (on != null && on.wide() && on != c.item && !c.item.folder()) {  // into it
            take(c);
            if (!on.apps.contains(c.item.apps.get(0))) on.apps.add(c.item.apps.get(0));
            return;
        }
        if (on != null && (on.large() || on.wide())) {  // beside it
            take(c);
            if (!store.near(page, place, c.item)) store.add(c.item);
            return;
        }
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

    /** Held and let go without being carried: what can be done with it, beside it. */
    private void held(Carried c) {
        if (!c.item.large() && !c.item.folder()) {
            menu(c.item.apps.get(0), null, c.at, c.seen, c.shelf != null);
            return;
        }
        Bubble b = new Bubble(ui, c.item.large() ? getString(R.string.widget) : c.item.name);
        if (c.item.large()) {
            b.act(R.drawable.ic_resize, R.string.resize, () -> {
                frame = new Frame(c.item, c.page, c.place);
                stage.addView(frame, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
            });
            b.act(R.drawable.ic_swap, R.string.b_change, () -> {
                int was = c.item.widget;
                widgets.choose(getString(R.string.widget_for, c.item.w, c.item.h), kind -> {
                    if (was != 0) widgets.delete(was);
                    filled(c.item, kind, 0);
                }, x -> widgets.add(x, id -> {
                    if (was != 0) widgets.delete(was);
                    filled(c.item, null, id);
                }));
            });
            b.act(R.drawable.ic_trash, R.string.b_remove, () -> {
                take(c);
                if (c.item.widget != 0) widgets.delete(c.item.widget);
                store.save();
                show();
            });
            b.act(R.drawable.ic_tune, R.string.edit_home, () -> edit(true));
        } else if (c.shelf != null) {
            b.act(R.drawable.ic_open, R.string.open, () -> openFolder(c.shelf));
            b.act(R.drawable.ic_plus, R.string.b_add, () -> {
                store.add(c.item);
                store.save();
                show();
            });
            b.act(R.drawable.ic_apps, R.string.b_ungroup, () -> {
                drawer.shelf.ungroup(c.shelf);
                drawer.again();
            });
        } else {
            b.act(R.drawable.ic_open, R.string.open, () -> openFolder(c.item));
            if (c.page >= 0) b.act(c.item.wide() ? R.drawable.ic_shrink : R.drawable.ic_resize, c.item.wide() ? R.string.b_shrink : R.string.b_enlarge, () -> enlarge(c));
            b.act(R.drawable.ic_apps, R.string.b_ungroup, () -> {
                take(c);
                for (App a : c.item.apps) store.add(new Store.Item(a));
                store.save();
                show();
            });
        }
        b.show(c.at, c.seen);
    }

    /** How the page was before a folder was made large, by the folder. */
    private final Map<Store.Item, Store.Item[]> before = new java.util.IdentityHashMap<>();

    /** A folder over two by two places, or in one again. */
    private void enlarge(Carried c) {
        Store.Item item = c.item;
        Store.Item[] at = store.pages.get(c.page);
        if (item.wide()) {
            item.w = item.h = 1;
            // What had to make room goes back, where that is still free.
            Store.Item[] was = before.remove(item);
            for (int k = 0; was != null && was.length == at.length && k < was.length; k++) {
                if (was[k] == null || was[k].large() || was[k].wide() || was[k] != item && at[k] != null) continue;
                for (Store.Item[] page : store.pages) for (int i = 0; i < page.length; i++) if (page[i] == was[k] && (page != at || i != k) && at[k] == null) {
                    page[i] = null;
                    at[k] = was[k];
                }
            }
        } else {
            before.put(item, at.clone());
            item.w = item.h = 2;
            int k = Math.min(c.place / store.columns, store.rows - 2) * store.columns + Math.min(c.place % store.columns, store.columns - 2);
            if (!store.lay(c.page, k, item)) {
                at[c.place] = null;
                if (!store.near(c.page, c.place, item)) {
                    item.w = item.h = 1;
                    at[c.place] = item;
                    android.widget.Toast.makeText(this, R.string.no_room, android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        }
        store.save();
        show();
    }

    /** Where something shows on the screen, however its parents are drawn. */
    private static Rect where(View v) {
        int[] xy = new int[2];
        v.getLocationOnScreen(xy);
        float s = v.getScaleX();
        for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) s *= ((View) p).getScaleX();
        return new Rect(xy[0], xy[1], xy[0] + Math.round(v.getWidth() * s), xy[1] + Math.round(v.getHeight() * s));
    }

    // ---- the pages, standing back ----

    /** What shows over and under the pages while they stand back. */
    private void tools() {
        tools = ui.row();
        tools.setGravity(Gravity.CENTER);
        tools.setVisibility(View.GONE);
        tool(R.drawable.ic_picture, R.string.tool_wallpaper, () -> startActivity(new Intent(this, SettingsActivity.class).putExtra("to", "wallpaper")));
        tool(R.drawable.ic_brush, R.string.tool_themes, () -> startActivity(new Intent(this, SettingsActivity.class)));
        tool(R.drawable.ic_widget, R.string.tool_widgets, this::addWidget);
        tool(R.drawable.ic_gear, R.string.tool_settings, () -> startActivity(new Intent(this, SettingsActivity.class).putExtra("to", "home")));
        tools.getChildAt(3).setContentDescription(getString(R.string.customize));
        stage.addView(tools, new FrameLayout.LayoutParams(Ui.FULL, ui.dp(92), Gravity.BOTTOM));
        heads = ui.row();
        heads.setPadding(ui.dp(56), 0, ui.dp(56), 0);
        heads.setVisibility(View.GONE);
        first = ui.icon(R.drawable.ic_home, ui.t.over, 11);
        first.setContentDescription(getString(R.string.page_first));
        first.setOnClickListener(v -> {
            int p = pager.page - 1;
            if (p <= 0) return;
            store.pages.add(0, store.pages.remove(p));
            turned(0);
        });
        bin = ui.icon(R.drawable.ic_trash, ui.t.over, 12);
        bin.setContentDescription(getString(R.string.page_remove));
        bin.setOnClickListener(v -> away(pager.page - 1));
        ImageView all = ui.icon(R.drawable.ic_pages, ui.t.over, 12);
        all.setContentDescription(getString(R.string.pages));
        all.setOnClickListener(v -> {
            edit(false);
            pages();
        });
        for (View v : new View[] {first, all, bin}) {
            ui.press(v);
            if (heads.getChildCount() > 0) heads.addView(ui.space(0, 1, 1));
            heads.addView(v, Ui.at(ui.dp(50), ui.dp(50)));
        }
        stage.addView(heads, new FrameLayout.LayoutParams(Ui.FULL, ui.dp(60), Gravity.TOP));
    }

    private void tool(int icon, int name, Runnable go) {
        LinearLayout v = ui.column();
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(ui.icon(icon, ui.t.over, 0), Ui.at(ui.dp(27), ui.dp(27), 0, ui.dp(8), 0, ui.dp(11)));
        TextView t = ui.text(getString(name), 14, ui.t.over);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setGravity(Gravity.CENTER);
        v.addView(t, Ui.at(Ui.FULL, Ui.WRAP));
        ui.press(v);
        v.setOnClickListener(x -> {
            edit(false);
            go.run();
        });
        tools.addView(v, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
    }

    private float stand;  // how far the pages stand back

    /** After the last page: the place for one more. */
    private View plusPage() {
        FrameLayout f = new FrameLayout(this);
        f.setContentDescription(getString(R.string.page_plus));
        f.addView(ui.icon(R.drawable.ic_plus, ui.t.over, 0), new FrameLayout.LayoutParams(ui.dp(52), ui.dp(52), Gravity.CENTER));
        return f;
    }

    private void plus() {
        store.pages.add(new Store.Item[store.places(0)]);
        turned(store.pages.size() - 1);
    }

    private void edit(boolean on) {
        if (on == editing) return;
        editing = on;
        if (on) {
            ((FrameLayout.LayoutParams) tools.getLayoutParams()).bottomMargin = bars.bottom + ui.dp(8);
            ((FrameLayout.LayoutParams) heads.getLayoutParams()).topMargin = bars.top + ui.dp(6);
            // The next page looks in from the side.
            ((android.view.ViewGroup) home).setClipChildren(false);
            pager.setClipChildren(false);
            ((android.view.ViewGroup) pager.getChildAt(0)).setClipChildren(false);
            pager.add(plusPage());
            dress();
        } else if (pager.count() > store.pages.size() + 1) {
            pager.removeLast();
        }
        marks.plus = on;
        marks(marks.at());
        android.view.animation.Interpolator soft = new DecelerateInterpolator(2);
        ValueAnimator move = ValueAnimator.ofFloat(stand, on ? 1 : 0);
        move.setDuration(300);
        move.setInterpolator(soft);
        move.addUpdateListener(x -> {
            if (editing != on) return;  // it was turned round meanwhile
            stand = (float) x.getAnimatedValue();
            pager.setScaleX(1 - 0.193f * stand);
            pager.setScaleY(1 - 0.193f * stand);
            pager.setTranslationY(ui.dp(10) * stand);
            pager.back(stand);
            if (stand > 0 || on) return;
            ((android.view.ViewGroup) home).setClipChildren(true);
            pager.setClipChildren(true);
            ((android.view.ViewGroup) pager.getChildAt(0)).setClipChildren(true);
            for (int i = 1; i < pager.count(); i++) pager.view(i).setBackground(null);
        });
        move.start();
        dock.animate().alpha(on ? 0 : store.dock.isEmpty() ? 0.4f : 1).translationY(on ? ui.dp(50) : 0).setDuration(240).setInterpolator(soft).withEndAction(() -> dock.setVisibility(editing ? View.INVISIBLE : View.VISIBLE)).start();
        if (!on) dock.setVisibility(View.VISIBLE);
        for (View v : new View[] {tools, heads}) {
            v.animate().cancel();
            if (on) {
                v.setVisibility(View.VISIBLE);
                v.setAlpha(0);
                v.setTranslationY(v == tools ? ui.dp(40) : -ui.dp(30));
                v.animate().alpha(1).translationY(0).setDuration(300).setInterpolator(soft).withEndAction(null).start();
            } else {
                v.setVisibility(View.GONE);
            }
        }
    }

    /** Each page on a glass of its own while they stand back. */
    private void dress() {
        for (int i = 1; i < pager.count(); i++) {
            View v = pager.view(i);
            ui.clear(v, 42);
            v.setClipToOutline(false);
            android.graphics.drawable.GradientDrawable shade = new android.graphics.drawable.GradientDrawable();
            shade.setColor(ui.t.light ? 0x40FFFFFF : 0x6B05080F);
            shade.setCornerRadius(ui.dp(42));
            // Larger than the page, so that nothing comes near its edge.
            v.setBackground(new android.graphics.drawable.InsetDrawable(new LayerDrawable(new Drawable[] {shade, v.getBackground()}), -ui.dp(12), -ui.dp(44), -ui.dp(12), -ui.dp(40)));
            v.setPadding(0, 0, 0, 0);
        }
        heads();
    }

    private void heads() {
        int p = Math.round(marks.at()) - 1;
        boolean one = p >= 0 && p < store.pages.size();
        first.setAlpha(!one ? 0f : p == 0 ? 1f : 0.45f);
        first.setEnabled(one);
        bin.setAlpha(one && store.pages.size() > 1 ? 1f : 0f);
        bin.setEnabled(one && store.pages.size() > 1);
    }

    private void away(int page) {
        if (page < 0 || store.pages.size() < 2) return;
        ui.menu(getString(R.string.page_remove_sure), new CharSequence[] {getString(R.string.page_remove), getString(R.string.cancel)}, i -> {
            if (i != 0) return;
            for (Store.Item it : store.pages.remove(page)) if (it != null && it.widget != 0) widgets.delete(it.widget);
            turned(Math.min(page, store.pages.size() - 1));
        });
    }

    /** All apps but the ones the user has hidden. */
    private List<App> seen() {
        Set<String> gone = Prefs.hidden(this);
        List<App> out = new ArrayList<>();
        for (App a : apps) if (!gone.contains(a.id())) out.add(a);
        return out;
    }

    private void menu(App app, Store.Item in, Rect at, Bitmap seen, boolean listed) {
        Bubble b = new Bubble(ui, app.name);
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
        for (ShortcutInfo s : shortcuts) {
            Drawable own = null;
            try {
                own = launcher.getShortcutIconDrawable(s, getResources().getDisplayMetrics().densityDpi);
            } catch (RuntimeException e) {
                // It goes without one.
            }
            b.row(own, s.getShortLabel() == null ? s.getId() : s.getShortLabel(), () -> {
                try {
                    launcher.startShortcut(s, null, null);
                } catch (RuntimeException e) {
                    ui.failed();
                }
            });
        }
        if (in != null && drawer.shelf != null && drawer.shelf.has(in)) {
            b.act(R.drawable.ic_minus, R.string.b_out, () -> {
                closeFolder();
                drawer.shelf.out(app, in);
                drawer.again();
            });
        } else if (in != null) {
            b.act(R.drawable.ic_minus, R.string.b_out, () -> {
                in.apps.remove(app);
                store.add(new Store.Item(app));
                closeFolder();
                store.save();
                show();
            });
        } else if (!store.has(app)) {
            b.act(R.drawable.ic_plus, R.string.b_add, () -> {
                store.add(new Store.Item(app));
                store.save();
                show();
            });
        } else {
            b.act(R.drawable.ic_minus, R.string.b_remove, () -> {
                for (Store.Item[] page : store.pages) for (int i = 0; i < page.length; i++) if (page[i] != null && page[i].apps.remove(app) && page[i].apps.isEmpty()) page[i] = null;
                store.dock.removeIf(i -> i.apps.remove(app) && i.apps.isEmpty());
                store.save();
                show();
            });
        }
        if (listed && !Prefs.on(this, Prefs.LIST)) b.act(R.drawable.ic_open, R.string.b_folder, () -> {
            List<Store.Item> there = drawer.shelf.folders();
            CharSequence[] names = new CharSequence[there.size() + 1];
            names[0] = getString(R.string.folder_new);
            for (int i = 0; i < there.size(); i++) names[i + 1] = there.get(i).name.isEmpty() ? there.get(i).apps.get(0).name + "\u2026" : there.get(i).name;
            ui.menu(getString(R.string.b_folder), names, i -> {
                Store.Item into = drawer.shelf.together(app, i == 0 ? null : there.get(i - 1));
                android.util.Log.i("NewUI", "folder in the list: " + (into == null ? "not made" : into.apps.size() + " in it"));
                drawer.again();
                if (i > 0 || into == null) return;
                for (Store.Item f : drawer.shelf.folders()) if (f.apps.get(0).id().equals(app.id())) {  // to be named
                    openFolder(f);
                    break;
                }
            });
        });
        Uri pkg = Uri.fromParts("package", app.pkg(), null);
        b.act(R.drawable.ic_info, R.string.app_info, () -> ui.go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)));
        b.act(R.drawable.ic_trash, R.string.b_uninstall, () -> ui.go(new Intent(Intent.ACTION_DELETE, pkg)));
        b.act(R.drawable.ic_hide, R.string.b_hide, () -> {
            Prefs.hide(this, app.id(), true);
            for (Store.Item[] page : store.pages) for (int i = 0; i < page.length; i++) if (page[i] != null && page[i].apps.remove(app) && page[i].apps.isEmpty()) page[i] = null;
            store.dock.removeIf(i -> i.apps.remove(app) && i.apps.isEmpty());
            if (in != null) closeFolder();
            store.save();
            drawer.show(seen());
            show();
            android.widget.Toast.makeText(this, R.string.hidden_how, android.widget.Toast.LENGTH_LONG).show();
        });
        b.show(at, seen != null ? seen : Icons.bitmap(app.icon, at.width()));
    }

    private void copy() {
        startActivity(new Intent(this, ImportActivity.class).putExtra("page", Math.max(0, pager.page - 1)));
    }

    /** What can be done with the page that shows; the others stay as they are. */
    private void pages() {
        int page = Math.max(0, Math.min(store.pages.size() - 1, pager.page - 1));
        List<CharSequence> names = new ArrayList<>();
        List<Runnable> does = new ArrayList<>();
        names.add(getString(R.string.page_new));
        does.add(() -> {
            store.pages.add(page + 1, new Store.Item[store.places(0)]);
            turned(page + 1);
        });
        names.add(getString(R.string.page_twin));
        does.add(() -> {
            store.pages.add(page + 1, store.twin(store.pages.get(page), id -> {
                android.appwidget.AppWidgetProviderInfo i = widgets.info(id);
                return i == null ? null : i.provider.flattenToString();
            }));
            bring();
            turned(page + 1);
        });
        names.add(getString(R.string.page_copy));
        does.add(this::copy);
        if (page > 0) {
            names.add(getString(R.string.page_first));
            does.add(() -> {
                store.pages.add(0, store.pages.remove(page));
                turned(0);
            });
        }
        if (store.pages.size() > 1) {
            names.add(getString(R.string.page_remove));
            does.add(() -> away(page));
        }
        ui.menu(getString(R.string.pages_of, page + 1, store.pages.size()), names.toArray(new CharSequence[0]), i -> does.get(i).run());
    }

    private void turned(int page) {
        boolean bare = Store.empty(store.pages.get(page));
        if (!bare) store.save();  // which lets an empty last page go
        show();
        pager.page = Math.min(page, store.pages.size() - 1) + 1;
        pager.stay();
    }
}
