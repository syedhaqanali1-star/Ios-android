// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The desktop for a big screen, such as Samsung DeX's: an island of glass at the foot of the screen
 * with the kept apps, the search and the phone's state, and over it a panel with all apps. It fills
 * the screen as an app, as DeX lets no app replace its own desktop.
 */
public final class DesktopActivity extends Activity {
    private static final int ICON = 48, PANEL = 60;

    /** The one there is, and the screen it was opened on, for Dex to close it with that screen. */
    static DesktopActivity open;
    int shownOn;
    boolean shows, used;  // it is seen; the user has opened something from it
    private boolean askedFull, wasFull, panelOpen;
    private long asked;
    private int tries, pulls;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable read = this::read;
    private final List<App> apps = new ArrayList<>();
    private Ui ui;
    private String look;
    private FrameLayout root;
    private LinearLayout panel, grid, kept;
    private Horizon horizon;
    private TextView battery, hint;
    private EditText field;
    private App first;
    private int loading;

    private final LauncherApps.Callback changes = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { load(); }
        @Override public void onPackageAdded(String p, UserHandle u) { load(); }
        @Override public void onPackageChanged(String p, UserHandle u) { load(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { load(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { load(); }
    };
    private final BroadcastReceiver minute = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { state(); }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        open = this;
        shownOn = getWindowManager().getDefaultDisplay().getDisplayId();
        look = Prefs.look(this);
        ui = new Ui(this);
        WindowManager.LayoutParams at = getWindow().getAttributes();
        at.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(at);
        getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), ui.picture));
        setContentView(build());
        bars();
        getSystemService(LauncherApps.class).registerCallback(changes, main);
        read();
    }

    @Override
    protected void onDestroy() {
        if (open == this) open = null;
        getSystemService(LauncherApps.class).unregisterCallback(changes);
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        shows = true;
        main.postDelayed(this::insist, 900);  // also where the window does not get the focus by itself
        registerReceiver(minute, new IntentFilter(Intent.ACTION_TIME_TICK));
        if (!look.equals(Prefs.look(this))) recreate();
        state();
    }

    @Override
    protected void onStop() {
        shows = false;
        unregisterReceiver(minute);
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (!focus) return;
        bars();
        insist();
    }

    @Override
    public void onTopResumedActivityChanged(boolean top) {
        super.onTopResumedActivityChanged(top);
        if (top) insist();
    }

    @Override
    public void onMultiWindowModeChanged(boolean many, android.content.res.Configuration now) {
        super.onMultiWindowModeChanged(many, now);
        full(!windowed());
    }

    /** Any move of the mouse, touch or key: from here on this screen has Android's attention, and may ask again. */
    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        insist();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        insist();
        return super.dispatchGenericMotionEvent(e);
    }

    /** In a window, with a frame, as DeX puts every app that opens. */
    private boolean windowed() {
        if (isInMultiWindowMode()) return true;
        if (Build.VERSION.SDK_INT < 30) return false;
        android.graphics.Rect is = getWindowManager().getCurrentWindowMetrics().getBounds(), may = getWindowManager().getMaximumWindowMetrics().getBounds();
        return is.width() < may.width() - 8 || is.height() < may.height() - 8;
    }

    private void full(boolean on) {
        if (on) {
            wasFull = true;
            if (hint != null) hint.setVisibility(View.GONE);
        }
        bars();
    }

    /**
     * Out of its window, onto the whole screen. Android grants that only to the app that has its
     * attention, which just after the monitor was plugged in may still be with the phone: so it is
     * asked again for a while, and with each touch of the mouse, until it has been granted once.
     */
    private void insist() {
        long now = android.os.SystemClock.uptimeMillis();
        if (wasFull || Build.VERSION.SDK_INT < 34 && askedFull || now - asked < 700) return;
        if (!windowed()) {
            full(true);
            return;
        }
        asked = now;
        askedFull = true;
        fill();
        if (++tries < 30) main.postDelayed(this::insist, 1500);
        if (tries > 3) hint.setVisibility(View.VISIBLE);
    }

    private void state() {
        horizon.invalidate();
        battery.setText(getString(R.string.percent, Cards.battery(this)));
    }

    /** Out of a window, onto the whole screen. */
    private void fill() {
        if (Build.VERSION.SDK_INT >= 34) {
            requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, new android.os.OutcomeReceiver<Void, Throwable>() {
                @Override public void onResult(Void done) {
                    android.util.Log.i("NewUI", "the desktop has the whole screen");
                    full(true);
                }
                @Override public void onError(Throwable e) {
                    android.util.Log.i("NewUI", "not yet the whole screen: " + e.getMessage());
                    // The phone has Android's attention: opening the desktop once more brings that here. Not for ever, as someone may be typing there.
                    if (!wasFull && ++pulls <= 4) again();
                }
            });
        } else {
            again();
        }
    }

    private void again() {
        try {
            startActivity(new Intent(this, DesktopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Dex.full(this, shownOn));
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "stays a window", e);
        }
    }

    private void bars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (Build.VERSION.SDK_INT >= 35) {  // while it is in a window, the picture goes on under the window's buttons
                c.setSystemBarsAppearance(WindowInsetsController.APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND, WindowInsetsController.APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND);
            }
            c.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        panel(false);  // else nothing: there is nothing behind a desktop
    }

    /** Typing on the desktop searches. */
    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_ESCAPE && panelOpen) {
            panel(false);
            return true;
        }
        int c = e.getUnicodeChar();
        if (!panelOpen && Character.isLetterOrDigit(c) && !e.isCtrlPressed() && !e.isAltPressed() && !e.isMetaPressed()) {
            panel(true);
            field.setText(String.valueOf((char) c));
            field.setSelection(field.length());
            return true;
        }
        return super.onKeyDown(code, e);
    }

    private void load() {
        main.removeCallbacks(read);
        main.postDelayed(read, 1500);
    }

    private void read() {
        int turn = ++loading;
        new Thread(() -> {
            List<App> found = Apps.read(this, ui.dp(PANEL + 12), Prefs.text(this, Prefs.ICONS), Prefs.accent(this));
            main.post(() -> {
                if (turn != loading || isDestroyed()) return;
                apps.clear();
                apps.addAll(found);
                island();
                grid();
            });
        }, "desktop-apps").start();
    }

    private void open(App app) {
        used = true;
        panel(false);
        Prefs.used(this, app);
        try {
            getSystemService(LauncherApps.class).startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    // ---- the picture ----

    private View build() {
        root = new FrameLayout(this);
        root.setFocusableInTouchMode(true);
        root.setOnClickListener(v -> panel(false));
        root.setOnContextClickListener(v -> { options(); return true; });
        root.setOnLongClickListener(v -> { options(); return true; });
        horizon = new Horizon(ui, 1.1f);
        horizon.setClickable(false);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ui.dp(520), ui.dp(260), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        at.topMargin = ui.dp(70);
        root.addView(horizon, at);
        hint = ui.text(getString(R.string.fill_hint), 15, ui.t.ink);
        hint.setTypeface(ui.bold);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(ui.dp(26), 0, ui.dp(26), 0);
        ui.glass(hint, 23);
        hint.setVisibility(View.GONE);
        hint.setOnClickListener(v -> fill());
        at = new FrameLayout.LayoutParams(Ui.WRAP, ui.dp(46), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        at.topMargin = ui.dp(410);
        root.addView(hint, at);
        at = new FrameLayout.LayoutParams(ui.dp(560), ui.dp(56), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        at.topMargin = ui.dp(330);
        root.addView(web(), at);

        panel = ui.column();
        panel.setPadding(ui.dp(22), ui.dp(20), ui.dp(22), ui.dp(14));
        ui.glass(panel, 32);
        panel.setClickable(true);
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        ui.clear(bar, 23);
        bar.addView(ui.icon(R.drawable.ic_search, ui.t.accent, 0), Ui.at(ui.dp(17), ui.dp(17)));
        field = ui.style(new EditText(this), "", 16, ui.t.ink);
        field.setHint(R.string.search_hint);
        field.setHintTextColor(ui.t.faint);
        field.setBackground(null);
        field.setPadding(ui.dp(11), 0, 0, 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { grid(); }
        });
        field.setOnEditorActionListener((v, id, e) -> {
            if (field.length() == 0 || e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (first != null) open(first);
            else net(field.getText().toString());
            return true;
        });
        bar.addView(field, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        panel.addView(bar, Ui.at(Ui.FULL, ui.dp(46)));
        ScrollView scroll = new ScrollView(this);
        grid = ui.column();
        grid.setPadding(0, ui.dp(12), 0, ui.dp(8));
        scroll.addView(grid);
        panel.addView(scroll, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        int h = getResources().getDisplayMetrics().heightPixels, w = getResources().getDisplayMetrics().widthPixels;
        at = new FrameLayout.LayoutParams(Math.min(ui.dp(820), w - ui.dp(40)), Math.min(ui.dp(620), h - ui.dp(130)), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = ui.dp(100);
        panel.setVisibility(View.GONE);
        root.addView(panel, at);

        LinearLayout island = ui.row();
        island.setPadding(ui.dp(12), 0, ui.dp(18), 0);
        ui.glass(island, 30);
        ImageView all = ui.icon(R.drawable.ic_apps, ui.t.light ? 0xFFFFFFFF : 0xFF10131A, 13);
        all.setContentDescription(getString(R.string.all_apps));
        all.setTooltipText(getString(R.string.all_apps));
        ui.lit(all, 16);
        ui.press(all);
        all.setOnClickListener(v -> panel(!panelOpen));
        island.addView(all, Ui.at(ui.dp(ICON), ui.dp(ICON), 0, 0, ui.dp(10), 0));
        kept = ui.row();
        island.addView(kept);
        View rule = new View(this);
        rule.setBackgroundColor(ui.t.ink & 0xFFFFFF | 0x33000000);
        island.addView(rule, Ui.at(Math.max(1, ui.dp(1)), ui.dp(34), ui.dp(12), 0, ui.dp(8), 0));
        small(island, R.drawable.ic_wifi, R.string.wifi, new Intent(Settings.ACTION_WIFI_SETTINGS));
        small(island, R.drawable.ic_bluetooth, R.string.bluetooth, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        small(island, R.drawable.ic_sound, R.string.sound, new Intent(Settings.ACTION_SOUND_SETTINGS));
        LinearLayout words = ui.column();
        words.setGravity(Gravity.END);
        TextClock clock = ui.style(new TextClock(this), "", 15, ui.t.ink);
        clock.setTypeface(ui.bold);
        clock.setFormat12Hour(DateFormat.getBestDateTimePattern(Locale.getDefault(), "hmma"));
        clock.setFormat24Hour(DateFormat.getBestDateTimePattern(Locale.getDefault(), "HHmm"));
        words.addView(clock);
        battery = ui.text("", 12, ui.t.faint);
        battery.setPadding(0, ui.dp(4), 0, 0);
        words.addView(battery);
        island.addView(words, Ui.at(Ui.WRAP, Ui.WRAP, ui.dp(12), 0, 0, 0));
        at = new FrameLayout.LayoutParams(Ui.WRAP, ui.dp(72), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = ui.dp(16);
        root.addView(island, at);
        return root;
    }

    private void small(LinearLayout row, int icon, int name, Intent to) {
        ImageView v = ui.icon(icon, ui.t.ink, 9);
        v.setContentDescription(getString(name));
        v.setTooltipText(getString(name));
        v.setBackground(ui.ripple());
        v.setOnClickListener(x -> ui.go(new Intent(to)));
        row.addView(v, Ui.at(ui.dp(38), ui.dp(38)));
    }

    private List<App> keep() {
        String saved = Prefs.of(this).getString(Prefs.DESK, null);
        List<App> out = new ArrayList<>();
        if (saved != null) {
            for (String key : saved.split(",")) for (App a : apps) if (a.id().equals(key)) out.add(a);
            return out;
        }
        out.addAll(Apps.basics(this, apps));
        SharedPreferences uses = Prefs.uses(this);
        List<App> often = new ArrayList<>(apps);
        often.sort((x, y) -> Integer.compare(uses.getInt(y.id(), 0), uses.getInt(x.id(), 0)));
        for (App a : often) if (out.size() < 8 && !out.contains(a)) out.add(a);
        return out;
    }

    private void island() {
        kept.removeAllViews();
        for (App app : keep()) {
            ImageView v = new ImageView(this);
            v.setImageDrawable(app.icon.getConstantState().newDrawable(getResources()));
            v.setContentDescription(app.name);
            v.setTooltipText(app.name);
            hover(v);
            v.setOnClickListener(x -> open(app));
            v.setOnContextClickListener(x -> { menu(app); return true; });
            v.setOnLongClickListener(x -> { menu(app); return true; });
            kept.addView(v, Ui.at(ui.dp(ICON), ui.dp(ICON), ui.dp(5), 0, ui.dp(5), 0));
        }
    }

    /** An icon lifts under the pointer. */
    private void hover(View v) {
        v.setOnHoverListener((x, e) -> {
            boolean on = e.getActionMasked() != android.view.MotionEvent.ACTION_HOVER_EXIT;
            x.animate().translationY(on ? -ui.dp(6) : 0).scaleX(on ? 1.12f : 1).scaleY(on ? 1.12f : 1).setDuration(130).start();
            return false;
        });
    }

    private void net(String typed) {
        used = true;
        panel(false);
        Engines.go(ui, typed);
    }

    /** Under the clock, the Internet's search with the engine chosen. */
    private View web() {
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(12), 0, ui.dp(18), 0);
        ui.glass(bar, 28);
        ImageView sign = new ImageView(this);
        EditText typed = ui.style(new EditText(this), "", 17, ui.t.ink);
        Runnable dress = () -> {
            Engines.sign(this, Engines.now(this), sign);
            typed.setHint(getString(R.string.search_with, Engines.now(this).name));
        };
        dress.run();
        sign.setContentDescription(getString(R.string.engine));
        sign.setPadding(ui.dp(7), ui.dp(7), ui.dp(7), ui.dp(7));
        sign.setOnClickListener(v -> Search.pick(ui, () -> {
            look = Prefs.look(this);
            dress.run();
        }));
        bar.addView(sign, Ui.at(ui.dp(40), ui.dp(40), 0, 0, ui.dp(6), 0));
        typed.setHintTextColor(ui.t.faint);
        typed.setBackground(null);
        typed.setPadding(0, 0, 0, 0);
        typed.setInputType(InputType.TYPE_CLASS_TEXT);
        typed.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        typed.setOnEditorActionListener((v, id, e) -> {
            if (typed.length() == 0 || e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            String s = typed.getText().toString();
            typed.setText("");
            root.requestFocus();
            net(s);
            return true;
        });
        bar.addView(typed, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        return bar;
    }

    private void grid() {
        grid.removeAllViews();
        first = null;
        String wanted = field.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<App> found = wanted.isEmpty() ? apps : Search.find(apps, wanted);
        String sum = Sum.of(field.getText().toString());
        if (sum != null) {
            TextView v = ui.text("= " + sum, 30, ui.t.ink);
            v.setTypeface(ui.medium);
            v.setPadding(ui.dp(16), ui.dp(14), 0, ui.dp(14));
            grid.addView(v);
        }
        if (!wanted.isEmpty()) {
            String typed = field.getText().toString().trim();
            LinearLayout line = ui.row();
            line.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            line.setBackground(ui.ripple());
            ImageView sign = new ImageView(this);
            Engines.sign(this, Engines.now(this), sign);
            line.addView(sign, Ui.at(ui.dp(22), ui.dp(22), 0, 0, ui.dp(14), 0));
            line.addView(ui.text(getString(R.string.search_engine, Engines.now(this).name, typed), 15, ui.t.ink));
            line.setOnClickListener(v -> net(typed));
            grid.addView(line, Ui.at(Ui.FULL, ui.dp(48)));
        }
        if (found.isEmpty()) return;
        first = found.get(0);
        LinearLayout row = null;
        int columns = 7;
        for (int i = 0; i < (found.size() + columns - 1) / columns * columns; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                grid.addView(row, Ui.at(Ui.FULL, Ui.WRAP));
            }
            LinearLayout cell = ui.column();
            if (i < found.size()) {
                App app = found.get(i);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, ui.dp(10), 0, ui.dp(10));
                ImageView v = new ImageView(this);
                v.setImageDrawable(app.icon.getConstantState().newDrawable(getResources()));
                cell.addView(v, Ui.at(ui.dp(PANEL), ui.dp(PANEL)));
                TextView name = ui.text(app.name, 13, ui.t.ink);
                name.setGravity(Gravity.CENTER);
                name.setPadding(ui.dp(4), ui.dp(7), ui.dp(4), 0);
                cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
                hover(cell);
                cell.setOnClickListener(x -> open(app));
                cell.setOnContextClickListener(x -> { menu(app); return true; });
                cell.setOnLongClickListener(x -> { menu(app); return true; });
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
    }

    private void panel(boolean on) {
        if (on == panelOpen) return;
        panelOpen = on;
        panel.animate().cancel();
        if (on) {
            field.setText("");
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0);
            panel.setTranslationY(ui.dp(30));
            panel.animate().alpha(1).translationY(0).setDuration(190).withEndAction(null).start();
            field.requestFocus();
        } else {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            root.requestFocus();
            panel.animate().alpha(0).translationY(ui.dp(20)).setDuration(140).withEndAction(() -> panel.setVisibility(View.GONE)).start();
        }
        horizon.animate().alpha(on ? 0.25f : 1).setDuration(180).start();
    }

    private void menu(App app) {
        List<App> now = keep();
        boolean in = now.contains(app);
        android.net.Uri pkg = android.net.Uri.fromParts("package", app.pkg(), null);
        ui.menu(app.name, new CharSequence[] {getString(in ? R.string.unkeep : R.string.keep), getString(R.string.app_info), getString(R.string.uninstall)}, i -> {
            if (i > 0) {
                ui.go(new Intent(i == 1 ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS : Intent.ACTION_DELETE, pkg));
                return;
            }
            if (in) now.remove(app);
            else now.add(app);
            List<String> keys = new ArrayList<>();
            for (App a : now) keys.add(a.id());
            Prefs.of(this).edit().putString(Prefs.DESK, TextUtils.join(",", keys)).apply();
            island();
        });
    }

    private void options() {
        ui.menu(getString(R.string.desktop), new CharSequence[] {getString(R.string.all_apps), getString(R.string.customize), getString(R.string.phone_settings),
            getString(R.string.fill_screen), getString(R.string.leave)}, i -> {
            if (i == 0) panel(true);
            else if (i == 1) ui.go(new Intent(this, SettingsActivity.class));
            else if (i == 2) ui.go(new Intent(Settings.ACTION_SETTINGS));
            else if (i == 3) {
                fill();
                bars();
            }
            else {
                Dex.leave(shownOn);
                moveTaskToBack(true);
            }
        });
    }
}
