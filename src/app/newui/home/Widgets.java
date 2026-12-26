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
        rows.setPadding(ui.dp(14), ui.dp(16), ui.dp(14), ui.dp(14));
        rows.setMinimumHeight(ui.a.getResources().getDisplayMetrics().heightPixels * 3 / 4);
        Dialog[] d = new Dialog[1];
        TextView over = ui.text(title, 20, ui.t.ink);
        over.setTypeface(ui.bold);
        over.setGravity(Gravity.CENTER);
        over.setPadding(0, ui.dp(6), 0, ui.dp(14));
        rows.addView(over);
        if (cards != null) {
            Drawable own = null;
            try {
                own = pm.getApplicationIcon(ui.a.getPackageName());
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                // This very app is there.
            }
            group(rows, own, ui.a.getString(R.string.app_name), Top.KINDS.length, true, tiles -> {
                for (int k = 0; k < Top.KINDS.length; k++) {
                    String kind = Top.KINDS[k];
                    ImageView sign = ui.icon(SIGNS[k], ui.t.accent, 0);
                    tile(tiles, sign, ui.dp(34), ui.a.getString(Top.NAMES[k]), Top.SIZES[k][0], Top.SIZES[k][1], () -> {
                        d[0].dismiss();
                        cards.accept(kind);
                    });
                }
            });
        }
        android.util.DisplayMetrics m = ui.a.getResources().getDisplayMetrics();
        int columns = Prefs.columns(ui.a), lines = Prefs.rows(ui.a);
        float w = (m.widthPixels - 2f * ui.dp(10)) / columns, h = m.heightPixels * 0.74f / lines;
        for (int from = 0; from < all.size();) {
            int to = from + 1;
            String name = app(all.get(from)), pkg = all.get(from).provider.getPackageName();
            while (to < all.size() && app(all.get(to)).equals(name)) to++;
            List<AppWidgetProviderInfo> of = all.subList(from, to);
            Drawable icon = null;
            try {
                icon = pm.getApplicationIcon(pkg);
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                // It goes without a picture.
            }
            // The previews are drawn only as an app is opened: all at once would take long.
            group(rows, icon, name, of.size(), false, tiles -> {
                for (AppWidgetProviderInfo i : of) {
                    ImageView seen = new ImageView(ui.a);
                    try {
                        Drawable p = i.loadPreviewImage(ui.a, 0);
                        seen.setImageDrawable(p == null ? i.loadIcon(ui.a, 0) : p);
                    } catch (RuntimeException e) {
                        // It goes without a picture.
                    }
                    int[] size = size(i, w, h, columns, lines);
                    tile(tiles, seen, Ui.FULL, i.loadLabel(pm), size[0], size[1], () -> {
                        d[0].dismiss();
                        then.accept(i);
                    });
                }
            });
            from = to;
        }
        if (all.isEmpty()) rows.addView(ui.text(ui.a.getString(R.string.no_widgets), 16, ui.t.ink));
        d[0] = ui.sheet(rows, ui.dp(400), Gravity.BOTTOM);
    }

    private static final int[] SIGNS = {R.drawable.ic_alarm, R.drawable.ic_spark, R.drawable.ic_apps, R.drawable.ic_sun, R.drawable.ic_bolt, R.drawable.ic_search, R.drawable.ic_month};

    /** An app with its widgets under it, which come out as it is tapped. */
    private void group(LinearLayout rows, Drawable icon, CharSequence name, int count, boolean open, Consumer<LinearLayout> fill) {
        LinearLayout box = ui.column();
        ui.clear(box, 24);
        LinearLayout head = ui.row(), tiles = ui.column();
        String many = ui.a.getResources().getQuantityString(R.plurals.widgets_of, count, count);
        head.setPadding(ui.dp(14), 0, ui.dp(16), 0);
        head.setBackground(ui.ripple());
        head.setContentDescription(name + ", " + many);
        ImageView i = new ImageView(ui.a);
        i.setImageDrawable(icon);
        head.addView(i, Ui.at(ui.dp(38), ui.dp(38), 0, 0, ui.dp(14), 0));
        LinearLayout words = ui.column();
        TextView t = ui.text(name, 16, ui.t.ink), n = ui.text(many, 13, ui.t.faint);
        t.setTypeface(ui.bold);
        n.setPadding(0, ui.dp(4), 0, 0);
        words.addView(t);
        words.addView(n);
        head.addView(words, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ImageView more = ui.icon(R.drawable.ic_down, ui.t.faint, 0);
        head.addView(more, Ui.at(ui.dp(20), ui.dp(20)));
        box.addView(head, Ui.at(Ui.FULL, ui.dp(64)));
        tiles.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(10));
        tiles.setVisibility(View.GONE);
        box.addView(tiles);
        head.setOnClickListener(v -> {
            boolean on = tiles.getVisibility() != View.VISIBLE;
            if (on && tiles.getChildCount() == 0) fill.accept(tiles);
            tiles.setVisibility(on ? View.VISIBLE : View.GONE);
            more.animate().rotation(on ? 180 : 0).setDuration(180).start();
        });
        if (open) head.performClick();
        rows.addView(box, Ui.at(Ui.FULL, Ui.WRAP, 0, 0, 0, ui.dp(9)));
    }

    /** One widget: how it looks, its name and how many places it takes. Two in a row. */
    private void tile(LinearLayout tiles, ImageView seen, int size, CharSequence name, int w, int h, Runnable go) {
        LinearLayout row = tiles.getChildCount() == 0 ? null : (LinearLayout) tiles.getChildAt(tiles.getChildCount() - 1);
        if (row == null || row.getTag() != null) {
            row = ui.row();
            row.setGravity(Gravity.TOP);
            tiles.addView(row, Ui.at(Ui.FULL, Ui.WRAP));
            row.addView(ui.space(0, 1, 1));
            row.addView(ui.space(0, 1, 1));
        }
        int side = ((View) row.getChildAt(0)).getTag() == null ? 0 : 1;
        LinearLayout v = ui.column();
        v.setTag(name);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(9));
        android.widget.FrameLayout pane = new android.widget.FrameLayout(ui.a);
        ui.clear(pane, 20);
        seen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        android.widget.FrameLayout.LayoutParams in = new android.widget.FrameLayout.LayoutParams(size, size, Gravity.CENTER);
        if (size == Ui.FULL) in.setMargins(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        pane.addView(seen, in);
        v.addView(pane, Ui.at(Ui.FULL, ui.dp(size == Ui.FULL ? 112 : 72)));
        TextView t = ui.text(name, 14, ui.t.ink), s = ui.text(w + " \u00D7 " + h, 12, ui.t.faint);
        t.setPadding(0, ui.dp(8), 0, 0);
        s.setPadding(0, ui.dp(3), 0, 0);
        v.addView(t);
        v.addView(s);
        ui.press(v);
        v.setOnClickListener(x -> go.run());
        row.removeViewAt(side);
        row.addView(v, side, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        if (side == 1) row.setTag("full");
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
