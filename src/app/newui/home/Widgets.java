// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The widgets of the phone's apps: which there are, how one is added, and its view. */
final class Widgets {
    static final int BIND = 21, CONFIGURE = 22;
    private static final int HOST = 7001;

    private final Ui ui;
    private final AppWidgetHost host;
    private final AppWidgetManager manager;
    private int pending = -1;
    private IntConsumer then;

    Widgets(Ui ui) {
        this.ui = ui;
        host = new AppWidgetHost(ui.a.getApplicationContext(), HOST);
        manager = AppWidgetManager.getInstance(ui.a);
    }

    void start() {
        try {
            host.startListening();
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "widgets do not listen", e);
        }
    }

    void stop() {
        try {
            host.stopListening();
        } catch (RuntimeException e) {
            // It was not listening.
        }
    }

    /** One is being added. */
    boolean busy() {
        return pending >= 0;
    }

    AppWidgetProviderInfo info(int id) {
        return manager.getAppWidgetInfo(id);
    }

    void delete(int id) {
        host.deleteAppWidgetId(id);
    }

    /** The widget itself, for a place of this size; null where its app is gone. */
    AppWidgetHostView view(int id, int w, int h) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) return null;
        try {
            AppWidgetHostView v = host.createView(ui.a.getApplicationContext(), id, info);
            v.setPadding(0, 0, 0, 0);
            float density = ui.a.getResources().getDisplayMetrics().density;
            int dw = Math.round(w / density), dh = Math.round(h / density);
            v.updateAppWidgetSize(new Bundle(), dw, dh, dw, dh);
            return v;
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "a widget failed", e);
            return null;
        }
    }

    /** How many places a widget wants of a grid with places of this size. */
    int[] size(AppWidgetProviderInfo i, float w, float h, int columns, int rows) {
        if (android.os.Build.VERSION.SDK_INT >= 31 && i.targetCellWidth > 0 && i.targetCellHeight > 0)
            return new int[] {Math.min(columns, i.targetCellWidth), Math.min(rows, i.targetCellHeight)};
        return new int[] {Math.max(1, Math.min(columns, (int) Math.ceil(i.minWidth / w))), Math.max(1, Math.min(rows, (int) Math.ceil(i.minHeight / h)))};
    }

    AppWidgetProviderInfo find(String provider) {
        ComponentName c = provider == null ? null : ComponentName.unflattenFromString(provider);
        for (AppWidgetProviderInfo i : manager.getInstalledProviders()) if (i.provider.equals(c)) return i;
        return null;
    }

    /** Whether a widget must be set up before it shows; some may be, but need not. */
    private static boolean asks(AppWidgetProviderInfo i) {
        int may = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE | (android.os.Build.VERSION.SDK_INT >= 31 ? AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL : 4);
        return i.configure != null && (i.widgetFeatures & may) != may;
    }

    /** Adds a widget where Android lets this home screen do so without asking; its number, else 0. */
    int quietly(AppWidgetProviderInfo i) {
        int id = host.allocateAppWidgetId();
        if (!asks(i) && manager.bindAppWidgetIdIfAllowed(id, i.getProfile(), i.provider, null)) return id;
        host.deleteAppWidgetId(id);
        return 0;
    }

    /** All widgets by app, under this app's own cards where they are wanted. */
    void choose(CharSequence title, Consumer<String> cards, Consumer<AppWidgetProviderInfo> then) {
        List<AppWidgetProviderInfo> all = new ArrayList<>();
        for (AppWidgetProviderInfo i : manager.getInstalledProviders())
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0) all.add(i);
        java.text.Collator order = java.text.Collator.getInstance();
        android.content.pm.PackageManager pm = ui.a.getPackageManager();
        all.sort((x, y) -> order.compare(app(x) + x.loadLabel(pm), app(y) + y.loadLabel(pm)));
        LinearLayout rows = ui.column();
        rows.setPadding(0, ui.dp(14), 0, ui.dp(14));
        Dialog[] d = new Dialog[1];
        TextView over = ui.text(title, 18, ui.t.ink);
        over.setTypeface(ui.bold);
        over.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), ui.dp(6));
        rows.addView(over);
        if (cards != null) {
            TextView own = ui.text(ui.a.getString(R.string.app_name), 13, ui.t.accent);
            own.setTypeface(ui.bold);
            own.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(4));
            rows.addView(own);
            for (int k = 0; k < Top.KINDS.length; k++) {
                String kind = Top.KINDS[k];
                TextView v = ui.text(ui.a.getString(Top.NAMES[k]) + "   " + Top.SIZES[k][0] + " \u00D7 " + Top.SIZES[k][1], 16, ui.t.ink);
                v.setGravity(Gravity.CENTER_VERTICAL);
                v.setPadding(ui.dp(22), 0, ui.dp(22), 0);
                v.setBackground(ui.ripple());
                v.setOnClickListener(x -> {
                    d[0].dismiss();
                    cards.accept(kind);
                });
                rows.addView(v, Ui.at(Ui.FULL, ui.dp(46)));
            }
        }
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
                then.accept(i);
            });
            rows.addView(row);
        }
        if (all.isEmpty()) rows.addView(ui.text(ui.a.getString(R.string.no_widgets), 16, ui.t.ink));
        d[0] = ui.sheet(rows, ui.dp(380), Gravity.CENTER);
    }

    String app(AppWidgetProviderInfo i) {
        try {
            android.content.pm.PackageManager pm = ui.a.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(i.provider.getPackageName(), 0)).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return i.provider.getPackageName();
        }
    }

    @SuppressWarnings("deprecation")
    void add(AppWidgetProviderInfo i, IntConsumer then) {
        this.then = then;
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
        if (info != null && asks(info)) {
            try {
                Bundle how = null;
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    // The page belongs to the widget's app; since Android 14 who opens it must say that it may be opened.
                    how = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
                }
                host.startAppWidgetConfigureActivityForResult(ui.a, pending, 0, CONFIGURE, how);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                // It does without.
            }
        }
        done();
    }

    private void done() {
        int id = pending;
        pending = -1;
        android.util.Log.i("NewUI", "a widget was added");
        then.accept(id);
    }

    void result(int request, int result) {
        if (pending < 0) return;
        if (result != Activity.RESULT_OK) {
            host.deleteAppWidgetId(pending);
            pending = -1;
            android.util.Log.i("NewUI", "a widget was not added: " + request);
        } else if (request == BIND) {
            bound();
        } else {
            done();
        }
    }
}
