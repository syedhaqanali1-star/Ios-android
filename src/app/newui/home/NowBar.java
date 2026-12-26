// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** One thing worth knowing now, at the foot of the lock screen: the charge, the next alarm, the weather. A tap turns to the next. */
@SuppressLint("ViewConstructor")
final class NowBar extends LinearLayout {
    private final Ui ui;
    private final ImageView icon;
    private final TextView title, more;
    private final List<Object[]> things = new ArrayList<>();
    private int at;

    NowBar(Ui ui) {
        super(ui.a);
        this.ui = ui;
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(ui.dp(9), 0, ui.dp(20), 0);
        ui.glass(this, 29);
        icon = ui.icon(R.drawable.ic_bolt, ui.t.light ? 0xFFFFFFFF : 0xFF10131A, 10);
        ui.lit(icon, 20);
        addView(icon, Ui.at(ui.dp(40), ui.dp(40), 0, 0, ui.dp(13), 0));
        LinearLayout words = ui.column();
        title = ui.text("", 15, ui.t.ink);
        title.setTypeface(ui.bold);
        more = ui.text("", 13, ui.t.faint);
        more.setPadding(0, ui.dp(4), 0, 0);
        words.addView(title);
        words.addView(more);
        addView(words, new LayoutParams(0, Ui.WRAP, 1));
        ui.press(this);
        setOnClickListener(v -> {
            if (things.size() < 2) return;
            at = (at + 1) % things.size();
            for (android.view.View x : new android.view.View[] {icon, words}) {
                x.setTranslationY(ui.dp(16));
                x.setAlpha(0);
                x.animate().translationY(0).alpha(1).setDuration(220).start();
            }
            show();
        });
    }

    /** What there is now. Asked for only as the screen comes on and with each minute. */
    void now() {
        things.clear();
        Intent b = ui.a.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int full = Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)), is = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / full;
            boolean fed = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            long left = fed && is < 100 ? ui.a.getSystemService(BatteryManager.class).computeChargeTimeRemaining() : 0;
            String line = ui.a.getString(fed ? R.string.now_charging : R.string.now_battery);
            if (left > 0) {
                long m = Math.max(1, left / 60000);
                line = ui.a.getString(R.string.now_full_in, m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min");
            }
            things.add(new Object[] {R.drawable.ic_bolt, is + "%", line});
        }
        AlarmManager.AlarmClockInfo a = ui.a.getSystemService(AlarmManager.class).getNextAlarmClock();
        if (a != null && a.getTriggerTime() - System.currentTimeMillis() < DateUtils.DAY_IN_MILLIS)
            things.add(new Object[] {R.drawable.ic_alarm, DateUtils.formatDateTime(ui.a, a.getTriggerTime(), DateUtils.FORMAT_SHOW_TIME), ui.a.getString(R.string.now_alarm)});
        if (Weather.known(ui.a)) things.add(new Object[] {R.drawable.ic_sun, Weather.degrees(ui.a, "weather-now") + "  " + ui.a.getString(Weather.words(Weather.code(ui.a))), Weather.town(ui.a)});
        if (at >= things.size()) at = 0;
        setVisibility(things.isEmpty() ? GONE : VISIBLE);
        if (!things.isEmpty()) show();
    }

    private void show() {
        Object[] t = things.get(at);
        icon.setImageResource((int) t[0]);
        title.setText((String) t[1]);
        more.setText((String) t[2]);
    }
}
