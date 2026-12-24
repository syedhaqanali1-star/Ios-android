// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One field for everything on the phone: apps, sums, people, settings, and the web's search where nothing else fits. */
@SuppressLint("ViewConstructor")
final class Search extends FrameLayout {
    interface Host {
        void open(App app);
        void hold(App app, View icon);
        void close();
        List<App> apps();
        void engine();  // another one was chosen
    }

    private static final int PEOPLE = 4;
    private final Ui ui;
    private final Host host;
    private final EditText field;
    private final LinearLayout results;
    private final Map<String, Intent> settings = new LinkedHashMap<>();
    private final ImageView sign;
    private Runnable first;
    private boolean web;  // the Internet, not the phone
    private int asked;

    Search(Ui ui, Host host) {
        super(ui.a);
        this.ui = ui;
        this.host = host;
        String[][] all = {{"Wi-Fi internet network", Settings.ACTION_WIFI_SETTINGS}, {"Bluetooth headphones", Settings.ACTION_BLUETOOTH_SETTINGS},
            {"Display brightness dark mode", Settings.ACTION_DISPLAY_SETTINGS}, {"Sound volume ringtone vibration", Settings.ACTION_SOUND_SETTINGS},
            {"Battery power saving", Intent.ACTION_POWER_USAGE_SUMMARY}, {"Storage space", Settings.ACTION_INTERNAL_STORAGE_SETTINGS},
            {"Apps uninstall", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS}, {"Location GPS", Settings.ACTION_LOCATION_SOURCE_SETTINGS},
            {"Security lock fingerprint password", Settings.ACTION_SECURITY_SETTINGS}, {"Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS},
            {"Date and time", Settings.ACTION_DATE_SETTINGS}, {"Language keyboard", Settings.ACTION_LOCALE_SETTINGS},
            {"Airplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS}, {"About phone software", Settings.ACTION_DEVICE_INFO_SETTINGS}};
        for (String[] s : all) settings.put(s[0], new Intent(s[1]));

        LinearLayout col = ui.column();
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(18), 0, ui.dp(10), 0);
        ui.clear(bar, 28);
        sign = new ImageView(ui.a);
        sign.setOnClickListener(v -> { if (web) pick(ui, this::chosen); });
        bar.addView(sign, Ui.at(ui.dp(24), ui.dp(24)));
        field = ui.style(new EditText(ui.a), "", 18, ui.t.ink);
        field.setHint(R.string.search_all);
        field.setHintTextColor(ui.t.faint);
        field.setBackground(null);
        field.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setOnEditorActionListener((v, id, e) -> {
            if (first != null && (e == null || e.getAction() == android.view.KeyEvent.ACTION_DOWN)) first.run();
            return true;
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { fill(); }
        });
        bar.addView(field, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
        TextView close = ui.text(ui.a.getString(R.string.close), 15, ui.t.accent);
        close.setTypeface(ui.bold);
        close.setGravity(Gravity.CENTER);
        close.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        close.setOnClickListener(v -> host.close());
        bar.addView(close, Ui.at(Ui.WRAP, Ui.FULL));
        col.addView(bar, Ui.at(Ui.FULL, ui.dp(56), ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(8)));
        ScrollView scroll = new ScrollView(ui.a);
        scroll.setVerticalScrollBarEnabled(false);
        results = ui.column();
        results.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(24));
        scroll.addView(results);
        scroll.setFillViewport(true);
        results.setOnClickListener(v -> host.close());
        col.addView(scroll, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        addView(col, new LayoutParams(Ui.FULL, Ui.FULL));
        setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
    }

    /** On the phone, or on the Internet. */
    void start(String text, boolean web) {
        this.web = web;
        dress();
        field.setText(text);
        field.setSelection(field.length());
        field.requestFocus();
        fill();
        ui.a.getSystemService(InputMethodManager.class).showSoftInput(field, 0);
    }

    private void dress() {
        sign.setTag(null);
        if (web) {
            Engines.sign(ui.a, Engines.now(ui.a), sign);
            field.setHint(ui.a.getString(R.string.search_with, Engines.now(ui.a).name));
            sign.setContentDescription(ui.a.getString(R.string.engine));
        } else {
            android.graphics.drawable.Drawable glass = ui.a.getDrawable(R.drawable.ic_search).mutate();
            glass.setTint(ui.t.accent);
            sign.setImageDrawable(glass);
            sign.setContentDescription(null);
            field.setHint(R.string.search_all);
        }
    }

    private void chosen() {
        dress();
        host.engine();
        fill();
    }

    /** All engines with their signs, for one to be chosen. */
    static void pick(Ui ui, Runnable then) {
        LinearLayout list = ui.column();
        list.setPadding(0, ui.dp(12), 0, ui.dp(12));
        android.app.Dialog[] d = new android.app.Dialog[1];
        TextView head = ui.text(ui.a.getString(R.string.engine), 20, ui.t.ink);
        head.setTypeface(ui.bold);
        head.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(10));
        list.addView(head);
        for (Engines.Engine e : Engines.all(ui.a)) {
            LinearLayout row = ui.row();
            row.setBackground(ui.ripple());
            row.setPadding(ui.dp(24), 0, ui.dp(24), 0);
            ImageView v = new ImageView(ui.a);
            Engines.sign(ui.a, e, v);
            row.addView(v, Ui.at(ui.dp(30), ui.dp(30), 0, 0, ui.dp(18), 0));
            boolean on = e.key.equals(Engines.now(ui.a).key);
            TextView name = ui.text(e.name, 17, on ? ui.t.accent : ui.t.ink);
            if (on) name.setTypeface(ui.bold);
            row.addView(name, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            if (on) row.addView(ui.text("\u2713", 18, ui.t.accent));
            if (e.own()) {
                TextView off = ui.text(ui.a.getString(R.string.remove), 13, ui.t.faint);
                off.setGravity(Gravity.CENTER);
                off.setPadding(ui.dp(16), 0, 0, 0);
                off.setOnClickListener(x -> {
                    Engines.remove(ui.a, e);
                    d[0].dismiss();
                    then.run();
                });
                row.addView(off, Ui.at(Ui.WRAP, Ui.FULL));
            }
            row.setOnClickListener(x -> {
                Prefs.of(ui.a).edit().putString(Prefs.ENGINE, e.key).apply();
                d[0].dismiss();
                then.run();
            });
            list.addView(row, Ui.at(Ui.FULL, ui.dp(54)));
        }
        TextView add = ui.text("+   " + ui.a.getString(R.string.engine_add), 17, ui.t.accent);
        add.setTypeface(ui.bold);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setPadding(ui.dp(30), 0, ui.dp(24), 0);
        add.setBackground(ui.ripple());
        add.setOnClickListener(x -> {
            d[0].dismiss();
            own(ui, then);
        });
        list.addView(add, 1, Ui.at(Ui.FULL, ui.dp(54)));
        d[0] = ui.sheet(list, ui.dp(360), Gravity.BOTTOM);
    }

    /** An engine of the user's own: its name, and the link of any search made with it. */
    private static void own(Ui ui, Runnable then) {
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(22), ui.dp(20), ui.dp(22), ui.dp(18));
        TextView head = ui.text(ui.a.getString(R.string.engine_add), 18, ui.t.ink);
        head.setTypeface(ui.bold);
        box.addView(head);
        EditText name = entry(ui, R.string.engine_name), link = entry(ui, R.string.engine_link);
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(name, Ui.at(Ui.FULL, ui.dp(50), 0, ui.dp(14), 0, 0));
        box.addView(link, Ui.at(Ui.FULL, ui.dp(50), 0, ui.dp(10), 0, ui.dp(12)));
        TextView how = ui.text(ui.a.getString(R.string.engine_how), 13, ui.t.faint);
        how.setSingleLine(false);
        how.setLineSpacing(0, 1.15f);
        box.addView(how);
        TextView go = ui.text(ui.a.getString(R.string.engine_save), 16, ui.t.light ? 0xFFFFFFFF : 0xFF10131A);
        go.setTypeface(ui.bold);
        go.setGravity(Gravity.CENTER);
        ui.lit(go, 24);
        ui.press(go);
        box.addView(go, Ui.at(Ui.FULL, ui.dp(48), 0, ui.dp(16), 0, 0));
        android.app.Dialog d = ui.sheet(box, ui.dp(360), Gravity.CENTER);
        go.setOnClickListener(v -> {
            String form = Engines.form(link.getText().toString());
            if (form == null) {
                android.widget.Toast.makeText(ui.a, R.string.engine_bad, android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            String called = name.getText().toString().trim(), host = String.valueOf(Uri.parse(form).getHost()).replaceFirst("^www\\.", "");
            Engines.add(ui.a, called.isEmpty() ? host : called, form);
            d.dismiss();
            then.run();
        });
        name.requestFocus();
    }

    private static EditText entry(Ui ui, int hint) {
        EditText f = ui.style(new EditText(ui.a), "", 16, ui.t.ink);
        f.setHint(hint);
        f.setHintTextColor(ui.t.faint);
        f.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        ui.clear(f, 24);
        return f;
    }

    void stop() {
        ui.a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.clearFocus();
    }

    /** The apps a text finds: those that start with it, then those with a word that does, then the rest. */
    static List<App> find(List<App> apps, String wanted) {
        List<App> a = new ArrayList<>(), b = new ArrayList<>(), c = new ArrayList<>();
        for (App app : apps) {
            if (app.key.startsWith(wanted)) a.add(app);
            else if (app.key.contains(" " + wanted)) b.add(app);
            else if (app.key.contains(wanted)) c.add(app);
        }
        a.addAll(b);
        a.addAll(c);
        return a;
    }

    private void net() {
        String typed = field.getText().toString().trim();
        int turn = ++asked;
        engines();
        if (typed.isEmpty()) {
            List<String> old = Engines.recent(ui.a);
            if (old.isEmpty()) return;
            LinearLayout card = card(R.string.recent);
            for (String s : old) line(card, R.drawable.ic_recent, s, () -> Engines.go(ui, s));
            line(card, R.drawable.ic_info, ui.a.getString(R.string.recent_clear), () -> {
                Engines.forget(ui.a);
                fill();
            });
            return;
        }
        first = () -> Engines.go(ui, typed);
        LinearLayout card = card(R.string.web);
        line(card, R.drawable.ic_search, ui.a.getString(R.string.search_engine, Engines.now(ui.a).name, typed), first);
        field.postDelayed(() -> {
            if (turn != asked || !web) return;
            Engines.suggest(ui.a, typed, all -> {
                if (turn != asked || !web) return;
                for (String s : all) line(card, R.drawable.ic_search, s, () -> Engines.go(ui, s));
            });
        }, 180);
    }

    /** The engines side by side, the chosen one lit. */
    private void engines() {
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(ui.a);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = ui.row();
        List<Engines.Engine> all = Engines.all(ui.a);
        Engines.Engine now = Engines.now(ui.a);
        all.sort((x, y) -> Boolean.compare(y.key.equals(now.key), x.key.equals(now.key)));
        for (Engines.Engine e : all) {
            boolean on = e.key.equals(Engines.now(ui.a).key);
            LinearLayout chip = ui.row();
            chip.setPadding(ui.dp(12), 0, ui.dp(16), 0);
            if (on) ui.lit(chip, 21);
            else ui.clear(chip, 21);
            ui.press(chip);
            ImageView v = new ImageView(ui.a);
            Engines.sign(ui.a, e, v);
            chip.addView(v, Ui.at(ui.dp(22), ui.dp(22), 0, 0, ui.dp(9), 0));
            TextView name = ui.text(e.name, 14, on ? ui.t.light ? 0xFFFFFFFF : 0xFF10131A : ui.t.ink);
            if (on) name.setTypeface(ui.bold);
            chip.addView(name);
            chip.setOnClickListener(x -> {
                Prefs.of(ui.a).edit().putString(Prefs.ENGINE, e.key).apply();
                chosen();
            });
            row.addView(chip, Ui.at(Ui.WRAP, ui.dp(42), 0, 0, ui.dp(8), 0));
        }
        TextView more = ui.text("+", 20, ui.t.ink);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(ui.a.getString(R.string.engine_add));
        ui.clear(more, 21);
        ui.press(more);
        more.setOnClickListener(x -> own(ui, this::chosen));
        row.addView(more, Ui.at(ui.dp(42), ui.dp(42)));
        scroll.addView(row);
        results.addView(scroll, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(4), 0, ui.dp(8)));
    }

    private void fill() {
        results.removeAllViews();
        first = null;
        if (web) {
            net();
            return;
        }
        String typed = field.getText().toString().trim(), wanted = typed.toLowerCase(Locale.getDefault());
        List<App> apps = new ArrayList<>(host.apps());
        if (wanted.isEmpty()) {
            SharedPreferences uses = Prefs.uses(ui.a);
            apps.sort((x, y) -> Integer.compare(uses.getInt(y.id(), 0), uses.getInt(x.id(), 0)));
            grid(R.string.often, apps.subList(0, Math.min(8, apps.size())));
            return;
        }
        String sum = Sum.of(typed);
        if (sum != null) {
            LinearLayout card = card(R.string.result);
            TextView v = ui.text("= " + sum, 34, ui.t.ink);
            v.setTypeface(ui.medium);
            v.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(16));
            card.addView(v);
            card.setOnClickListener(x -> {
                ui.a.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("sum", sum));
                android.widget.Toast.makeText(ui.a, R.string.copied, android.widget.Toast.LENGTH_SHORT).show();
            });
            first = card::performClick;
        }
        List<App> found = find(apps, wanted);
        if (!found.isEmpty()) {
            if (first == null) first = () -> host.open(found.get(0));
            grid(R.string.apps, found.subList(0, Math.min(8, found.size())));
        }
        people(typed);
        LinearLayout card = null;
        for (Map.Entry<String, Intent> s : settings.entrySet()) {
            if (wanted.length() < 2 || !(" " + s.getKey().toLowerCase(Locale.ROOT)).contains(" " + wanted)) continue;
            if (card == null) card = card(R.string.settings);
            String name = s.getKey();
            line(card, R.drawable.ic_info, name.startsWith("About") || name.startsWith("Date") || name.startsWith("Air") ? name : name.split(" ")[0], () -> ui.go(s.getValue()));
        }
        card = card(R.string.web);
        Runnable go = () -> Engines.go(ui, typed);
        line(card, R.drawable.ic_search, ui.a.getString(R.string.search_engine, Engines.now(ui.a).name, typed), go);
        if (first == null) first = go;
    }

    private LinearLayout card(int title) {
        LinearLayout card = ui.column();
        ui.clear(card, 24);
        TextView head = ui.text(ui.a.getString(title), 13, ui.t.accent);
        head.setTypeface(ui.bold);
        head.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(8));
        card.addView(head);
        results.addView(card, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(6), 0, ui.dp(6)));
        return card;
    }

    private void line(LinearLayout card, int icon, String name, Runnable go) {
        LinearLayout row = ui.row();
        row.setBackground(ui.ripple());
        row.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        row.addView(ui.icon(icon, ui.t.faint, 0), Ui.at(ui.dp(18), ui.dp(18), 0, 0, ui.dp(14), 0));
        row.addView(ui.text(name, 16, ui.t.ink), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        row.setOnClickListener(v -> go.run());
        card.addView(row, Ui.at(Ui.FULL, ui.dp(50)));
    }

    private void grid(int title, List<App> apps) {
        LinearLayout card = card(title), row = null;
        for (int i = 0; i < (apps.size() + 3) / 4 * 4; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(ui.a);
                card.addView(row, Ui.at(Ui.FULL, Ui.WRAP));
            }
            LinearLayout cell = ui.column();
            if (i < apps.size()) {
                App app = apps.get(i);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, ui.dp(6), 0, ui.dp(12));
                ImageView v = new ImageView(ui.a);
                v.setImageDrawable(app.icon);
                cell.addView(v, Ui.at(ui.dp(54), ui.dp(54)));
                TextView name = ui.text(app.name, 12, ui.t.ink);
                name.setGravity(Gravity.CENTER);
                name.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), 0);
                cell.addView(name, Ui.at(Ui.FULL, Ui.WRAP));
                ui.press(cell);
                cell.setOnClickListener(x -> host.open(app));
                cell.setOnLongClickListener(x -> { host.hold(app, v); return true; });
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
    }

    /** Names in the phone's contacts, where the user has allowed that. They are looked up here and go nowhere. */
    private void people(String typed) {
        if (typed.length() < 2) return;
        if (ui.a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return;
        LinearLayout card = null;
        Uri from = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(typed));
        try (Cursor c = ui.a.getContentResolver().query(from, new String[] {ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY}, null, null, null)) {
            for (int i = 0; c != null && i < PEOPLE && c.moveToNext(); i++) {
                if (card == null) card = card(R.string.people);
                Uri who = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1));
                line(card, R.drawable.ic_home, String.valueOf(c.getString(2)), () -> ui.go(new Intent(Intent.ACTION_VIEW, who)));
            }
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "no contacts", e);
        }
    }
}
