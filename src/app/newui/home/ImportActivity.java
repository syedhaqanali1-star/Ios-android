// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Copies the home screen used before this one. Its launcher is asked for it; most do not answer
 * other apps, and then the apps are found in pictures the user took of it.
 */
public final class ImportActivity extends Activity {
    private static final int PICK = 1, OPEN = 2, SIDE = 96;
    private Ui ui;
    private LinearLayout all;
    private static int page;  // the one that showed as this was opened; kept while the old home screen is read
    private TextView said, use, add, onto;
    private Store plan, filed;
    private String file;
    private boolean busy;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        ui = new Ui(this);
        BitmapDrawable soft = new BitmapDrawable(getResources(), ui.soft);
        soft.setFilterBitmap(true);
        getWindow().setBackgroundDrawable(new LayerDrawable(new Drawable[] {soft, new ColorDrawable(ui.t.veil)}));
        HomeActivity.inks(this, ui.t.light);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom() + ui.dp(24));
            return i;
        });
        all = ui.column();
        all.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), 0);
        LinearLayout head = ui.row();
        ImageView back = ui.icon(R.drawable.ic_left, ui.t.ink, 11);
        back.setContentDescription(getString(R.string.back));
        ui.clear(back, 22);
        ui.press(back);
        back.setOnClickListener(v -> finish());
        head.addView(back, Ui.at(ui.dp(44), ui.dp(44), 0, 0, ui.dp(14), 0));
        TextView title = ui.text(getString(R.string.copy_home), 23, ui.t.ink);
        title.setTypeface(ui.bold);
        title.setSingleLine(false);
        head.addView(title, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        all.addView(head);

        said = ui.text("", 15, ui.t.ink);
        said.setSingleLine(false);
        said.setPadding(ui.dp(4), ui.dp(18), ui.dp(4), 0);
        said.setVisibility(View.GONE);
        all.addView(said);
        use = button(R.string.copy_use, true, this::apply);
        use.setVisibility(View.GONE);
        all.addView(use, Ui.at(Ui.FULL, ui.dp(52), 0, ui.dp(14), 0, 0));
        add = button(R.string.copy_add, false, () -> join(-1, -1));
        add.setVisibility(View.GONE);
        all.addView(add, Ui.at(Ui.FULL, ui.dp(50), 0, ui.dp(10), 0, 0));
        onto = button(R.string.copy_onto, false, this::onto);
        onto.setVisibility(View.GONE);
        all.addView(onto, Ui.at(Ui.FULL, ui.dp(50), 0, ui.dp(10), 0, 0));
        if (getIntent().hasExtra("page")) page = getIntent().getIntExtra("page", 0);

        if (Prefs.of(this).contains("layout-before")) all.addView(button(R.string.copy_undo, false, this::undo), Ui.at(Ui.FULL, ui.dp(48), 0, ui.dp(18), 0, 0));
        LinearLayout exact = card(R.string.copy_exact, R.string.copy_exact_how);
        exact.addView(button(R.string.copy_exact_go, true, this::exact), Ui.at(Ui.FULL, ui.dp(50), ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(12)));
        exact.addView(button(R.string.copy_grey, false, () -> ui.go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)))),
                Ui.at(Ui.FULL, ui.dp(46), ui.dp(16), 0, ui.dp(16), ui.dp(18)));
        LinearLayout kept = card(R.string.file_open, R.string.file_how);
        kept.addView(button(R.string.file_pick, false, this::pickFile), Ui.at(Ui.FULL, ui.dp(48), ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(18)));

        TextView or = ui.text(getString(R.string.copy_or), 14, ui.t.faint);
        or.setPadding(ui.dp(16), ui.dp(22), ui.dp(16), 0);
        all.addView(or);

        LinearLayout one = card(R.string.copy_step1, R.string.copy_step1_how);
        one.addView(button(R.string.copy_open, false, this::old), Ui.at(Ui.FULL, ui.dp(48), ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(18)));
        LinearLayout two = card(R.string.copy_step2, R.string.copy_step2_how);
        two.addView(button(R.string.copy_pick, false, this::pick), Ui.at(Ui.FULL, ui.dp(48), ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(18)));
        scroll.addView(all);
        setContentView(scroll);

        List<Uri> shared = saved == null ? given(getIntent()) : new ArrayList<>();
        String type = String.valueOf(getIntent().getType());
        if (!shared.isEmpty() && (Intent.ACTION_VIEW.equals(getIntent().getAction()) || !type.startsWith("image/"))) file(shared.get(0));
        else if (!shared.isEmpty()) look(shared);
        else if (CopyService.result == null) ask();
    }

    /** Back from reading the old home screen, with what was there. */
    @Override
    protected void onResume() {
        super.onResume();
        Store s = CopyService.result;
        CopyService.result = null;
        if (s != null) ready(s);
        else if (CopyService.failed) say(getString(R.string.copy_exact_failed));
        CopyService.failed = false;
    }

    /** Reads the old home screen through Android's accessibility, which sees what each widget is; switched on by the user, for this once. */
    private void exact() {
        List<ComponentName> all = launchers();
        if (all.isEmpty()) {
            ui.failed();
            return;
        }
        CharSequence[] names = new CharSequence[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = label(all.get(i));
        if (names.length == 1) exact(all.get(0));
        else ui.menu(getString(R.string.copy_which), names, i -> exact(all.get(i)));
    }

    private void exact(ComponentName c) {
        CopyService.wanted = c;
        if (CopyService.on != null) {
            CopyService.on.begin();
            return;
        }
        Toast.makeText(this, R.string.copy_switch, Toast.LENGTH_LONG).show();
        ui.go(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private CharSequence label(ComponentName c) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(c.getPackageName(), 0));
        } catch (PackageManager.NameNotFoundException e) {
            return c.getPackageName();
        }
    }

    private TextView button(int name, boolean lit, Runnable go) {
        TextView v = ui.text(getString(name), 16, lit ? ui.t.light ? 0xFFFFFFFF : 0xFF10131A : ui.t.ink);
        v.setTypeface(ui.bold);
        v.setGravity(Gravity.CENTER);
        if (lit) ui.lit(v, 26);
        else ui.clear(v, 24);
        ui.press(v);
        v.setOnClickListener(x -> go.run());
        return v;
    }

    private LinearLayout card(int name, int how) {
        LinearLayout card = ui.column();
        ui.clear(card, 28);
        TextView t = ui.text(getString(name), 18, ui.t.ink);
        t.setTypeface(ui.bold);
        t.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(8));
        card.addView(t);
        TextView h = ui.text(getString(how), 14, ui.t.faint);
        h.setSingleLine(false);
        h.setLineSpacing(0, 1.2f);
        h.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(8));
        card.addView(h);
        all.addView(card, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(18), 0, 0));
        return card;
    }

    private void say(CharSequence s) {
        said.setText(s);
        said.setVisibility(View.VISIBLE);
    }

    // ---- what the user does ----

    private List<ComponentName> launchers() {
        List<ComponentName> out = new ArrayList<>();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) {
            String p = r.activityInfo.packageName;
            if (!p.equals(getPackageName()) && !p.equals("com.android.settings")) out.add(new ComponentName(p, r.activityInfo.name));
        }
        return out;
    }

    private void old() {
        List<ComponentName> all = launchers();
        if (all.isEmpty()) {
            ui.failed();
            return;
        }
        CharSequence[] names = new CharSequence[all.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = label(all.get(i));
        }
        if (names.length == 1) open(all.get(0));
        else ui.menu(getString(R.string.copy_open), names, i -> open(all.get(i)));
    }

    private void open(ComponentName c) {
        ui.go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(c));
    }

    @SuppressWarnings("deprecation")
    private void pickFile() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    private void file(Uri from) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            Store s = null;
            String text = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
                text = Plan.text(in);
                s = Plan.read(this, text, apps());
            } catch (IOException | org.json.JSONException | RuntimeException e) {
                android.util.Log.w("NewUI", "no home screen in this file", e);
            }
            Store got = s;
            String is = text;
            runOnUiThread(() -> {
                busy = false;
                if (isDestroyed()) return;
                if (got == null) {
                    say(getString(R.string.file_bad));
                    return;
                }
                file = is;
                filed = got;
                ready(got);
            });
        }, "file").start();
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK && result == RESULT_OK && data != null) look(given(data));
        if (request == OPEN && result == RESULT_OK && data != null && data.getData() != null) file(data.getData());
    }

    @SuppressWarnings("deprecation")
    private static List<Uri> given(Intent i) {
        Set<Uri> out = new LinkedHashSet<>();
        if (i == null) return new ArrayList<>();
        if (i.getData() != null) out.add(i.getData());
        ClipData c = i.getClipData();
        for (int k = 0; c != null && k < c.getItemCount(); k++) if (c.getItemAt(k).getUri() != null) out.add(c.getItemAt(k).getUri());
        try {
            if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
                List<Uri> more = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (more != null) out.addAll(more);
            } else if (i.getParcelableExtra(Intent.EXTRA_STREAM) instanceof Uri) {
                out.add(i.getParcelableExtra(Intent.EXTRA_STREAM));
            }
        } catch (RuntimeException e) {
            // Not what it should be: then nothing was given.
        }
        out.removeIf(u -> u == null || !"content".equals(u.getScheme()));
        return new ArrayList<>(out);
    }

    /** What is there now can be brought back. */
    private void keep() {
        SharedPreferences p = Prefs.of(this);
        p.edit().putString("layout-before", p.getString(Prefs.LAYOUT, "")).putString("dock-before", p.getString(Prefs.DOCK, "[]")).putInt("columns-before", Prefs.columns(this)).putInt("rows-before", Prefs.rows(this))
                .putInt("layout-columns-before", p.getInt("layout-columns", Prefs.columns(this))).putInt("layout-rows-before", p.getInt("layout-rows", Prefs.rows(this))).putString("icons-before", Prefs.text(this, Prefs.ICONS)).putBoolean("labels-before", Prefs.on(this, Prefs.LABELS)).putBoolean("font-before", Prefs.on(this, Prefs.FONT)).putString("shelf-before", p.getString("shelf", "[]")).putBoolean("own-before", Shelf.own(this)).commit();
    }

    private void take(Store s) {
        Prefs.of(this).edit().putInt(Prefs.COLUMNS, s.columns).putInt(Prefs.ROWS, s.rows).putBoolean("bring", true).putInt("grid", Store.NOW).putLong("arranged", System.currentTimeMillis()).commit();
        s.save();
        Toast.makeText(this, R.string.copy_done, Toast.LENGTH_SHORT).show();
        home();
    }

    private void apply() {
        if (plan == null) return;
        keep();
        if (plan == filed && file != null) {  // with its look, and as what this phone goes back to
            Plan.keep(this, file);
            try {
                org.json.JSONObject o = new org.json.JSONObject(file);
                SharedPreferences.Editor e = Prefs.of(this).edit().putBoolean(Prefs.LABELS, o.optBoolean("labels", true));
                if (o.has("icons")) e.putString(Prefs.ICONS, o.getString("icons"));
                if (o.has("font")) e.putBoolean(Prefs.FONT, "phone".equals(o.getString("font")));
                if (o.has("drawer")) e.putBoolean("shelf-new", true).putBoolean(Prefs.LIST, false);
                e.commit();
            } catch (org.json.JSONException x) {
                android.util.Log.w("NewUI", "a file without a look", x);
            }
        }
        take(plan);
    }

    /** One of the pages found takes the place of the one that showed; all others stay. */
    private void onto() {
        if (plan == null) return;
        if (plan.pages.size() == 1) {
            join(0, page);
            return;
        }
        CharSequence[] names = new CharSequence[plan.pages.size()];
        for (int i = 0; i < names.length; i++) {
            StringBuilder s = new StringBuilder();
            int n = 0;
            for (Store.Item it : plan.pages.get(i)) {
                if (it == null || it.large()) continue;
                if (n++ < 3) s.append(s.length() == 0 ? "" : ", ").append(it.title());
            }
            names[i] = (i + 1) + ".  " + s + (n > 3 ? "\u2026" : "");
        }
        ui.menu(getString(R.string.copy_onto_which), names, i -> join(i, page));
    }

    /** Pages found go behind the present ones (`one` below nought: all of them), or one onto one of them. */
    private void join(int one, int onto) {
        Store from = plan;
        if (from == null || busy) return;
        busy = true;
        new Thread(() -> {
            // A grid with room for both.
            Store s = new Store(this, Math.max(from.columns, Prefs.columns(this)), Math.max(from.rows, Prefs.rows(this)));
            s.load(apps());
            for (int i = 0; i < from.pages.size(); i++) {
                if (one >= 0 && i != one) continue;
                Store.Item[] now = s.adopt(from, i);
                if (one >= 0 && onto >= 0 && onto < s.pages.size()) s.pages.set(onto, now);
                else s.pages.add(now);
            }
            for (Store.Item i : s.left) s.add(i);
            runOnUiThread(() -> {
                busy = false;
                if (isDestroyed()) return;
                keep();
                take(s);
            });
        }, "join").start();
    }

    private void undo() {
        SharedPreferences p = Prefs.of(this);
        String was = p.getString("layout-before", "");
        SharedPreferences.Editor e = p.edit().putString(Prefs.DOCK, p.getString("dock-before", "[]")).putInt(Prefs.COLUMNS, p.getInt("columns-before", 4)).putInt(Prefs.ROWS, p.getInt("rows-before", 6)).putInt("layout-columns", p.getInt("layout-columns-before", 4)).putInt("layout-rows", p.getInt("layout-rows-before", 6)).remove("bring").putLong("arranged", System.currentTimeMillis());
        if (was.isEmpty()) e.remove(Prefs.LAYOUT);
        else e.putString(Prefs.LAYOUT, was);
        if (p.contains("icons-before")) e.putString(Prefs.ICONS, p.getString("icons-before", Prefs.NIGHT)).putBoolean(Prefs.LABELS, p.getBoolean("labels-before", true));
        if (p.contains("shelf-before")) e.putString("shelf", p.getString("shelf-before", "[]")).putBoolean("shelf-own", p.getBoolean("own-before", false)).putBoolean(Prefs.FONT, p.getBoolean("font-before", false)).remove("shelf-new");
        e.remove("shelf-before").remove("own-before").remove("font-before").remove("icons-before").remove("labels-before").remove("layout-before").remove("dock-before").remove("columns-before").remove("rows-before").remove("layout-columns-before").remove("layout-rows-before").commit();
        Toast.makeText(this, R.string.copy_back, Toast.LENGTH_SHORT).show();
        home();
    }

    private void home() {
        startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void ready(Store s) {
        if (isDestroyed()) return;
        busy = false;
        plan = s;
        int n = 0, holes = 0, known = 0;
        for (Store.Item[] page : s.pages) for (Store.Item i : page) {
            if (i == null) continue;
            n += i.apps.size();
            if ("hole".equals(i.card) && i.provider == null) holes++;
            if (i.large() && i.provider != null) known++;
        }
        String text = getString(R.string.copy_found, s.pages.size(), n, s.dock.size());
        if (known > 0) text += " " + getString(R.string.copy_known, known);
        if (holes > 0) text += " " + getString(R.string.copy_holes, holes);
        say(text);
        for (View v : new View[] {use, add, onto}) v.setVisibility(View.VISIBLE);
        android.util.Log.i("NewUI", "copied: " + text);
    }

    // ---- asked of the launcher ----

    private void ask() {
        new Thread(() -> {
            for (ComponentName c : launchers()) {
                Set<String> names = new LinkedHashSet<>();
                try {
                    PackageInfo info = getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_PROVIDERS);
                    if (info.providers != null) for (ProviderInfo p : info.providers) if (p.exported && p.authority != null && p.authority.endsWith(".settings")) for (String a : p.authority.split(";")) names.add(a);
                } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                    // The usual name, then.
                }
                names.add(c.getPackageName() + ".settings");
                for (String name : names) {
                    try (Cursor q = getContentResolver().query(Uri.parse("content://" + name + "/favorites"), null, null, null, null)) {
                        Store s = q == null ? null : read(q);
                        if (s == null) continue;
                        runOnUiThread(() -> {
                            if (busy || isDestroyed()) return;
                            ready(s);
                            say(getString(R.string.copy_read) + " " + said.getText());
                        });
                        return;
                    } catch (RuntimeException e) {
                        android.util.Log.i("NewUI", name + " does not answer: " + e.getMessage());
                    }
                }
            }
        }, "ask").start();
    }

    private static int at(Cursor q, String column, int other) {
        int i = q.getColumnIndex(column);
        return i < 0 || q.isNull(i) ? other : q.getInt(i);
    }

    private static String word(Cursor q, String column) {
        int i = q.getColumnIndex(column);
        return i < 0 ? null : q.getString(i);
    }

    /** The table most launchers keep: a row for each thing, with its page, its place and what it lies in. */
    private Store read(Cursor q) {
        Map<String, App> by = new HashMap<>(), of = new HashMap<>();
        for (App a : apps()) {
            by.put(a.id(), a);
            of.putIfAbsent(a.pkg(), a);
        }
        Map<Integer, Store.Item> folders = new HashMap<>();
        List<Object[]> rows = new ArrayList<>();
        int wide = 0, high = 0;
        while (q.moveToNext()) {
            int type = at(q, "itemType", -1), in = at(q, "container", -1);
            Object[] r = {at(q, "_id", -1), type, in, at(q, "screen", 0), at(q, "cellX", 0), at(q, "cellY", 0), at(q, "spanX", 1), at(q, "spanY", 1), word(q, "intent"), word(q, "title"), word(q, "appWidgetProvider")};
            rows.add(r);
            if (in == -100) {
                wide = Math.max(wide, (int) r[4] + Math.max(1, (int) r[6]));
                high = Math.max(high, (int) r[5] + Math.max(1, (int) r[7]));
            }
        }
        if (wide == 0) return null;
        Store s = new Store(this, Math.max(4, Math.min(6, wide)), Math.max(5, Math.min(8, high)));
        java.util.TreeMap<Integer, Integer> pages = new java.util.TreeMap<>();
        for (Object[] r : rows) if ((int) r[2] == -100) pages.put((int) r[3], 0);
        int n = 0;
        for (Integer k : pages.keySet()) pages.put(k, n++);
        for (int i = 0; i < n; i++) s.pages.add(new Store.Item[s.places(i)]);
        java.util.TreeMap<Integer, Store.Item> dock = new java.util.TreeMap<>();
        for (int turn = 0; turn < 2; turn++) for (Object[] r : rows) {  // the folders before what is in them
            int type = (int) r[1], in = (int) r[2];
            boolean inside = in >= 0;
            if (inside != (turn == 1)) continue;
            Store.Item item = null;
            if (type == 2) {
                item = new Store.Item(r[9] == null || ((String) r[9]).isEmpty() ? getString(R.string.apps) : (String) r[9], new ArrayList<>());
                folders.put((int) r[0], item);
            } else if (type == 4 || type == 5) {
                item = new Store.Item("hole", 0, Math.min(s.columns, Math.max(1, (int) r[6])), Math.min(s.rows, Math.max(1, (int) r[7])));
                item.provider = (String) r[10];
            } else if (r[8] != null) {
                App a = null;
                try {
                    Intent i = Intent.parseUri((String) r[8], 0);
                    if (i.getComponent() != null) {
                        a = by.get(i.getComponent().flattenToShortString());
                        if (a == null) a = of.get(i.getComponent().getPackageName());
                    }
                } catch (java.net.URISyntaxException | RuntimeException e) {
                    // Not an app.
                }
                if (a != null) item = new Store.Item(a);
            }
            if (item == null) continue;
            if (inside) {
                Store.Item f = folders.get(in);
                if (f != null) f.apps.addAll(item.apps);
            } else if (in == -100) {
                Store.Item[] page = s.pages.get(pages.get((int) r[3]));
                int place = (int) r[5] * s.columns + (int) r[4];
                // A folder is empty still, and counts as one place all the same.
                if (s.free(page, place, item.w, item.h, null)) page[place] = item;
                else s.add(item);
            } else {
                dock.put((int) r[3] * 10 + (int) r[4], item);
            }
        }
        for (Store.Item i : dock.values()) if (s.dock.size() < Store.DOCK) s.dock.add(i);
        for (Store.Item[] page : s.pages) for (int i = 0; i < page.length; i++) if (page[i] != null && page[i].folder() && page[i].apps.isEmpty()) page[i] = null;
        s.dock.removeIf(i -> i.apps.isEmpty());
        return s;
    }

    private List<App> apps() {
        return Apps.read(this, 48, Prefs.ORIGINAL, 0);
    }

    // ---- found in pictures ----

    private static int[] drawn(Drawable d) {
        Bitmap b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, SIDE, SIDE);
        d.draw(new Canvas(b));
        int[] px = new int[SIDE * SIDE];
        b.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
        return px;
    }

    private static boolean same(int[] a, int[] b) {
        long d = 0;
        for (int i = 0; i < a.length; i += 7) d += Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)) + Math.abs((a[i] & 255) - (b[i] & 255));
        return d / (a.length / 7) < 6;
    }

    private String name(Uri u) {
        try (Cursor q = getContentResolver().query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return q.getString(0);
        } catch (RuntimeException e) {
            // Then by its address.
        }
        return u.toString();
    }

    private void look(List<Uri> pictures) {
        if (pictures.isEmpty() || busy) return;
        busy = true;
        for (View v : new View[] {use, add, onto}) v.setVisibility(View.GONE);
        say(getString(R.string.copy_looking));
        new Thread(() -> {
            Store s = null;
            try {
                s = found(pictures);
            } catch (RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("NewUI", "the pictures were not read", e);
            }
            Store done = s;
            runOnUiThread(() -> {
                busy = false;
                if (isDestroyed()) return;
                if (done == null) say(getString(R.string.copy_none));
                else ready(done);
            });
        }, "pictures").start();
    }

    private static final class Seen {
        final List<Match.Hit> page = new ArrayList<>(), dock = new ArrayList<>();
        int w, h;
    }

    private Store found(List<Uri> pictures) {
        // Screenshots are named by their time: the first page was taken first.
        Map<Uri, String> names = new HashMap<>();
        for (Uri u : pictures) names.put(u, name(u));
        pictures.sort((a, b) -> names.get(a).compareTo(names.get(b)));
        List<App> apps = apps(), who = new ArrayList<>();
        Map<String, App> by = new HashMap<>();
        for (App a : apps) by.put(a.id(), a);
        List<int[]> icons = new ArrayList<>();
        for (LauncherActivityInfo i : getSystemService(LauncherApps.class).getActivityList(null, Process.myUserHandle())) {
            App a = by.get(i.getComponentName().flattenToShortString());
            if (a == null) continue;
            // As the launcher shows it, which may be in a theme's dress, and as the app itself has it.
            List<int[]> looks = new ArrayList<>();
            try { looks.add(drawn(i.getIcon(0))); } catch (RuntimeException e) { /* the next */ }
            try { looks.add(drawn(getPackageManager().getActivityIcon(i.getComponentName()))); } catch (PackageManager.NameNotFoundException | RuntimeException e) { /* the next */ }
            try { looks.add(drawn(a.icon)); } catch (RuntimeException e) { /* none, then */ }
            List<int[]> kept = new ArrayList<>();
            for (int[] l : looks) {
                boolean had = false;
                for (int[] k : kept) had |= same(k, l);
                if (!had) kept.add(l);
            }
            for (int[] l : kept) {
                icons.add(l);
                who.add(a);
            }
        }
        List<Seen> all = new ArrayList<>();
        for (Uri u : pictures.subList(0, Math.min(20, pictures.size()))) {
            Bitmap b;
            try {
                b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (d, info, src) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int wide = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                    if (wide > 1080) d.setTargetSize(info.getSize().getWidth() * 1080 / wide, info.getSize().getHeight() * 1080 / wide);
                });
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("NewUI", "a picture was not read", e);
                continue;
            }
            Seen s = new Seen();
            s.w = b.getWidth();
            s.h = b.getHeight();
            int[] px = new int[s.w * s.h];
            b.copy(Bitmap.Config.ARGB_8888, false).getPixels(px, 0, s.w, 0, 0, s.w, s.h);
            for (Match.Hit t : Match.find(px, s.w, s.h, icons, SIDE, 0.80f)) {
                android.util.Log.i("NewUI", "seen " + who.get(t.icon).name + " " + Math.round(t.x) + " " + Math.round(t.y) + " " + Math.round(t.size) + " " + t.score);
                (t.y > s.h * 0.79f ? s.dock : s.page).add(t);
            }
            // The dock is one line: what lies under or over it belongs to a search bar.
            float line = 0;
            int most = 0;
            for (Match.Hit t : s.dock) {
                int n = 0;
                for (Match.Hit o : s.dock) if (Math.abs(o.y - t.y) < t.size * 0.35f) n++;
                if (n > most) {
                    most = n;
                    line = t.y;
                }
            }
            float dock = line;
            s.dock.removeIf(t -> Math.abs(t.y - dock) >= t.size * 0.35f);
            if (!s.page.isEmpty() || !s.dock.isEmpty()) all.add(s);
        }
        if (all.isEmpty()) return null;
        boolean docked = false;
        for (Seen s : all) docked |= s.dock.size() > 1;
        List<Seen> pages = new ArrayList<>(), folders = new ArrayList<>();
        for (Seen s : all) (docked && s.dock.isEmpty() && s.page.size() > 1 ? folders : pages).add(s);

        int columns = columns(pages);
        Store out = new Store(this, Math.max(4, Math.min(6, columns)), 6);
        Set<App> used = new HashSet<>();
        List<Match.Hit> dock = new ArrayList<>();
        int dockW = 1;
        for (Seen s : pages) if (s.dock.size() > dock.size()) {
            dock = s.dock;
            dockW = s.w;
        }
        dock.sort((a, b) -> Float.compare(a.x, b.x));
        for (Match.Hit t : dock) if (out.dock.size() < Store.DOCK && used.add(who.get(t.icon))) out.dock.add(new Store.Item(who.get(t.icon)));
        List<Store.Item> rest = new ArrayList<>();
        for (Seen s : pages) {
            Store.Item[] page = new Store.Item[out.places(out.pages.size())];
            float[] lines = lines(s, out.rows);
            int last = -1;
            for (Match.Hit t : s.page) {
                int col = Math.max(0, Math.min(out.columns - 1, Math.round((t.x / s.w - 0.5f) * columns / 0.93f + (columns - 1) / 2f)));
                int line = 0;
                for (int k = 0; k < lines.length; k += 2) if (Math.abs(lines[k] - t.y) < t.size * 0.5f) line = (int) lines[k + 1];
                Store.Item i = new Store.Item(who.get(t.icon));
                if (page[line * out.columns + col] == null) page[line * out.columns + col] = i;
                else rest.add(i);
                last = Math.max(last, line);
            }
            out.pages.add(page);
            holes(out, page, last);
        }
        if (out.pages.isEmpty()) out.pages.add(new Store.Item[out.places(0)]);
        for (Store.Item i : rest) out.add(i);
        for (Seen s : folders) {
            s.page.sort((a, b) -> Math.abs(a.y - b.y) > a.size * 0.5f ? Float.compare(a.y, b.y) : Float.compare(a.x, b.x));
            List<App> in = new ArrayList<>();
            for (Match.Hit t : s.page) if (!in.contains(who.get(t.icon))) in.add(who.get(t.icon));
            out.add(new Store.Item(getString(in.get(0).group), in));  // the first single gap: where a folder was not known for one
        }
        return out;
    }

    /** How many columns the old home screen had: those the icons' middles lie best on. */
    private static int columns(List<Seen> pages) {
        int best = 4;
        double least = 1e9;
        for (int n = 4; n <= 6; n++) for (float wide = 0.84f; wide <= 1.0f; wide += 0.01f) {
            double sum = 0;
            int m = 0;
            for (Seen s : pages) for (Match.Hit t : s.page) {
                double at = (t.x / s.w - 0.5) * n / wide + (n - 1) / 2.0, off = (at - Math.round(at)) * wide / n;
                if (Math.round(at) < 0 || Math.round(at) >= n) off = 0.2;
                sum += off * off;
                m++;
            }
            if (m == 0) return 4;
            sum = Math.sqrt(sum / m) + 0.004 * n;  // of two that fit, the simpler
            if (sum < least) {
                least = sum;
                best = n;
            }
        }
        return best;
    }

    /** The heights at which icons lie, each with the row it means. */
    private static float[] lines(Seen s, int rows) {
        List<Float> ys = new ArrayList<>();
        s.page.sort((a, b) -> Float.compare(a.y, b.y));
        for (Match.Hit t : s.page) if (ys.isEmpty() || t.y - ys.get(ys.size() - 1) > t.size * 0.5f) ys.add(t.y);
        float step = s.h * 0.125f;
        for (int i = 1; i < ys.size(); i++) step = Math.min(step, Math.max(s.h * 0.085f, ys.get(i) - ys.get(i - 1)));
        float[] out = new float[ys.size() * 2];
        int before = -1;
        for (int i = 0; i < ys.size(); i++) {
            int line = Math.round((ys.get(i) - s.h * 0.045f - step / 2) / step);
            line = Math.max(before + 1, Math.min(rows - ys.size() + i, line));
            before = Math.min(rows - 1, line);
            out[2 * i] = ys.get(i);
            out[2 * i + 1] = before;
        }
        return out;
    }

    /** Where two or more places side by side are empty above the last app, a widget was. */
    private static void holes(Store s, Store.Item[] page, int last) {
        for (int i = 0; i < last * s.columns; i++) {
            int w = 0, h = 1;
            while (i % s.columns + w < s.columns && s.free(page, i, w + 1, 1, null)) w++;
            if (w == 0) continue;
            while (h < 2 && i / s.columns + h < last && s.free(page, i, w, h + 1, null)) h++;
            if (w * h >= 2) page[i] = new Store.Item("hole", 0, w, h);
        }
    }
}
