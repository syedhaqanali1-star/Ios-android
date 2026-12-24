// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

/** The app's own cards: the month, the phone's state, and a note. */
final class Cards {
    private Cards() { }

    static LinearLayout titled(Ui ui, int name) {
        LinearLayout card = ui.column();
        ui.clear(card, 26);
        TextView head = ui.text(ui.a.getString(name), 13, ui.t.accent);
        head.setTypeface(ui.bold);
        head.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(6));
        card.addView(head);
        return card;
    }

    static int battery(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return -1;
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return scale <= 0 ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale;
    }

    /** Battery, storage and memory, each as a ring. */
    static View phone(Ui ui) {
        LinearLayout card = titled(ui, R.string.this_phone), row = new LinearLayout(ui.a);
        row.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(16));
        int battery = battery(ui.a);
        StatFs disk = new StatFs(Environment.getDataDirectory().getPath());
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ui.a.getSystemService(ActivityManager.class).getMemoryInfo(m);
        ring(ui, row, battery, R.string.battery, new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
        ring(ui, row, (int) (100 - disk.getAvailableBytes() * 100 / Math.max(1, disk.getTotalBytes())), R.string.storage, new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        ring(ui, row, (int) (100 - m.availMem * 100 / Math.max(1, m.totalMem)), R.string.memory, new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
        card.addView(row);
        return card;
    }

    private static void ring(Ui ui, LinearLayout row, int level, int name, Intent to) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.addView(new Ring(ui, level), Ui.at(ui.dp(74), ui.dp(74)));
        TextView t = ui.text(ui.a.getString(name), 13, ui.t.faint);
        t.setPadding(0, ui.dp(8), 0, 0);
        t.setGravity(Gravity.CENTER);
        cell.addView(t, Ui.at(Ui.FULL, Ui.WRAP));
        ui.press(cell);
        cell.setOnClickListener(v -> ui.go(new Intent(to)));
        row.addView(cell, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
    }

    private static final class Ring extends View {
        private final Ui ui;
        private final int level;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Ring(Ui ui, int level) {
            super(ui.a);
            this.ui = ui;
            this.level = level;
            setContentDescription(level + "%");
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = ui.dp(6), s = getWidth();
            RectF at = new RectF(w, w, s - w, s - w);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(w);
            p.setColor(ui.t.ink & 0xFFFFFF | 0x26000000);
            c.drawArc(at, 135, 270, false, p);
            p.setColor(ui.t.accent);
            c.drawArc(at, 135, 2.7f * Math.max(1, level), false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(ui.t.ink);
            p.setTypeface(ui.regular);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(s * 0.29f);
            c.drawText(level < 0 ? "\u2013" : String.valueOf(level), s / 2, s / 2 - (p.ascent() + p.descent()) / 2, p);
        }
    }

    static View month(Ui ui) {
        LinearLayout card = ui.column();
        ui.clear(card, 26);
        View days = new Month(ui);
        card.addView(days, Ui.at(Ui.FULL, ui.dp(236)));
        card.setOnClickListener(v -> ui.go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
        return card;
    }

    private static final class Month extends View {
        private final Ui ui;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Month(Ui ui) {
            super(ui.a);
            this.ui = ui;
        }

        @Override
        protected void onDraw(Canvas c) {
            Calendar day = Calendar.getInstance();
            int today = day.get(Calendar.DAY_OF_MONTH), days = day.getActualMaximum(Calendar.DAY_OF_MONTH);
            String title = DateFormat.format("LLLL yyyy", day).toString();
            day.set(Calendar.DAY_OF_MONTH, 1);
            int first = day.getFirstDayOfWeek(), before = (day.get(Calendar.DAY_OF_WEEK) - first + 7) % 7, weeks = (before + days + 6) / 7;
            float side = ui.dp(14), step = (getWidth() - 2 * side) / 7, top = ui.dp(27), line = (getHeight() - ui.dp(66)) / (float) weeks;
            text(ui.bold, 13, ui.t.accent, Paint.Align.LEFT);
            c.drawText(title, ui.dp(18), top, p);
            setContentDescription(title + " " + today);
            String[] names = java.text.DateFormatSymbols.getInstance().getShortWeekdays();
            text(ui.regular, 12, ui.t.faint, Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) c.drawText(names[(first - 1 + i) % 7 + 1].substring(0, 1).toUpperCase(Locale.getDefault()), side + step * (i + 0.5f), top + ui.dp(26), p);
            for (int d = 1; d <= days; d++) {
                int at = before + d - 1;
                float x = side + step * (at % 7 + 0.5f), y = top + ui.dp(26) + line * (at / 7 + 0.55f) + ui.dp(7);
                boolean now = d == today;
                if (now) {
                    p.setColor(ui.t.accent);
                    c.drawCircle(x, y - ui.dp(5), ui.dp(13), p);
                }
                text(now ? ui.bold : ui.regular, 14, now ? (ui.t.light ? 0xFFFFFFFF : 0xFF10131A) : at % 7 == (Calendar.SUNDAY - first + 7) % 7 ? ui.t.faint : ui.t.ink, Paint.Align.CENTER);
                c.drawText(String.valueOf(d), x, y, p);
            }
        }

        private void text(Typeface f, float size, int colour, Paint.Align align) {
            p.setTypeface(f);
            p.setTextSize(ui.dp(size));
            p.setColor(colour);
            p.setTextAlign(align);
        }
    }

    /** A note that keeps what is written. */
    static View note(Ui ui) {
        LinearLayout card = titled(ui, R.string.note);
        EditText e = ui.style(new EditText(ui.a), Prefs.text(ui.a, Prefs.NOTE), 16, ui.t.ink);
        e.setSingleLine(false);
        e.setEllipsize(null);
        e.setIncludeFontPadding(true);
        e.setHint(R.string.note_hint);
        e.setHintTextColor(ui.t.faint);
        e.setBackground(null);
        e.setGravity(Gravity.TOP);
        e.setMinLines(3);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setPadding(ui.dp(18), 0, ui.dp(18), ui.dp(16));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { Prefs.of(ui.a).edit().putString(Prefs.NOTE, s.toString()).apply(); }
        });
        card.addView(e, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP));
        return card;
    }
}
