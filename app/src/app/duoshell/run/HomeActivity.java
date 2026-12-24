// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.run;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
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
 * The phone's home screen: iOS a tap away, and the phone's Android apps in pages.
 *
 * The Home button opens iOS, and from iOS it comes here, so both are always one press away.
 * After the phone starts, the first Home opens iOS by itself. Nothing else does: a home app
 * that is started again because its process ended (a crash, or Shut down in the settings)
 * shows this screen, so a failing boot can never keep the user out of the phone.
 */
public final class HomeActivity extends Activity {
    private static final String PREFS = "home", APPS_FIRST = "apps-first", BOOT = "boot-count";
    /** iOS left this shortly before Home arrived here: the press was made in iOS. */
    private static final long FROM_IOS_MS = 1500;
    /** The width of an app's tile, in dp. */
    private static final int ICON = 60;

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
    private App ios, options;
    private Typeface face;
    private LauncherApps launcher;
    private EditText search;
    private TextView makeDefault, dots;
    private LinearLayout dock, searchBar;
    private Pages pages;
    private boolean homePressed, searching;
    private int loading;

    private final LauncherApps.Callback changes = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { load(); }
        @Override public void onPackageAdded(String p, UserHandle u) { load(); }
        @Override public void onPackageChanged(String p, UserHandle u) { load(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { load(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { load(); }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base, AppLanguage.saved(base)));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        launcher = getSystemService(LauncherApps.class);
        face = plain();
        ios = new App(getString(R.string.home_ios), tile(getDrawable(R.mipmap.ic_launcher)), null);
        options = new App(getString(R.string.home_options), tile(getDrawable(R.drawable.ic_home_options)), null);
        setContentView(build());
        launcher.registerCallback(changes, main);
        load();
        homePressed = isHome(getIntent()) && firstSinceBoot() && !appsFirst();
    }

    @Override
    protected void onDestroy() {
        launcher.unregisterCallback(changes);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (isHome(intent)) homePressed = !appsFirst();
    }

    @Override
    protected void onResume() {
        super.onResume();
        makeDefault.setVisibility(isDefaultHome() ? View.GONE : View.VISIBLE);
        boolean open = homePressed && !Setup.needed(this)
                && SystemClock.elapsedRealtime() - MainActivity.leftAt > FROM_IOS_MS;
        homePressed = false;
        if (searching) searching(false);
        if (open) openIos();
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

    private static boolean isHome(Intent intent) {
        return intent != null && intent.hasCategory(Intent.CATEGORY_HOME);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private boolean appsFirst() {
        return prefs().getBoolean(APPS_FIRST, false);
    }

    /** Whether this is the first time the home screen is made since the phone started. */
    private boolean firstSinceBoot() {
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        if (boot < 0 || prefs().getInt(BOOT, -1) == boot) return false;
        // Written before iOS starts, whatever happens to it.
        return prefs().edit().putInt(BOOT, boot).commit();
    }

    private boolean isDefaultHome() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void openIos() {
        // As the app's own icon would: its task comes to the front if it is there.
        open(getPackageManager().getLaunchIntentForPackage(getPackageName()));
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
        if (app == ios) {
            openIos();
        } else if (app == options) {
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
        new AlertDialog.Builder(this).setTitle(app.name).setItems(names.toArray(new CharSequence[0]), (d, i) -> {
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
        }).show();
    }

    private void options() {
        String[] names = {
            getString(R.string.settings_title),
            getString(appsFirst() ? R.string.home_ios_first : R.string.home_apps_first),
            getString(R.string.home_wallpaper),
            getString(R.string.home_change),
        };
        new AlertDialog.Builder(this).setTitle(R.string.home_options).setItems(names, (d, i) -> {
            if (i == 0) open(new Intent(this, SettingsActivity.class));
            else if (i == 1) prefs().edit().putBoolean(APPS_FIRST, !appsFirst()).apply();
            else if (i == 2) open(new Intent(Intent.ACTION_SET_WALLPAPER));
            else open(new Intent(Settings.ACTION_HOME_SETTINGS));
        }).show();
    }

    // ---- the tiles ----

    /** Android's own plain letters, whatever font the phone's maker lets the user put over them. */
    private static Typeface plain() {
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
        int size = dp(ICON);
        Bitmap picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(picture);
        if (own instanceof AdaptiveIconDrawable) {
            // The layers reach past the visible part by a quarter of it on every side.
            AdaptiveIconDrawable layers = (AdaptiveIconDrawable) own;
            int past = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
            for (Drawable layer : new Drawable[] {layers.getBackground(), layers.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(-past, -past, size + past, size + past);
                layer.draw(c);
            }
        } else if (own != null) {
            c.drawColor(Color.WHITE);
            int in = size / 9;
            own.setBounds(in, in, size - in, size - in);
            own.draw(c);
        }
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawRoundRect(0, 0, size, size, size * 0.24f, size * 0.24f, paint);
        return new BitmapDrawable(getResources(), out);
    }

    // ---- the picture ----

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(getColor(color));
        d.setCornerRadius(dp(radius));
        return d;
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
        makeDefault.setBackground(round(R.color.home_field, 22));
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
        search.setBackground(round(R.color.home_field, 14));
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
        dots.setBackground(round(R.color.home_field, 16));
        dots.setPadding(dp(16), 0, dp(16), 0);
        dots.setOnClickListener(v -> searching(true));
        at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        at.gravity = Gravity.CENTER_HORIZONTAL;
        at.setMargins(0, dp(6), 0, dp(14));
        root.addView(dots, at);

        dock = new LinearLayout(this);
        dock.setBackground(round(R.color.home_field, 32));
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
        if (!searching) {
            all.add(ios);
            all.add(options);
        }
        for (App app : apps) if (app.key.contains(wanted)) all.add(app);
        int columns = pages.getWidth() > pages.getHeight() * 5 / 4 ? 7 : 4;
        int rows = Math.max(1, Math.min(6, pages.getHeight() / dp(ICON + 32))), each = columns * rows;
        int side = dp(12), width = (pages.getWidth() - 2 * side) / columns, height = pages.getHeight() / rows;
        LinearLayout strip = new LinearLayout(this);
        int count = Math.max(1, (all.size() + each - 1) / each);
        for (int p = 0; p < count; p++) {
            FrameLayout page = new FrameLayout(this);
            for (int k = 0; k < each && p * each + k < all.size(); k++) {
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height);
                at.leftMargin = side + k % columns * width;
                at.topMargin = k / columns * height;
                page.addView(cell(all.get(p * each + k)), at);
            }
            page.setOnLongClickListener(v -> { options(); return true; });
            strip.addView(page, new LinearLayout.LayoutParams(pages.getWidth(), pages.getHeight()));
        }
        pages.show(strip, count);
        showDots();
    }

    private void showDots() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < pages.count; i++) {
            if (i > 0) s.append(' ');
            s.append(i == pages.page ? '\u25CF' : '\u25CB');
        }
        dots.setText(pages.count > 1 ? s : getString(R.string.home_search));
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
