// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's home screen: the phone's Android apps, in pages.
 *
 * This is the home screen alone: nothing to set up or download, and no iOS in it. The one
 * of the DuoShell that runs iOS is app/src/app/duoshell/run/HomeActivity.java.
 */
public final class HomeActivity extends Activity {
    /** The width of an app's tile, in dp. */
    private static final int ICON = 60;
    /** How often each app was opened from here, for the library's suggestions. */
    private static final String USES = "uses";
    private static final String DRESSED = "own-picture-set";
    private String style, look;  // what this screen was built with
    private int tint;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>();
    private App options;
    private Typeface face;
    private LauncherApps launcher;
    private EditText search;
    private TextView makeDefault, dots;
    private LinearLayout dock, searchBar;
    private Pages pages;
    private Library library;
    private ScrollView results;
    private Bitmap soft;  // the picture behind, out of focus; null: the phone's wallpaper is
    private Widgets widgets;
    private Drawable glassSearch;
    private final Runnable restDots = this::showSearch;
    private boolean searching, inFront;
    private int loading;

    private final LauncherApps.Callback changes = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { load(); }
        @Override public void onPackageAdded(String p, UserHandle u) { load(); }
        @Override public void onPackageChanged(String p, UserHandle u) { load(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { load(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { load(); }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        launcher = getSystemService(LauncherApps.class);
        face = plain();
        look = Look.key(this);
        style = Look.style(this);
        tint = Look.tint(this);
        widgets = new Widgets(this, face);
        options = new App(getString(R.string.home_options), tile(getDrawable(R.drawable.ic_home_options)), null);
        setContentView(build());
        // Behind the bars too; the insets keep what is on it clear of them.
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (android.os.Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        launcher.registerCallback(changes, main);
        load();
    }

    @Override
    protected void onDestroy() {
        launcher.unregisterCallback(changes);
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Home, pressed here: the first page. Coming from an app, the page it was opened from stays.
        if (inFront) pages.turn(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        makeDefault.setVisibility(isDefaultHome() ? View.GONE : View.VISIBLE);
        if (searching) searching(false);
        // DuoShell's wallpaper comes with it, once; afterwards the user's choice stays.
        if (isDefaultHome() && !LockWatch.prefs(this).getBoolean(DRESSED, false)) {
            LockWatch.prefs(this).edit().putBoolean(DRESSED, true).apply();
            SettingsActivity.dress(this);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        inFront = true;
        if (!look.equals(Look.key(this))) {  // the settings changed it
            recreate();
        }
        widgets.start();
    }

    @Override
    protected void onStop() {
        inFront = false;
        widgets.stop();
        super.onStop();
    }

    /** There is nothing behind a home screen: back is the first page. */
    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (searching) searching(false);
        else if (!isDefaultHome()) finish();
        else pages.turn(0);
    }

    // ---- what Home does ----

    private boolean isDefaultHome() {
        return LockWatch.isDefaultHome(this);
    }

    private void open(Intent intent) {
        if (intent == null) {
            failed();
            return;
        }
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            failed();
        }
    }

    private void open(App app) {
        if (app == options) {
            options();
        } else {
            try {
                SharedPreferences uses = getSharedPreferences(USES, MODE_PRIVATE);
                String key = app.component.flattenToShortString();
                uses.edit().putInt(key, uses.getInt(key, 0) + 1).apply();
                launcher.startMainActivity(app.component, Process.myUserHandle(), null, null);
            } catch (ActivityNotFoundException | SecurityException | IllegalStateException e) {
                failed();
            }
        }
    }

    private void failed() {
        Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
    }

    // ---- the apps ----

    /** Reads the apps and their icons away from the main thread. */
    private void load() {
        // Updates of apps come in bursts: read once, when they are over.
        main.removeCallbacks(read);
        main.postDelayed(read, apps.isEmpty() ? 0 : 1500);
    }

    private final Runnable read = this::read;

    private void read() {
        final int turn = ++loading;
        new Thread(() -> {
            List<App> found = new ArrayList<>();
            try {
                for (LauncherActivityInfo info : launcher.getActivityList(null, Process.myUserHandle())) {
                    if (getPackageName().equals(info.getComponentName().getPackageName())) continue;
                    App app = new App(String.valueOf(info.getLabel()), tile(info), info.getComponentName());
                    app.installed = info.getFirstInstallTime();
                    app.group = App.group(info.getApplicationInfo(), app.name);
                    found.add(app);
                }
            } catch (SecurityException | IllegalStateException e) {
                android.util.Log.w("DuoShell", "apps unavailable", e);
            }
            java.text.Collator order = java.text.Collator.getInstance();
            found.sort((a, b) -> order.compare(a.name, b.name));
            main.post(() -> {
                if (turn != loading || isDestroyed()) return;
                apps.clear();
                apps.addAll(found);
                showPages();
                fillDock();
            });
        }, "home-apps").start();
    }

    /** Phone, messages, browser and camera: whichever apps the user has for them. */
    private void fillDock() {
        dock.removeAllViews();
        Intent[] kinds = {
            new Intent(Intent.ACTION_DIAL),
            new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        };
        List<App> used = new ArrayList<>();
        for (Intent kind : kinds) {
            ResolveInfo r = getPackageManager().resolveActivity(kind, PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || r.activityInfo == null) continue;
            App app = null;
            for (App a : apps) {
                if (!a.component.getPackageName().equals(r.activityInfo.packageName) || used.contains(a)) continue;
                if (app == null || a.component.getClassName().equals(r.activityInfo.name)) app = a;
            }
            if (app == null) continue;
            used.add(app);
            final App target = app;
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(app.icon);
            icon.setContentDescription(app.name);
            Glass.springs(icon);
            icon.setOnClickListener(v -> open(target));
            icon.setOnLongClickListener(v -> { menu(target); return true; });
            dock.addView(icon, new LinearLayout.LayoutParams(0, dp(ICON), 1));
        }
        dock.setVisibility(used.isEmpty() || searching ? View.GONE : View.VISIBLE);
    }

    /** A long press: the app's own shortcuts, its page in Android's settings, and its removal. */
    private void menu(App app) {
        if (app.component == null) {
            options();
            return;
        }
        String pkg = app.component.getPackageName();
        List<ShortcutInfo> shortcuts = new ArrayList<>();
        try {
            if (launcher.hasShortcutHostPermission()) {  // only as the default home app
                List<ShortcutInfo> found = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setPackage(pkg)
                        .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                                | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC), Process.myUserHandle());
                if (found != null) shortcuts.addAll(found);
            }
        } catch (IllegalStateException | SecurityException e) {
            shortcuts.clear();
        }
        List<CharSequence> names = new ArrayList<>();
        for (ShortcutInfo s : shortcuts) names.add(s.getShortLabel() == null ? s.getId() : s.getShortLabel());
        names.add(getString(R.string.home_app_info));
        names.add(getString(R.string.home_uninstall));
        Glass.menu(this, app.name, names.toArray(new CharSequence[0]), face, (d, i) -> {
            if (i == shortcuts.size()) {
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)));
            } else if (i > shortcuts.size()) {
                open(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)));
            } else {
                try {
                    launcher.startShortcut(shortcuts.get(i), null, null);
                } catch (ActivityNotFoundException | SecurityException | IllegalStateException e) {
                    failed();
                }
            }
        });
    }

    private void options() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    // ---- the tiles ----

    /** Android's own plain letters, whatever font the phone's maker lets the user put over them. */
    static Typeface plain() {
        for (String file : new String[] {"/system/fonts/Roboto-Regular.ttf", "/system/fonts/RobotoStatic-Regular.ttf"}) {
            if (!new java.io.File(file).canRead()) continue;
            try {
                return Typeface.createFromFile(file);
            } catch (RuntimeException e) {
                break;
            }
        }
        return Typeface.SANS_SERIF;
    }

    /**
     * An app's own icon on a rounded tile, all of one shape. Read from the app's resources, not
     * through the launcher service, which on some phones answers with the theme's icons.
     */
    private Drawable tile(LauncherActivityInfo info) {
        Drawable own = null;
        try {
            PackageManager pm = getPackageManager();
            int id = pm.getActivityInfo(info.getComponentName(), 0).getIconResource();
            Resources res = pm.getResourcesForApplication(info.getApplicationInfo());
            if (id != 0) own = res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
            // The service's icon will do.
        }
        return tile(own != null ? own : info.getIcon(0));
    }

    private Drawable tile(Drawable own) {
        return Tiles.make(this, own, dp(ICON), style, tint);
    }

    // ---- the picture ----

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(float size) {
        TextView v = new TextView(this);
        v.setTextSize(size);
        v.setTextColor(Color.WHITE);
        v.setTypeface(face);
        return v;
    }

    private static LinearLayout.LayoutParams wide(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
    }

    private View build() {
        FrameLayout all = new FrameLayout(this);
        DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        Bitmap picture = Look.backdrop(this, w, h, null);
        if (picture != null) {
            soft = Look.soft();
            getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), picture));
        }
        all.addView(buildPages());
        library = new Library(this, face, new Library.Host() {
            @Override public void open(App app) { HomeActivity.this.open(app); }
            @Override public void menu(App app) { HomeActivity.this.menu(app); }
            @Override public void search() { searching(true); }
            @Override public void drag(float dx, boolean end, float speed) { pages.drag(dx, end, speed); }
        });
        library.setVisibility(View.INVISIBLE);
        all.addView(library);
        return all;
    }

    private View buildPages() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(12), 0, dp(10));  // where the system keeps the bars' room itself
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), dp(12) + insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), dp(10) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.setFocusableInTouchMode(true);  // not the search field, which would open the keyboard

        makeDefault = text(15);
        makeDefault.setText(R.string.home_default);
        makeDefault.setGravity(Gravity.CENTER);
        Glass.frost(this, makeDefault, dp(22), soft);
        makeDefault.setOnClickListener(v -> open(new Intent(Settings.ACTION_HOME_SETTINGS)));
        LinearLayout.LayoutParams at = wide(dp(44));
        at.setMargins(dp(20), 0, dp(20), dp(8));
        root.addView(makeDefault, at);

        searchBar = new LinearLayout(this);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(this);
        search.setHint(R.string.home_search);
        search.setHintTextColor(0xCCFFFFFF);
        search.setTextColor(Color.WHITE);
        search.setTextSize(17);
        search.setTypeface(face);
        search.setSingleLine(true);
        search.setPadding(dp(16), 0, dp(16), 0);
        Glass.frost(this, search, dp(22), soft);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (searching) showResults(); }
        });
        searchBar.addView(search, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView cancel = text(16);
        cancel.setText(R.string.home_cancel);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(14), 0, 0, 0);
        cancel.setOnClickListener(v -> searching(false));
        searchBar.addView(cancel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        searchBar.setVisibility(View.GONE);
        at = wide(dp(44));
        at.setMargins(dp(20), 0, dp(20), dp(8));
        root.addView(searchBar, at);

        pages = new Pages(this);
        root.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        results = new ScrollView(this);
        results.setVerticalScrollBarEnabled(false);
        results.setVisibility(View.GONE);
        root.addView(results, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        dots = text(13);
        dots.setGravity(Gravity.CENTER);
        glassSearch = getDrawable(R.drawable.ic_search);
        glassSearch.setBounds(0, 0, dp(13), dp(13));
        dots.setCompoundDrawablePadding(dp(6));
        Glass.frost(this, dots, dp(16), soft);
        dots.setPadding(dp(16), 0, dp(16), 0);
        dots.setOnClickListener(v -> searching(true));
        at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        at.gravity = Gravity.CENTER_HORIZONTAL;
        at.setMargins(0, dp(6), 0, dp(14));
        root.addView(dots, at);

        dock = new LinearLayout(this);
        Glass.frost(this, dock, dp(32), soft);
        dock.setPadding(dp(8), dp(12), dp(8), dp(12));
        dock.setVisibility(View.GONE);
        at = wide(ViewGroup.LayoutParams.WRAP_CONTENT);
        at.setMargins(dp(12), 0, dp(12), 0);
        root.addView(dock, at);
        return root;
    }

    private void searching(boolean on) {
        searching = on;
        searchBar.setVisibility(on ? View.VISIBLE : View.GONE);
        // The results take the whole screen above the keyboard; the pages keep their layout meanwhile.
        dots.setVisibility(on ? View.GONE : View.VISIBLE);
        dock.setVisibility(on || dock.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        pages.setVisibility(on ? View.GONE : View.VISIBLE);
        results.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) library.setVisibility(View.INVISIBLE);
        InputMethodManager keys = getSystemService(InputMethodManager.class);
        if (on) {
            search.requestFocus();
            keys.showSoftInput(search, 0);
        } else {
            search.setText("");
            keys.hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.clearFocus();
        }
        if (on) showResults();
        else pages.post(() -> { showPages(); pages.place(); });
    }

    /** What the search finds, four to a row; before anything is typed, the apps opened most. */
    private void showResults() {
        String wanted = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<App> found = new ArrayList<>();
        if (wanted.isEmpty()) {
            SharedPreferences uses = getSharedPreferences(USES, MODE_PRIVATE);
            found.addAll(apps);
            found.sort((a, b) -> Integer.compare(uses.getInt(b.component.flattenToShortString(), 0), uses.getInt(a.component.flattenToShortString(), 0)));
            if (found.size() > 8) found = found.subList(0, 8);
        } else {
            for (App app : apps) if (app.key.startsWith(wanted)) found.add(app);
            for (App app : apps) if (!app.key.startsWith(wanted) && app.key.contains(wanted)) found.add(app);
        }
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(dp(12), dp(8), dp(12), dp(16));
        int columns = Math.max(4, getResources().getConfiguration().screenWidthDp / 100);
        for (int i = 0; i < found.size(); i += columns) {
            LinearLayout row = new LinearLayout(this);
            for (int k = i; k < i + columns; k++)
                row.addView(k < found.size() ? cell(found.get(k)) : new View(this), new LinearLayout.LayoutParams(0, dp(ICON + 34), 1));
            all.addView(row);
        }
        results.removeAllViews();
        results.addView(all);
    }

    /** Lays the apps out in pages of as many rows as there is room for. */
    private void showPages() {
        if (pages.getWidth() == 0 || pages.getHeight() == 0) return;  // its size brings it here again
        List<App> all = new ArrayList<>();
        all.add(options);
        all.addAll(apps);
        // By the way the phone is held, not by the room there is: a keyboard takes room too.
        int columns = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 7 : 4;
        int rows = Math.max(1, Math.min(6, pages.getHeight() / dp(ICON + 32))), each = columns * rows;
        // Two glass cards take the place of the first page's first two rows.
        int head = columns == 4 && rows >= 4 ? 2 * columns : 0;
        int side = dp(12), width = (pages.getWidth() - 2 * side) / columns, height = pages.getHeight() / rows;
        LinearLayout strip = new LinearLayout(this);
        int count = Math.max(1, (head + all.size() + each - 1) / each);
        for (int p = 0; p < count; p++) {
            FrameLayout page = new FrameLayout(this);
            if (p == 0 && head > 0) {
                int card = Math.min(2 * width - dp(22), 2 * height - dp(34));
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(columns * width, 2 * height);
                at.leftMargin = side;
                page.addView(widgets.build(card, Look.card(this, Look.LEFT), Look.card(this, Look.RIGHT), this::open), at);
            }
            for (int k = p == 0 ? head : 0; k < each && p * each + k - head < all.size(); k++) {
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height);
                at.leftMargin = side + k % columns * width;
                at.topMargin = k / columns * height;
                page.addView(cell(all.get(p * each + k - head)), at);
            }
            page.setOnLongClickListener(v -> { options(); return true; });
            strip.addView(page, new LinearLayout.LayoutParams(pages.getWidth(), pages.getHeight()));
        }
        // One page more, empty: the library slides over it.
        strip.addView(new View(this), new LinearLayout.LayoutParams(pages.getWidth(), pages.getHeight()));
        library.show(apps, getSharedPreferences(USES, MODE_PRIVATE), pages.getWidth());
        pages.show(strip, count + 1);
        showSearch();
    }

    /** The pill under the pages opens the search, and for a moment after a turn says which page this is. */
    private void showSearch() {
        dots.setText(R.string.home_search);
        dots.setCompoundDrawablesRelative(glassSearch, null, null, null);
    }

    private void showDots() {
        if (pages.count < 2) return;
        dots.setCompoundDrawablesRelative(null, null, null, null);
        main.removeCallbacks(restDots);
        main.postDelayed(restDots, 1400);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < pages.count; i++) {
            if (i > 0) s.append(' ');
            s.append(i == pages.page ? '\u25CF' : '\u25CB');
        }
        dots.setText(s);
        dots.setContentDescription(getString(R.string.home_page, pages.page + 1, pages.count)
                + ". " + getString(R.string.home_search));
    }

    private View cell(App app) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        cell.setPadding(0, dp(4), 0, 0);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(app.icon);
        cell.addView(icon, new LinearLayout.LayoutParams(dp(ICON), dp(ICON)));
        TextView name = text(12);
        name.setText(app.name);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(3), dp(5), dp(3), 0);
        name.setShadowLayer(dp(2), 0, dp(1), 0x80000000);
        cell.addView(name, wide(ViewGroup.LayoutParams.WRAP_CONTENT));
        Glass.springs(cell);
        cell.setOnClickListener(v -> open(app));
        cell.setOnLongClickListener(v -> { menu(app); return true; });
        return cell;
    }

    /** Pages side by side, which a swipe turns one at a time. */
    private final class Pages extends HorizontalScrollView {
        int page, count = 1;
        private float downX, downY;
        private VelocityTracker speed;

        Pages(Context c) {
            super(c);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setFillViewport(true);
        }

        void show(View strip, int pages) {
            removeAllViews();
            addView(strip);
            count = pages;
            page = Math.min(page, count - 1);
            post(() -> { scrollTo(page * getWidth(), 0); place(); });
        }

        /** The library moves with the last page, and the dock makes room for it. */
        void place() {
            if (searching || getWidth() == 0) return;
            float left = Math.max(0, (count - 1) * getWidth() - getScrollX()), shown = Math.min(1, left / getWidth());
            library.setTranslationX(left);
            library.setVisibility(shown < 1 ? View.VISIBLE : View.INVISIBLE);
            dock.setAlpha(shown);
            dots.setAlpha(shown);
        }

        /** The library, dragged back by `dx`. */
        void drag(float dx, boolean end, float speed) {
            if (!end) scrollTo(Math.round((count - 1) * getWidth() - dx), 0);
            else turn(dx > getWidth() / 3f || speed > dp(400) ? count - 2 : count - 1);
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldL, int oldT) {
            super.onScrollChanged(l, t, oldL, oldT);
            place();
        }

        void turn(int to) {
            page = Math.max(0, Math.min(count - 1, to));
            smoothScrollTo(page * getWidth(), 0);
            showDots();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            post(HomeActivity.this::showPages);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                if (speed != null) speed.recycle();
                speed = VelocityTracker.obtain();
            }
            if (speed != null) speed.addMovement(e);
            float down = e.getY() - downY;
            if (e.getActionMasked() == MotionEvent.ACTION_UP && down > dp(70) && Math.abs(e.getX() - downX) < down / 2) {
                // Pulled down: the controls on the right, the search elsewhere.
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(c);
                c.recycle();
                if (downX > getWidth() * 0.6f) Controls.show(HomeActivity.this, face, HomeActivity.this::open);
                else searching(true);
                return true;
            }
            return super.dispatchTouchEvent(e);
        }

        @Override
        public void fling(int velocity) { }  // a page at a time, below

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            boolean used = super.onTouchEvent(e);
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
                float moved = e.getX() - downX, v = 0;
                if (speed != null) {
                    speed.computeCurrentVelocity(1000);
                    v = speed.getXVelocity();
                }
                boolean far = Math.abs(moved) > getWidth() / 3f || Math.abs(v) > dp(400) && Math.abs(moved) > dp(24);
                turn(what == MotionEvent.ACTION_UP && far ? page + (moved < 0 ? 1 : -1) : page);
            }
            return used;
        }
    }
}
