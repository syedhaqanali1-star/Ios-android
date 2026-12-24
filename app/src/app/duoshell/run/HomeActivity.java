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
import android.graphics.Color;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's home screen: iOS a tap away, and the phone's Android apps.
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

    private static final class App {
        final String name, key;
        final Drawable icon;
        final ComponentName component;

        App(String name, Drawable icon, ComponentName component) {
            this.name = name;
            this.key = name.toLowerCase(Locale.getDefault());
            this.icon = icon;
            this.component = component;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>(), shown = new ArrayList<>();
    private final Grid grid = new Grid();
    private LauncherApps launcher;
    private EditText search;
    private TextView openTitle, openDetail, makeDefault;
    private LinearLayout dock;
    private boolean homePressed;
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
        boolean ready = !Setup.needed(this);
        openTitle.setText(ready ? R.string.home_open : R.string.home_setup);
        openDetail.setText(ready ? R.string.home_open_detail : R.string.home_setup_detail);
        makeDefault.setVisibility(isDefaultHome() ? View.GONE : View.VISIBLE);
        boolean open = homePressed && ready
                && SystemClock.elapsedRealtime() - MainActivity.leftAt > FROM_IOS_MS;
        homePressed = false;
        if (search.length() > 0) search.setText("");
        if (open) openIos();
    }

    /** There is nothing behind a home screen. */
    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (search.length() > 0) search.setText("");
        else if (!isDefaultHome()) finish();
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
        try {
            launcher.startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException e) {
            failed();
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
                    found.add(new App(String.valueOf(info.getLabel()), info.getBadgedIcon(0), info.getComponentName()));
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
                filter();
                fillDock();
            });
        }, "home-apps").start();
    }

    private void filter() {
        String wanted = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        shown.clear();
        for (App app : apps) if (app.key.contains(wanted)) shown.add(app);
        grid.notifyDataSetChanged();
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
            icon.setImageDrawable(copy(app.icon));
            icon.setContentDescription(app.name);
            icon.setPadding(dp(8), dp(8), dp(8), dp(8));
            icon.setOnClickListener(v -> open(target));
            icon.setOnLongClickListener(v -> { menu(target); return true; });
            dock.addView(icon, new LinearLayout.LayoutParams(0, dp(68), 1));
        }
        dock.setVisibility(used.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** One drawable cannot be drawn at two sizes: the dock has its own. */
    private Drawable copy(Drawable d) {
        Drawable.ConstantState state = d.getConstantState();
        return state == null ? d : state.newDrawable(getResources()).mutate();
    }

    /** A long press: the app's own shortcuts, its page in Android's settings, and its removal. */
    private void menu(App app) {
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
        new AlertDialog.Builder(this).setTitle(R.string.home_menu).setItems(names, (d, i) -> {
            if (i == 0) open(new Intent(this, SettingsActivity.class));
            else if (i == 1) prefs().edit().putBoolean(APPS_FIRST, !appsFirst()).apply();
            else if (i == 2) open(new Intent(Intent.ACTION_SET_WALLPAPER));
            else open(new Intent(Settings.ACTION_HOME_SETTINGS));
        }).show();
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

    private TextView text(float size, int color) {
        TextView v = new TextView(this);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private static LinearLayout.LayoutParams wide(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
    }

    private View build() {
        final int wrap = ViewGroup.LayoutParams.WRAP_CONTENT, soft = 0xCCFFFFFF;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(4));  // where the system keeps the bars' room itself
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(dp(16) + insets.getSystemWindowInsetLeft(), dp(12) + insets.getSystemWindowInsetTop(),
                    dp(16) + insets.getSystemWindowInsetRight(), dp(4) + insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout clocks = new LinearLayout(this);
        clocks.setOrientation(LinearLayout.VERTICAL);
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTextSize(52);
        time.setTextColor(Color.WHITE);
        time.setIncludeFontPadding(false);
        clocks.addView(time);
        TextClock date = new TextClock(this);
        String day = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd");
        date.setFormat12Hour(day);
        date.setFormat24Hour(day);
        date.setTextSize(15);
        date.setTextColor(soft);
        clocks.addView(date);
        top.addView(clocks, new LinearLayout.LayoutParams(0, wrap, 1));
        TextView more = text(26, Color.WHITE);
        more.setText("\u22EE");
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(getString(R.string.home_menu));
        more.setOnClickListener(v -> options());
        top.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(top, wide(wrap));

        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(16), dp(12));
        card.setBackground(round(R.color.home_card, 22));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.mipmap.ic_launcher);
        card.addView(mark, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(14), 0, 0, 0);
        openTitle = text(19, Color.WHITE);
        openDetail = text(13, soft);
        words.addView(openTitle);
        words.addView(openDetail);
        card.addView(words, new LinearLayout.LayoutParams(0, wrap, 1));
        card.setOnClickListener(v -> openIos());
        LinearLayout.LayoutParams at = wide(wrap);
        at.topMargin = dp(16);
        root.addView(card, at);

        makeDefault = text(15, Color.WHITE);
        makeDefault.setText(R.string.home_default);
        makeDefault.setGravity(Gravity.CENTER);
        makeDefault.setBackground(round(R.color.home_field, 22));
        makeDefault.setOnClickListener(v -> open(new Intent(Settings.ACTION_HOME_SETTINGS)));
        at = wide(dp(48));
        at.topMargin = dp(10);
        root.addView(makeDefault, at);

        search = new EditText(this);
        search.setHint(R.string.home_search);
        search.setHintTextColor(soft);
        search.setTextColor(Color.WHITE);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setPadding(dp(18), 0, dp(18), 0);
        search.setBackground(round(R.color.home_field, 24));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { filter(); }
        });
        at = wide(dp(48));
        at.topMargin = dp(10);
        root.addView(search, at);

        GridView list = new GridView(this);
        list.setNumColumns(GridView.AUTO_FIT);
        list.setColumnWidth(dp(78));
        list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        list.setVerticalSpacing(dp(10));
        list.setClipToPadding(false);
        list.setPadding(0, dp(16), 0, dp(12));
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(grid);
        list.setOnItemClickListener((p, v, i, id) -> open(shown.get(i)));
        list.setOnItemLongClickListener((p, v, i, id) -> { menu(shown.get(i)); return true; });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        dock = new LinearLayout(this);
        dock.setBackground(round(R.color.home_field, 28));
        dock.setPadding(dp(6), dp(2), dp(6), dp(2));
        dock.setVisibility(View.GONE);
        root.addView(dock, wide(wrap));
        root.setFocusableInTouchMode(true);  // not the search field, which would open the keyboard
        return root;
    }

    private final class Grid extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout cell = (LinearLayout) old;
            if (cell == null) {
                cell = new LinearLayout(HomeActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.addView(new ImageView(HomeActivity.this), new LinearLayout.LayoutParams(dp(54), dp(54)));
                TextView name = text(12, Color.WHITE);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setGravity(Gravity.CENTER);
                name.setPadding(dp(2), dp(5), dp(2), 0);
                cell.addView(name, wide(ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            App app = shown.get(i);
            ((ImageView) cell.getChildAt(0)).setImageDrawable(app.icon);
            ((TextView) cell.getChildAt(1)).setText(app.name);
            return cell;
        }
    }
}
