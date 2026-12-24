// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;

/** The two glass cards over the first page: the time with the next alarm, and the battery. */
final class Widgets {
    private static final int FAINT = 0xD9FFFFFF;

    private final Activity a;
    private final Typeface face;
    private TextView alarm, state;
    private Ring ring;
    private int level = -1;
    private boolean charging;

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { battery(i); }
    };

    Widgets(Activity a, Typeface face) {
        this.a = a;
        this.face = face;
    }

    void start() {
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        battery(Build.VERSION.SDK_INT >= 33 ? a.registerReceiver(battery, f, Context.RECEIVER_NOT_EXPORTED)
                : a.registerReceiver(battery, f));
        show();
    }

    void stop() {
        a.unregisterReceiver(battery);
    }

    private void battery(Intent i) {
        if (i == null) return;
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        level = scale <= 0 ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / scale;
        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        show();
    }

    private void show() {
        if (ring == null) return;
        ring.set(level, charging);
        state.setText(charging ? R.string.widget_charging : R.string.widget_battery_left);
        AlarmManager.AlarmClockInfo next = a.getSystemService(AlarmManager.class).getNextAlarmClock();
        String when = DateFormat.getBestDateTimePattern(Locale.getDefault(), DateFormat.is24HourFormat(a) ? "EEEHHmm" : "EEEhmma");
        alarm.setText(next == null ? a.getString(R.string.widget_no_alarm)
                : a.getString(R.string.widget_alarm, DateFormat.format(when, new Date(next.getTriggerTime()))));
    }

    private int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private <T extends TextView> T text(T v, float size, int color) {
        v.setTextSize(size);
        v.setTextColor(color);
        v.setTypeface(face);
        v.setSingleLine(true);
        v.setIncludeFontPadding(false);
        return v;
    }

    /** Both cards, for the place of two rows of icons. */
    View build(int card, View.OnClickListener onClock, View.OnClickListener onBattery) {
        LinearLayout row = new LinearLayout(a);

        LinearLayout clock = new LinearLayout(a);
        clock.setOrientation(LinearLayout.VERTICAL);
        clock.setPadding(dp(16), dp(15), dp(12), dp(14));
        TextClock day = text(new TextClock(a), 14, Color.WHITE);
        String date = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd");
        day.setFormat12Hour(date);
        day.setFormat24Hour(date);
        clock.addView(day);
        TextClock time = text(new TextClock(a), 44, Color.WHITE);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTypeface(Typeface.create(face, Typeface.NORMAL));
        time.setPadding(0, dp(4), 0, 0);
        clock.addView(time);
        clock.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1));
        alarm = text(new TextView(a), 13, FAINT);
        alarm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        clock.addView(alarm);
        clock.setOnClickListener(onClock);
        row.addView(titled(clock, card, R.string.widget_clock), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        FrameLayout power = new FrameLayout(a);
        ring = new Ring(a, face, a.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(card * 56 / 100, card * 56 / 100, Gravity.CENTER_HORIZONTAL);
        at.topMargin = card * 13 / 100;
        power.addView(ring, at);
        state = text(new TextView(a), 13, FAINT);
        at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        at.bottomMargin = dp(14);
        power.addView(state, at);
        power.setOnClickListener(onBattery);
        row.addView(titled(power, card, R.string.widget_battery), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        show();
        return row;
    }

    private View titled(View body, int card, int name) {
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER_HORIZONTAL);
        all.setPadding(0, dp(4), 0, 0);
        Glass.still(a, body, dp(24));
        Glass.springs(body);
        all.addView(body, new LinearLayout.LayoutParams(card, card));
        TextView t = text(new TextView(a), 12, Color.WHITE);
        t.setText(name);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, 0);
        t.setShadowLayer(dp(2), 0, dp(1), 0x80000000);
        all.addView(t);
        return all;
    }

    /** How full the battery is, as an arc around its number. */
    private static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface face;
        private final float density;
        private int level = -1;
        private boolean charging;

        Ring(Context c, Typeface face, float density) {
            super(c);
            this.face = face;
            this.density = density;
        }

        void set(int level, boolean charging) {
            if (level == this.level && charging == this.charging) return;
            this.level = level;
            this.charging = charging;
            setContentDescription(level + "%");
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = 7 * density, size = Math.min(getWidth(), getHeight());
            RectF at = new RectF(w / 2, w / 2, size - w / 2, size - w / 2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(w);
            p.setColor(0x40FFFFFF);
            c.drawOval(at, p);
            if (level < 0) return;
            p.setColor(charging ? 0xFF7BE3A4 : level <= 15 ? 0xFFFF8A7A : Color.WHITE);
            c.drawArc(at, -90, 3.6f * level, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            p.setTypeface(face);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.32f);
            c.drawText(String.valueOf(level), size / 2, size / 2 - (p.ascent() + p.descent()) / 2, p);
        }
    }
}
