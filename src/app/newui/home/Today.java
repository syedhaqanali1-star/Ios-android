// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The page left of the first: cards, and any widgets of the phone's apps. */
@SuppressLint("ViewConstructor")
final class Today extends ScrollView {
    static final int BIND = 21, CONFIGURE = 22;
    private static final int HOST = 7001;

    private final Ui ui;
    private final AppWidgetHost host;
    private final AppWidgetManager manager;
    private final LinearLayout list;
    private int pending = -1;

    Today(Ui ui) {
        super(ui.a);
        this.ui = ui;
        host = new AppWidgetHost(ui.a.getApplicationContext(), HOST);
        manager = AppWidgetManager.getInstance(ui.a);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        list = ui.column();
        list.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(20));
        addView(list);
    }

    void start() {
        try {
            host.startListening();
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "widgets do not listen", e);
        }
        fill();
    }

    void stop() {
        try {
            host.stopListening();
        } catch (RuntimeException e) {
            // It was not listening.
        }
    }

    private List<Integer> ids() {
        List<Integer> out = new ArrayList<>();
        for (String s : Prefs.text(ui.a, Prefs.WIDGETS).split(",")) if (!s.isEmpty()) out.add(Integer.parseInt(s));
        return out;
    }

    private void keep(List<Integer> ids) {
        StringBuilder s = new StringBuilder();
        for (int id : ids) s.append(s.length() == 0 ? "" : ",").append(id);
        Prefs.of(ui.a).edit().putString(Prefs.WIDGETS, s.toString()).apply();
        fill();
    }

    private void fill() {
        list.removeAllViews();
        TextView head = ui.text(ui.a.getString(R.string.today), 30, ui.t.over);
        head.setTypeface(ui.bold);
        head.setPadding(ui.dp(6), ui.dp(8), 0, ui.dp(8));
        list.addView(head);
        put(new Playing(ui));
        put(Cards.month(ui));
        put(Cards.phone(ui));
        for (int id : ids()) widget(id);
        put(Cards.note(ui));
        TextView add = ui.text(ui.a.getString(R.string.add_widget), 15, ui.t.ink);
        add.setTypeface(ui.bold);
        add.setGravity(Gravity.CENTER);
        ui.clear(add, 24);
        ui.press(add);
        add.setOnClickListener(v -> choose());
        list.addView(add, Ui.at(Ui.FULL, ui.dp(48), 0, ui.dp(7), 0, 0));
    }

    private void put(View v) {
        list.addView(v, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(7), 0, ui.dp(7)));
    }

    // ---- the widgets of other apps ----

    private void widget(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) return;  // its app is gone
        LinearLayout card = ui.column();
        ui.clear(card, 26);
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), 0);
        try {
            AppWidgetHostView v = host.createView(ui.a.getApplicationContext(), id, info);
            float density = getResources().getDisplayMetrics().density;
            int high = Math.max(ui.dp(90), Math.min(ui.dp(400), info.minHeight + ui.dp(24)));
            int w = Math.round(getResources().getDisplayMetrics().widthPixels / density) - 48, h = Math.round(high / density);
            v.updateAppWidgetSize(new Bundle(), w, h, w, h);
            card.addView(v, Ui.at(Ui.FULL, high));
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "a widget failed", e);
            return;
        }
        LinearLayout foot = ui.row();
        foot.setPadding(ui.dp(12), 0, ui.dp(4), 0);
        foot.addView(ui.text(info.loadLabel(ui.a.getPackageManager()), 12, ui.t.faint), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView off = ui.text(ui.a.getString(R.string.remove), 12, ui.t.accent);
        off.setGravity(Gravity.CENTER);
        off.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        off.setOnClickListener(v -> {
            host.deleteAppWidgetId(id);
            List<Integer> ids = ids();
            ids.remove(Integer.valueOf(id));
            keep(ids);
        });
        foot.addView(off, Ui.at(Ui.WRAP, Ui.FULL));
        card.addView(foot, Ui.at(Ui.FULL, ui.dp(34)));
        put(card);
    }

    private void choose() {
        List<AppWidgetProviderInfo> all = new ArrayList<>();
        for (AppWidgetProviderInfo i : manager.getInstalledProviders())
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0) all.add(i);
        java.text.Collator order = java.text.Collator.getInstance();
        android.content.pm.PackageManager pm = ui.a.getPackageManager();
        all.sort((x, y) -> order.compare(app(x) + x.loadLabel(pm), app(y) + y.loadLabel(pm)));
        LinearLayout rows = ui.column();
        rows.setPadding(0, ui.dp(14), 0, ui.dp(14));
        Dialog[] d = new Dialog[1];
        String last = null;
        for (AppWidgetProviderInfo i : all) {
            String app = app(i);
            if (!app.equals(last)) {
                TextView head = ui.text(app, 13, ui.t.accent);
                head.setTypeface(ui.bold);
                head.setPadding(ui.dp(22), ui.dp(14), ui.dp(22), ui.dp(4));
                rows.addView(head);
                last = app;
            }
            LinearLayout row = ui.row();
            row.setPadding(ui.dp(22), ui.dp(7), ui.dp(22), ui.dp(7));
            row.setBackground(ui.ripple());
            ImageView icon = new ImageView(ui.a);
            Drawable seen = null;
            try {
                seen = i.loadPreviewImage(ui.a, 0);
                if (seen == null) seen = i.loadIcon(ui.a, 0);
            } catch (RuntimeException e) {
                // It goes without a picture.
            }
            icon.setImageDrawable(seen);
            row.addView(icon, Ui.at(ui.dp(64), ui.dp(48), 0, 0, ui.dp(14), 0));
            row.addView(ui.text(i.loadLabel(pm), 16, ui.t.ink), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            row.setOnClickListener(v -> {
                d[0].dismiss();
                add(i);
            });
            rows.addView(row);
        }
        if (all.isEmpty()) rows.addView(ui.text(ui.a.getString(R.string.no_widgets), 16, ui.t.ink));
        d[0] = ui.sheet(rows, ui.dp(380), Gravity.CENTER);
    }

    private String app(AppWidgetProviderInfo i) {
        try {
            android.content.pm.PackageManager pm = ui.a.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(i.provider.getPackageName(), 0)).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return i.provider.getPackageName();
        }
    }

    @SuppressWarnings("deprecation")
    private void add(AppWidgetProviderInfo i) {
        pending = host.allocateAppWidgetId();
        if (manager.bindAppWidgetIdIfAllowed(pending, i.getProfile(), i.provider, null)) {
            bound();
            return;
        }
        // Android asks the user, once, whether this home screen may show widgets.
        ui.a.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, i.getProfile()), BIND);
    }

    private void bound() {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(pending);
        if (info != null && info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(ui.a, pending, 0, CONFIGURE, null);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                // It does without.
            }
        }
        done();
    }

    private void done() {
        List<Integer> ids = ids();
        ids.add(pending);
        pending = -1;
        keep(ids);
    }

    void result(int request, int result) {
        if (pending < 0) return;
        if (result != Activity.RESULT_OK) {
            host.deleteAppWidgetId(pending);
            pending = -1;
        } else if (request == BIND) {
            bound();
        } else {
            done();
        }
    }
}
