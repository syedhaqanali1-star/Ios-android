// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DuoShell for a big screen, such as Samsung DeX's: a bar on top, the dock below, and all apps on
 * a sheet of their own. It is an app that fills the screen, as DeX lets no app take its desktop's
 * place; the windows of the apps it opens lie over it.
 */
public final class DesktopActivity extends Activity {
    private static final String DOCK = "desk-dock";
    private static final int ICON = 56, BIG = 76, BAR = 32;

    /** The one there is, and the screen it was opened on, for Dex to close it with that screen. */
    static DesktopActivity open;
    int shownOn;
    private boolean askedFull;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable read = this::read;
    private final List<App> apps = new ArrayList<>();
    private Typeface face, bold;
    private String look;
    private Bitmap soft;
    private FrameLayout root, pad;
    private Dock dock;
    private Widgets widgets;
    private EditText search;
    private LinearLayout grid;
    private App first;  // what Enter opens
    private int loading;
    private boolean padOpen;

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
        open = this;
        shownOn = getWindowManager().getDefaultDisplay().getDisplayId();
        face = HomeActivity.plain();
        bold = Typeface.create(face, Typeface.BOLD);
        look = Look.key(this);
        widgets = new Widgets(this, face);
        if (Build.VERSION.SDK_INT >= 28) {  // beside a camera's cutout too
            android.view.WindowManager.LayoutParams at = getWindow().getAttributes();
            at.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(at);
        }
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
        widgets.start();
        if (!look.equals(Look.key(this))) recreate();  // the settings changed it
    }

    @Override
    protected void onStop() {
        widgets.stop();
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (!focus) return;
        bars();
        if (isInMultiWindowMode() && !askedFull) {
            askedFull = true;
            fill();
        }
    }

    /** Out of a window, onto the whole screen: by Android's own request where there is one, else opened anew that way. */
    private void fill() {
        if (Build.VERSION.SDK_INT >= 34) {
            requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, new android.os.OutcomeReceiver<Void, Throwable>() {
                @Override public void onResult(Void done) { bars(); }
                @Override public void onError(Throwable e) { again(); }
            });
        } else {
            again();
        }
    }

    private void again() {
        try {
            startActivity(new Intent(this, DesktopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Dex.full(shownOn));
        } catch (RuntimeException e) {
            android.util.Log.w("DuoShell", "stays a window", e);
        }
    }

    /** The whole screen; the phone's or DeX's own bars come back while the pointer or a finger pulls at the edge. */
    @SuppressWarnings("deprecation")
    private void bars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (padOpen) pad(false);
        // Else nothing: there is nothing behind a desktop.
    }

    /** Typing on the desktop searches the apps. */
    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_ESCAPE && padOpen) {
            pad(false);
            return true;
        }
        int c = e.getUnicodeChar();
        if (!padOpen && Character.isLetterOrDigit(c) && !e.isCtrlPressed() && !e.isAltPressed() && !e.isMetaPressed()) {
            pad(true);
            search.setText(String.valueOf((char) c));
            search.setSelection(search.length());
            return true;
        }
        return super.onKeyDown(code, e);
    }

    // ---- the apps ----

    private void load() {
        main.removeCallbacks(read);
        main.postDelayed(read, 1500);
    }

    private void read() {
        int turn = ++loading;
        new Thread(() -> {
            List<App> found = Apps.read(this, dp(BIG), Look.style(this), Look.tint(this));
            main.post(() -> {
                if (turn != loading || isDestroyed()) return;
                apps.clear();
                apps.addAll(found);
                fillDock();
                fillGrid();
            });
        }, "desktop-apps").start();
    }

    private void open(App app) {
        pad(false);
        SharedPreferences uses = getSharedPreferences("uses", MODE_PRIVATE);
        String key = app.component.flattenToShortString();
        uses.edit().putInt(key, uses.getInt(key, 0) + 1).apply();
        try {
            getSystemService(LauncherApps.class).startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private List<App> docked() {
        String saved = Look.prefs(this).getString(DOCK, null);
        List<App> out = new ArrayList<>();
        if (saved == null) {
            out.addAll(Apps.basics(this, apps));
            SharedPreferences uses = getSharedPreferences("uses", MODE_PRIVATE);
            List<App> often = new ArrayList<>(apps);
            often.sort((x, y) -> Integer.compare(uses.getInt(y.component.flattenToShortString(), 0), uses.getInt(x.component.flattenToShortString(), 0)));
            for (App a : often) if (out.size() < 9 && !out.contains(a)) out.add(a);
            return out;
        }
        for (String key : saved.split(",")) {
            for (App a : apps) if (a.component.flattenToShortString().equals(key)) out.add(a);
        }
        return out;
    }

    private void keep(List<App> now) {
        List<String> keys = new ArrayList<>();
        for (App a : now) keys.add(a.component.flattenToShortString());
        Look.prefs(this).edit().putString(DOCK, TextUtils.join(",", keys)).apply();
        fillDock();
    }

    private void menu(App app) {
        List<App> now = docked();
        boolean in = now.contains(app);
        CharSequence[] names = {getString(in ? R.string.desk_undock : R.string.desk_dock), getString(R.string.home_app_info), getString(R.string.home_uninstall)};
        Uri pkg = Uri.fromParts("package", app.component.getPackageName(), null);
        Glass.menu(this, app.name, names, face, (d, i) -> {
            if (i == 0) {
                if (in) now.remove(app);
                else now.add(app);
                keep(now);
            } else {
                open(new Intent(i == 1 ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS : Intent.ACTION_DELETE, pkg));
            }
        });
    }

    // ---- the picture ----

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private <T extends TextView> T text(T v, float size) {
        v.setTextSize(size);
        v.setTextColor(Color.WHITE);
        v.setTypeface(face);
        v.setSingleLine(true);
        v.setIncludeFontPadding(false);
        return v;
    }

    private static final int FULL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private View build() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setFocusableInTouchMode(true);
        int w = Math.max(320, getResources().getDisplayMetrics().widthPixels), h = Math.max(320, getResources().getDisplayMetrics().heightPixels);
        Bitmap picture = Look.backdrop(this, w, h, "tide");
        soft = Look.soft();
        root.setBackground(new BitmapDrawable(getResources(), picture));
        root.setOnContextClickListener(v -> { deskMenu(); return true; });
        root.setOnLongClickListener(v -> { deskMenu(); return true; });

        int card = dp(170);
        View cards = widgets.build(card, Look.card(this, Look.LEFT), Look.card(this, Look.RIGHT), this::open);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(2 * (card + dp(22)), card + dp(30), Gravity.TOP | Gravity.START);
        at.setMargins(dp(14), dp(BAR + 16), 0, 0);
        root.addView(cards, at);

        root.addView(bar(), new FrameLayout.LayoutParams(FULL, dp(BAR), Gravity.TOP));

        dock = new Dock(this);
        at = new FrameLayout.LayoutParams(WRAP, dp(ICON + 20), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = dp(10);
        root.addView(dock, at);

        pad = buildPad();
        pad.setVisibility(View.GONE);
        root.addView(pad, new FrameLayout.LayoutParams(FULL, FULL));
        return root;
    }

    private void deskMenu() {
        CharSequence[] names = {getString(R.string.desk_apps), getString(R.string.desk_look), getString(R.string.desk_phone), getString(R.string.desk_fill), getString(R.string.desk_leave)};
        Glass.menu(this, getString(R.string.desk_title), names, face, (d, i) -> {
            if (i == 0) pad(true);
            else if (i == 1) open(new Intent(this, SettingsActivity.class));
            else if (i == 2) open(new Intent(Settings.ACTION_SETTINGS));
            else if (i == 3) fill();
            else moveTaskToBack(true);
        });
    }

    private View bar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), 0, dp(14), 0);
        bar.setBackgroundColor(0x40000014);
        TextView name = item(bar, getString(R.string.desk_title), v -> deskMenu());
        name.setTypeface(bold);
        item(bar, getString(R.string.desk_apps), v -> pad(true));
        item(bar, getString(R.string.desk_look), v -> open(new Intent(this, SettingsActivity.class)));
        item(bar, getString(R.string.desk_files), v -> open(new Intent(Intent.ACTION_VIEW).setType("vnd.android.document/root")
                .setData(Uri.parse("content://com.android.externalstorage.documents/root/primary"))));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        icon(bar, R.drawable.ic_search, R.string.home_search, v -> pad(true));
        icon(bar, R.drawable.ic_wifi, R.string.set_wifi, v -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        icon(bar, R.drawable.ic_home_sliders_small, R.string.desk_controls, v -> Controls.show(this, face, this::open));
        TextClock clock = text(new TextClock(this), 14);
        Locale l = Locale.getDefault();
        clock.setFormat12Hour(DateFormat.getBestDateTimePattern(l, "EEEMMMd") + "  " + DateFormat.getBestDateTimePattern(l, "hmma"));
        clock.setFormat24Hour(DateFormat.getBestDateTimePattern(l, "EEEMMMd") + "  " + DateFormat.getBestDateTimePattern(l, "HHmm"));
        clock.setPadding(dp(12), 0, 0, 0);
        bar.addView(clock);
        return bar;
    }

    private Drawable touch() {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), null, new ColorDrawable(Color.WHITE));
    }

    private TextView item(LinearLayout bar, String name, View.OnClickListener click) {
        TextView v = text(new TextView(this), 14);
        v.setText(name);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setBackground(touch());
        v.setOnClickListener(click);
        bar.addView(v, new LinearLayout.LayoutParams(WRAP, FULL));
        return v;
    }

    private void icon(LinearLayout bar, int icon, int name, View.OnClickListener click) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setPadding(dp(8), dp(7), dp(8), dp(7));
        v.setContentDescription(getString(name));
        v.setTooltipText(getString(name));
        v.setBackground(touch());
        v.setOnClickListener(click);
        bar.addView(v, new LinearLayout.LayoutParams(dp(34), FULL));
    }

    // ---- the dock ----

    private void fillDock() {
        dock.removeAllViews();
        ImageView all = tile(Tiles.make(this, getDrawable(R.drawable.ic_desk_apps), dp(BIG), Look.style(this), Look.tint(this)), getString(R.string.desk_apps));
        all.setOnClickListener(v -> pad(!padOpen));
        dock.addView(all, new LinearLayout.LayoutParams(dp(ICON), dp(ICON)));
        View rule = new View(this);
        rule.setBackgroundColor(0x4DFFFFFF);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(ICON - 14));
        at.setMargins(dp(8), 0, dp(4), 0);
        dock.addView(rule, at);
        for (App app : docked()) {
            ImageView v = tile(app.icon, app.name);
            v.setOnClickListener(x -> open(app));
            v.setOnContextClickListener(x -> { menu(app); return true; });
            v.setOnLongClickListener(x -> { menu(app); return true; });
            at = new LinearLayout.LayoutParams(dp(ICON), dp(ICON));
            at.setMarginStart(dp(6));
            dock.addView(v, at);
        }
    }

    private ImageView tile(Drawable icon, String name) {
        ImageView v = new ImageView(this);
        Drawable.ConstantState s = icon.getConstantState();
        v.setImageDrawable(s == null ? icon : s.newDrawable(getResources()));
        v.setContentDescription(name);
        v.setTooltipText(name);
        return v;
    }

    /** The dock. Its icons rise towards the pointer, the nearest the most, and make room for each other. */
    @SuppressLint("ViewConstructor")
    private final class Dock extends LinearLayout {
        Dock(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(12), dp(10), dp(12), dp(10));
            setClipChildren(false);
            setClipToPadding(false);
            Glass.frost(DesktopActivity.this, this, dp(24), soft);
        }

        @Override
        protected boolean dispatchHoverEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) rise(-1);
            else rise(e.getX());
            return super.dispatchHoverEvent(e);
        }

        private void rise(float x) {
            int n = getChildCount();
            float[] more = new float[n];
            float after = 0;
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                float far = x < 0 ? 9 : (x - (v.getLeft() + v.getWidth() / 2f)) / dp(ICON);
                more[i] = v instanceof ImageView ? 0.55f * (float) Math.exp(-far * far / 1.6f) : 0;
                after += more[i];
            }
            float before = 0;
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                after -= more[i];
                v.setPivotY(v.getHeight());
                v.animate().scaleX(1 + more[i]).scaleY(1 + more[i]).translationX((before - after) / 2 * dp(ICON)).setDuration(x < 0 ? 180 : 60).start();
                before += more[i];
            }
        }
    }

    // ---- all the apps ----

    private FrameLayout buildPad() {
        FrameLayout sheet = new FrameLayout(this);
        BitmapDrawable back = new BitmapDrawable(getResources(), soft);
        back.setFilterBitmap(true);
        sheet.setBackground(new LayerDrawable(new Drawable[] {back, new ColorDrawable(0x47000014)}));
        sheet.setOnClickListener(v -> pad(false));
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER_HORIZONTAL);
        all.setPadding(0, dp(BAR + 20), 0, 0);
        search = text(new EditText(this), 16);
        search.setHint(R.string.home_search);
        search.setHintTextColor(0xB3FFFFFF);
        search.setGravity(Gravity.CENTER);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        Glass.still(this, search, dp(18));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { fillGrid(); }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            if (first != null && search.length() > 0 && (e == null || e.getAction() == KeyEvent.ACTION_DOWN)) open(first);
            return true;
        });
        all.addView(search, new LinearLayout.LayoutParams(dp(300), dp(38)));
        ScrollView scroll = new ScrollView(this);
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(40), dp(24), dp(40), dp(40));
        scroll.addView(grid);
        scroll.setFillViewport(true);
        grid.setOnClickListener(v -> pad(false));
        all.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
        sheet.addView(all, new FrameLayout.LayoutParams(FULL, FULL));
        return sheet;
    }

    private void fillGrid() {
        grid.removeAllViews();
        first = null;
        String wanted = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<App> found = new ArrayList<>();
        for (App a : apps) if (a.key.startsWith(wanted)) found.add(a);
        for (App a : apps) if (!a.key.startsWith(wanted) && a.key.contains(wanted)) found.add(a);
        if (found.isEmpty()) return;
        first = found.get(0);
        int columns = Math.max(4, Math.min(8, getResources().getConfiguration().screenWidthDp / 170));
        for (int i = 0; i < found.size(); i += columns) {
            LinearLayout row = new LinearLayout(this);
            for (int k = i; k < i + columns; k++)
                row.addView(k < found.size() ? cell(found.get(k)) : new View(this), new LinearLayout.LayoutParams(0, WRAP, 1));
            grid.addView(row, new LinearLayout.LayoutParams(FULL, WRAP));
        }
    }

    private View cell(App app) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(12), 0, dp(14));
        ImageView v = tile(app.icon, app.name);
        v.setTooltipText(null);
        cell.addView(v, new LinearLayout.LayoutParams(dp(BIG), dp(BIG)));
        TextView t = text(new TextView(this), 14);
        t.setText(app.name);
        t.setGravity(Gravity.CENTER);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(6), dp(8), dp(6), 0);
        cell.addView(t, new LinearLayout.LayoutParams(FULL, WRAP));
        Glass.springs(cell);
        cell.setOnClickListener(x -> open(app));
        cell.setOnContextClickListener(x -> { menu(app); return true; });
        cell.setOnLongClickListener(x -> { menu(app); return true; });
        return cell;
    }

    private void pad(boolean on) {
        if (on == padOpen) return;
        padOpen = on;
        InputMethodManager keys = getSystemService(InputMethodManager.class);
        pad.animate().cancel();
        if (on) {
            search.setText("");
            pad.setVisibility(View.VISIBLE);
            pad.setAlpha(0);
            grid.setScaleX(1.08f);
            grid.setScaleY(1.08f);
            grid.animate().scaleX(1).scaleY(1).setDuration(220).start();
            pad.animate().alpha(1).setDuration(180).withEndAction(null).start();
            search.requestFocus();
        } else {
            keys.hideSoftInputFromWindow(search.getWindowToken(), 0);
            root.requestFocus();
            pad.animate().alpha(0).setDuration(150).withEndAction(() -> pad.setVisibility(View.GONE)).start();
        }
    }
}
