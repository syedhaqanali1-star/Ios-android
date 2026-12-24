// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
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
    private static final String PREFS = "home", CLEAR = "clear-icons", DRESSED = "own-wallpaper-set";
    private volatile boolean clear;  // icons as clear glass

    private static final class App {
        final String name, key;
        final Drawable icon;
        final ComponentName component;  // null: a tile of DuoShell's own

        App(String name, Drawable icon, ComponentName component) {
            this.name = name;
            this.key = name.toLowerCase(Locale.getDefault());
            this.icon = icon;
            this.component = component;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>();
    private App options;
    private Typeface face;
    private LauncherApps launcher;
    private EditText search;
    private TextView makeDefault, dots;
    private LinearLayout dock, searchBar;
    private Pages pages;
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
        clear = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(CLEAR, false);
        widgets = new Widgets(this, face);
        options = new App(getString(R.string.home_options), tile(getDrawable(R.drawable.ic_home_options)), null);
        setContentView(build());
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
            ownWallpaper();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        inFront = true;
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
                    found.add(new App(String.valueOf(info.getLabel()), tile(info), info.getComponentName()));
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
        dock.setVisibility(used.isEmpty() ? View.GONE : View.VISIBLE);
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
        String[] names = {
            getString(clear ? R.string.home_colour : R.string.home_clear),
            getString(R.string.home_wallpaper),
            getString(R.string.home_own_wallpaper),
            getString(R.string.lock_title),
            getString(R.string.home_change),
        };
        Glass.menu(this, getString(R.string.home_options), names, face, (d, i) -> {
            if (i == 0) clear(!clear);
            else if (i == 1) open(new Intent(Intent.ACTION_SET_WALLPAPER));
            else if (i == 2) ownWallpaper();
            else if (i == 3) lockOptions();
            else open(new Intent(Settings.ACTION_HOME_SETTINGS));
        });
    }

    private void lockOptions() {
        boolean on = LockWatch.on(this), say = LockWatch.prefs(this).getBoolean(LockWatch.TEXT, false);
        String[] names = {
            getString(on ? R.string.lock_off : R.string.lock_on),
            getString(Notes.allowed(this) ? R.string.lock_notes_off : R.string.lock_notes_on),
            getString(say ? R.string.lock_text_off : R.string.lock_text_on),
        };
        Glass.menu(this, getString(R.string.lock_title), names, face, (d, i) -> {
            if (i == 0) LockWatch.prefs(this).edit().putBoolean(LockWatch.LOCK, !on).apply();
            else if (i == 1) open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            else LockWatch.prefs(this).edit().putBoolean(LockWatch.TEXT, !say).apply();
        });
    }

    private void clear(boolean on) {
        clear = on;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(CLEAR, on).apply();
        options = new App(getString(R.string.home_options), tile(getDrawable(R.drawable.ic_home_options)), null);
        main.removeCallbacks(read);
        read();
    }

    /** DuoShell's own picture, for the home screen only: the lock screen keeps the user's. */
    private void ownWallpaper() {
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        new Thread(() -> {
            boolean done = true;
            try {
                android.app.WallpaperManager.getInstance(this).setBitmap(Backdrop.draw(Math.min(w, h), Math.max(w, h)),
                        null, true, android.app.WallpaperManager.FLAG_SYSTEM);
            } catch (java.io.IOException | RuntimeException e) {
                done = false;
            }
            if (!done) main.post(this::failed);
        }, "wallpaper").start();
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
        return clear ? glassTile(own, dp(ICON)) : colourTile(this, own, dp(ICON));
    }

    static Drawable colourTile(Context context, Drawable own, int size) {
        Bitmap picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(picture);
        if (own instanceof AdaptiveIconDrawable) {
            // The layers reach past the visible part by a quarter of it on every side.
            AdaptiveIconDrawable layers = (AdaptiveIconDrawable) own;
            int past = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
            c.drawColor(Color.WHITE);
            for (Drawable layer : new Drawable[] {layers.getBackground(), layers.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(-past, -past, size + past, size + past);
                layer.draw(c);
            }
        } else if (own != null) {
            Shape.old(c, own, size);
        }
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        RectF all = new RectF(0, 0, size, size);
        android.graphics.Path shape = Shape.tile(all);
        Canvas o = new Canvas(out);
        o.drawPath(shape, paint);
        Glass.rim(o, all, shape, Math.max(1, size / 60f), 170);
        return new BitmapDrawable(context.getResources(), out);
    }

    /** The same tile as clear glass: the icon's one-colour picture where the app has one, else its picture in greys. */
    private Drawable glassTile(Drawable own, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        RectF all = new RectF(0, 0, size, size);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, 0, size, 0x66FFFFFF, 0x33FFFFFF, Shader.TileMode.CLAMP));
        android.graphics.Path shape = Shape.tile(all);
        c.drawPath(shape, p);
        c.save();
        c.clipPath(shape);
        Drawable mark = null;
        int past = 0;
        if (own instanceof AdaptiveIconDrawable) {
            past = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
            if (android.os.Build.VERSION.SDK_INT >= 33) mark = ((AdaptiveIconDrawable) own).getMonochrome();
        }
        if (mark != null) {
            mark = mark.mutate();
            mark.setTint(Color.WHITE);
            mark.setBounds(-past, -past, size + past, size + past);
            mark.draw(c);
        } else if (own != null) {
            android.graphics.ColorMatrix grey = new android.graphics.ColorMatrix();
            grey.setSaturation(0);
            Paint soft = new Paint();
            soft.setColorFilter(new android.graphics.ColorMatrixColorFilter(grey));
            soft.setAlpha(225);
            c.saveLayer(all, soft);
            Drawable[] layers = own instanceof AdaptiveIconDrawable
                    ? new Drawable[] {((AdaptiveIconDrawable) own).getForeground()}  // the glass is its background
                    : new Drawable[] {own};
            int in = own instanceof AdaptiveIconDrawable ? -past : size / 9;
            for (Drawable layer : layers) {
                if (layer == null) continue;
                layer.setBounds(in, in, size - in, size - in);
                layer.draw(c);
            }
            c.restore();
        }
        c.restore();
        Glass.rim(c, all, shape, dp(1), 215);
        return new BitmapDrawable(getResources(), out);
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
        Glass.pane(this, makeDefault, dp(22));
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
        Glass.pane(this, search, dp(14));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (searching) showPages(); }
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

        dots = text(13);
        dots.setGravity(Gravity.CENTER);
        glassSearch = getDrawable(R.drawable.ic_search);
        glassSearch.setBounds(0, 0, dp(13), dp(13));
        dots.setCompoundDrawablePadding(dp(6));
        Glass.pane(this, dots, dp(16));
        dots.setPadding(dp(16), 0, dp(16), 0);
        dots.setOnClickListener(v -> searching(true));
        at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        at.gravity = Gravity.CENTER_HORIZONTAL;
        at.setMargins(0, dp(6), 0, dp(14));
        root.addView(dots, at);

        dock = new LinearLayout(this);
        Glass.pane(this, dock, dp(32));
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
        dots.setVisibility(on ? View.GONE : View.VISIBLE);
        InputMethodManager keys = getSystemService(InputMethodManager.class);
        if (on) {
            search.requestFocus();
            keys.showSoftInput(search, 0);
        } else {
            search.setText("");
            keys.hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.clearFocus();
        }
        showPages();
    }

    /** Lays the apps out in pages of as many rows as there is room for. */
    private void showPages() {
        if (pages.getWidth() == 0 || pages.getHeight() == 0) return;  // its size brings it here again
        List<App> all = new ArrayList<>();
        String wanted = searching ? search.getText().toString().trim().toLowerCase(Locale.getDefault()) : "";
        if (!searching) all.add(options);
        for (App app : apps) if (app.key.contains(wanted)) all.add(app);
        int columns = pages.getWidth() > pages.getHeight() * 5 / 4 ? 7 : 4;
        int rows = Math.max(1, Math.min(6, pages.getHeight() / dp(ICON + 32))), each = columns * rows;
        // Two glass cards take the place of the first page's first two rows.
        int head = !searching && columns == 4 && rows >= 4 ? 2 * columns : 0;
        int side = dp(12), width = (pages.getWidth() - 2 * side) / columns, height = pages.getHeight() / rows;
        LinearLayout strip = new LinearLayout(this);
        int count = Math.max(1, (head + all.size() + each - 1) / each);
        for (int p = 0; p < count; p++) {
            FrameLayout page = new FrameLayout(this);
            if (p == 0 && head > 0) {
                int card = Math.min(2 * width - dp(22), 2 * height - dp(34));
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(columns * width, 2 * height);
                at.leftMargin = side;
                page.addView(widgets.build(card, v -> open(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)),
                        v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY))), at);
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
        pages.show(strip, count);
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
        private float downX;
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
            post(() -> scrollTo(page * getWidth(), 0));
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
                if (speed != null) speed.recycle();
                speed = VelocityTracker.obtain();
            }
            if (speed != null) speed.addMovement(e);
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
