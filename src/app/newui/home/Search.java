// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.SearchManager;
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
    }

    private static final int PEOPLE = 4;
    private final Ui ui;
    private final Host host;
    private final EditText field;
    private final LinearLayout results;
    private final Map<String, Intent> settings = new LinkedHashMap<>();
    private Runnable first;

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
        bar.addView(ui.icon(R.drawable.ic_search, ui.t.accent, 0), Ui.at(ui.dp(19), ui.dp(19)));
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

    void start(String text) {
        field.setText(text);
        field.setSelection(field.length());
        field.requestFocus();
        fill();
        ui.a.getSystemService(InputMethodManager.class).showSoftInput(field, 0);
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

    private void fill() {
        results.removeAllViews();
        first = null;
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
        Runnable web = () -> ui.go(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, typed));
        line(card, R.drawable.ic_search, ui.a.getString(R.string.search_web, typed), web);
        if (first == null) first = web;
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
