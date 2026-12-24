// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetProviderInfo;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The page left of the first: cards, and any widgets of the phone's apps. */
@SuppressLint("ViewConstructor")
final class Today extends ScrollView {
    private final Ui ui;
    private final Widgets widgets;
    private final LinearLayout list;

    Today(Ui ui, Widgets widgets) {
        super(ui.a);
        this.ui = ui;
        this.widgets = widgets;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        list = ui.column();
        list.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(20));
        addView(list);
    }

    void start() {
        fill();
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
        ui.pane(add, 24);
        ui.press(add);
        add.setOnClickListener(v -> widgets.choose(ui.a.getString(R.string.add_widget), null, i -> widgets.add(i, id -> {
            List<Integer> ids = ids();
            ids.add(id);
            keep(ids);
        })));
        list.addView(add, Ui.at(Ui.FULL, ui.dp(48), 0, ui.dp(7), 0, 0));
    }

    private void put(View v) {
        list.addView(v, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(7), 0, ui.dp(7)));
    }

    // ---- the widgets of other apps ----

    private void widget(int id) {
        AppWidgetProviderInfo info = widgets.info(id);
        if (info == null) return;  // its app is gone
        LinearLayout card = ui.column();
        ui.pane(card, 26);
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), 0);
        int high = Math.max(ui.dp(90), Math.min(ui.dp(400), info.minHeight + ui.dp(24)));
        View v = widgets.view(id, getResources().getDisplayMetrics().widthPixels - ui.dp(48), high);
        if (v == null) return;
        card.addView(v, Ui.at(Ui.FULL, high));
        LinearLayout foot = ui.row();
        foot.setPadding(ui.dp(12), 0, ui.dp(4), 0);
        foot.addView(ui.text(info.loadLabel(ui.a.getPackageManager()), 12, ui.t.faint), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView off = ui.text(ui.a.getString(R.string.remove), 12, ui.t.accent);
        off.setGravity(Gravity.CENTER);
        off.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        off.setOnClickListener(x -> {
            widgets.delete(id);
            List<Integer> ids = ids();
            ids.remove(Integer.valueOf(id));
            keep(ids);
        });
        foot.addView(off, Ui.at(Ui.WRAP, Ui.FULL));
        card.addView(foot, Ui.at(Ui.FULL, ui.dp(34)));
        put(card);
    }
}
