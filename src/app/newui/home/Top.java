// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** This app's own cards for the home screen, each on its own glass: the time, five things to do at once, the weather, the battery, the search. */
final class Top {
    /** The cards, their names and the places they take. */
    static final String[] KINDS = {"clock", "horizon", "keys", "weather", "battery", "search", "month"};
    static final int[] NAMES = {R.string.card_clock, R.string.card_horizon, R.string.card_keys, R.string.weather, R.string.battery, R.string.search_hint, R.string.card_month};
    static final int[][] SIZES = {{4, 1}, {4, 2}, {4, 1}, {2, 1}, {2, 1}, {4, 1}, {4, 3}};

    private final Ui ui;
    private final Runnable search, engine;
    private final List<View> made = new ArrayList<>();

    Top(Ui ui, Runnable search, Runnable engine) {
        this.ui = ui;
        this.engine = engine;
        this.search = search;
    }

    void clear() {
        made.clear();
    }

    /** One of the cards, for a place so high. */
    View make(String kind, int high) {
        FrameLayout box = new FrameLayout(ui.a);
        View v;
        int tall = Ui.FULL;
        switch (kind) {
            case "clock":
                v = new Clock();
                v.setOnClickListener(x -> ui.go(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
                ui.pane(v, 30);
                ui.press(v);
                break;
            case "horizon":
                Horizon h = new Horizon(ui, Math.min(1, high / (float) ui.dp(226)));
                h.taps(() -> ui.go(new Intent(AlarmClock.ACTION_SHOW_ALARMS)), () -> ui.go(app(Intent.CATEGORY_APP_CALENDAR)));
                v = h;
                break;
            case "keys":
                tall = Math.min(ui.dp(68), high - ui.dp(10));
                v = keys(tall);
                break;
            case "weather":
                v = new Forecast();
                v.setOnClickListener(x -> {
                    if (Weather.town(ui.a).isEmpty()) Weather.ask(ui, this::now);
                    else if (Weather.known(ui.a) && Week.show(ui, this::now)) return;
                    else first(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode("weather " + Weather.town(ui.a)))));
                });
                ui.pane(v, 30);
                ui.press(v);
                break;
            case "battery":
                v = new Cell();
                v.setOnClickListener(x -> first(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY), new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)));
                ui.pane(v, 30);
                ui.press(v);
                break;
            case "search":
                tall = Math.min(ui.dp(54), high - ui.dp(10));
                v = bar();
                break;
            default:
                v = Cards.month(ui);
                tall = Ui.WRAP;
        }
        made.add(v);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.FULL, tall, Gravity.CENTER);
        at.setMargins(ui.dp(6), tall == Ui.FULL ? ui.dp(6) : 0, ui.dp(6), tall == Ui.FULL ? ui.dp(6) : 0);
        box.addView(v, at);
        return box;
    }

    private View keys(int high) {
        LinearLayout bar = ui.row();
        bar.setGravity(Gravity.CENTER);
        ui.pane(bar, 34);
        int round = high - ui.dp(14);
        key(bar, round, R.drawable.ic_spark, R.string.assistant, () -> first(new Intent(Intent.ACTION_ASSIST), new Intent(Intent.ACTION_VOICE_COMMAND)));
        key(bar, round, R.drawable.ic_wave, R.string.music, () -> first(app(Intent.CATEGORY_APP_MUSIC), new Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER)));
        key(bar, round, R.drawable.ic_camera, R.string.camera, () -> first(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        key(bar, round, R.drawable.ic_picture, R.string.pictures, () -> first(app(Intent.CATEGORY_APP_GALLERY), new Intent(Intent.ACTION_VIEW).setType("image/*")));
        key(bar, round, R.drawable.ic_mic, R.string.speak, () -> speak(ui));
        return bar;
    }

    private View bar() {
        LinearLayout find = ui.row();
        find.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        ui.pane(find, 27);
        ui.press(find);
        Engines.Engine e = Engines.now(ui.a);
        String with = ui.a.getString(R.string.search_with, e.name);
        find.setContentDescription(with);
        ImageView sign = new ImageView(ui.a);
        Engines.sign(ui.a, e, sign);
        sign.setContentDescription(ui.a.getString(R.string.engine));
        sign.setOnClickListener(v -> Search.pick(ui, engine));
        sign.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        find.addView(sign, Ui.at(ui.dp(38), ui.dp(38)));
        TextView hint = ui.text(with, 17, ui.t.faint);
        hint.setPadding(ui.dp(8), 0, 0, 0);
        find.addView(hint, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ImageView mic = ui.icon(R.drawable.ic_mic, ui.t.ink, 11);
        mic.setContentDescription(ui.a.getString(R.string.speak));
        mic.setOnClickListener(v -> speak(ui));
        find.addView(mic, Ui.at(ui.dp(44), ui.dp(44)));
        find.setOnClickListener(v -> search.run());
        return find;
    }

    /** All of them as it is now; each minute, and when the home screen comes back. */
    void now() {
        boolean weather = false;
        for (View v : made) {
            v.invalidate();
            weather |= v instanceof Forecast;
        }
        if (weather) Weather.refresh(ui.a, () -> { for (View v : made) if (v instanceof Forecast) v.invalidate(); });
    }

    private void key(LinearLayout bar, int size, int icon, int name, Runnable go) {
        ImageView v = ui.icon(icon, icon == R.drawable.ic_spark ? ui.t.accent : ui.t.ink, 0);
        int in = Math.round(size * 0.27f);
        v.setPadding(in, in, in, in);
        v.setContentDescription(ui.a.getString(name));
        ui.clear(v, 40);
        ui.press(v);
        v.setOnClickListener(x -> go.run());
        bar.addView(ui.space(0, 1, 1));
        bar.addView(v, Ui.at(size, size));
        bar.addView(ui.space(0, 1, 1));
    }

    private static Intent app(String category) {
        return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category);
    }

    private void first(Intent... any) {
        go(ui, any);
    }

    static void speak(Ui ui) {
        go(ui, new Intent("android.speech.action.WEB_SEARCH"), new Intent(Intent.ACTION_VOICE_COMMAND), new Intent(Intent.ACTION_ASSIST));
    }

    /** The first of them that an app on this phone answers. */
    private static void go(Ui ui, Intent... any) {
        for (Intent i : any) {
            try {
                ui.a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (RuntimeException e) {
                // The next.
            }
        }
        ui.failed();
    }

    /** The time and the date, and at the right the day as an arc with a light at this moment. */
    private final class Clock extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Clock() {
            super(ui.a);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), left = ui.dp(26);
            Calendar now = Calendar.getInstance();
            Locale l = Locale.getDefault();
            boolean full = DateFormat.is24HourFormat(getContext());
            String time = DateFormat.format(full ? "HH:mm" : "h:mm", now).toString();
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(ui.medium);
            p.setTextSize(Math.min(h * 0.50f, w * 0.20f));
            float base = h * 0.56f;
            Path path = new Path();
            p.getTextPath(time, 0, time.length(), left, base, path);
            path.op(path, new Path(), Path.Op.UNION);
            int ink = ui.t.ink;
            p.setShader(new LinearGradient(0, base - p.getTextSize() * 0.75f, 0, base, ink, ink & 0xFFFFFF | 0xBF000000, Shader.TileMode.CLAMP));
            c.drawPath(path, p);
            p.setShader(null);

            AlarmManager.AlarmClockInfo next = getContext().getSystemService(AlarmManager.class).getNextAlarmClock();
            String day = DateFormat.format(DateFormat.getBestDateTimePattern(l, "EEEMMMd"), now).toString(), more = day;
            if (next != null && next.getTriggerTime() - System.currentTimeMillis() < 86400000L)
                more = day + "  \u00B7  " + getContext().getString(R.string.alarm_at, DateFormat.format(DateFormat.getBestDateTimePattern(l, full ? "HHmm" : "hmma"), new Date(next.getTriggerTime())));
            p.setTypeface(ui.regular);
            p.setTextSize(Math.min(h * 0.155f, ui.dp(21)));
            p.setColor(ui.t.faint);
            c.drawText(more, left + ui.dp(2), base + h * 0.24f, p);

            // The arc, from midnight to midnight.
            float gone = (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)) / 1440f, r = Math.min(h * 0.33f, w * 0.15f), x = w - r - ui.dp(28), y = h * 0.60f;
            RectF box = new RectF(x - r, y - r, x + r, y + r);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(ui.dp(3));
            p.setColor(ink & 0xFFFFFF | 0x2B000000);
            c.drawArc(box, 170, 200, false, p);
            p.setColor(ui.t.accent);
            c.drawArc(box, 170, 200 * gone, false, p);
            p.setStyle(Paint.Style.FILL);
            double turn = Math.toRadians(170 + 200 * gone);
            float sx = x + r * (float) Math.cos(turn), sy = y + r * (float) Math.sin(turn);
            p.setShader(new RadialGradient(sx, sy, ui.dp(15), ui.t.accent & 0xFFFFFF | 0xB3000000, ui.t.accent & 0xFFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(sx, sy, ui.dp(15), p);
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(sx, sy, ui.dp(5), p);
            int hour = now.get(Calendar.HOUR_OF_DAY);
            boolean sun = hour >= 6 && hour < 19;
            sign(ui, sun, c, p, sun ? 0 : -1, x, y - r * 0.12f, r * 0.42f);
            setContentDescription(DateFormat.format(DateFormat.getBestDateTimePattern(l, full ? "EEEEMMMMdHHmm" : "EEEEMMMMdhmma"), now));
        }
    }

    /** A sign for the weather: -1 the moon, else by the number of its kind. */
    static void sign(Ui ui, boolean day, Canvas c, Paint p, int code, float x, float y, float r) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);  // a paint's own transparency would fade the colours laid over it
        boolean moon = code == -1, sun = code == 0;
        int words = moon || sun ? 0 : Weather.words(code);
        if (moon || words == R.string.partly && !day) {
            float mx = moon ? x : x + r * 0.35f, my = moon ? y : y - r * 0.35f, mr = moon ? r : r * 0.65f;
            Path m = new Path(), bite = new Path();
            m.addCircle(mx, my, mr, Path.Direction.CW);
            bite.addCircle(mx + mr * 0.52f, my - mr * 0.42f, mr * 0.86f, Path.Direction.CW);
            m.op(bite, Path.Op.DIFFERENCE);
            p.setShader(new LinearGradient(mx - mr, my - mr, mx + mr * 0.4f, my + mr, Sky.mix(ui.t.accent, 0xFFFFFFFF, 0.6f), ui.t.accent, Shader.TileMode.CLAMP));
            c.drawPath(m, p);
        } else if (sun || words == R.string.partly) {
            float sx = sun ? x : x + r * 0.35f, sy = sun ? y : y - r * 0.35f, sr = sun ? r * 0.58f : r * 0.42f;
            p.setShader(new LinearGradient(sx, sy - sr, sx, sy + sr, 0xFFFFE08A, 0xFFFFB02E, Shader.TileMode.CLAMP));
            c.drawCircle(sx, sy, sr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(sr * 0.22f);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                c.drawLine(sx + sr * 1.38f * (float) Math.cos(a), sy + sr * 1.38f * (float) Math.sin(a), sx + sr * 1.66f * (float) Math.cos(a), sy + sr * 1.66f * (float) Math.sin(a), p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        p.setShader(null);
        if (moon || sun) return;
        float cy = words == R.string.cloudy || words == R.string.partly ? y + r * 0.15f : y - r * 0.2f;
        Path cloud = new Path(), more = new Path();
        cloud.addRoundRect(new RectF(x - r, cy, x + r, cy + r * 0.62f), r * 0.31f, r * 0.31f, Path.Direction.CW);
        more.addCircle(x - r * 0.28f, cy, r * 0.46f, Path.Direction.CW);
        cloud.op(more, Path.Op.UNION);
        more.reset();
        more.addCircle(x + r * 0.34f, cy + r * 0.1f, r * 0.34f, Path.Direction.CW);
        cloud.op(more, Path.Op.UNION);
        p.setShader(new LinearGradient(0, cy - r * 0.5f, 0, cy + r * 0.6f, 0xFFFFFFFF, 0xFFB4C4DE, Shader.TileMode.CLAMP));
        c.drawPath(cloud, p);
        p.setShader(null);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.13f);
        float fy = cy + r * 0.86f;
        p.setColor(words == R.string.storm ? 0xFFFFCB57 : words == R.string.fog ? 0xFFB4C4DE : words == R.string.snow ? 0xFFFFFFFF : 0xFF6FB7FF);
        if (words == R.string.fog) {
            c.drawLine(x - r * 0.75f, fy, x + r * 0.75f, fy, p);
            c.drawLine(x - r * 0.45f, fy + r * 0.28f, x + r * 0.45f, fy + r * 0.28f, p);
        } else if (words == R.string.snow) {
            for (int i = -1; i <= 1; i++) c.drawCircle(x + i * r * 0.5f, fy + (i == 0 ? r * 0.25f : 0), r * 0.1f, p);
        } else if (words == R.string.rain || words == R.string.storm) {
            for (int i = -1; i <= 1; i++) c.drawLine(x + i * r * 0.5f + r * 0.08f, fy, x + i * r * 0.5f - r * 0.08f, fy + r * 0.32f, p);
        }
    }

    private final class Forecast extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Forecast() {
            super(ui.a);
        }

        private void line(Canvas c, String s, float x, float y, float room) {
            CharSequence t = android.text.TextUtils.ellipsize(s, new android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END);
            c.drawText(t, 0, t.length(), x, y, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), left = ui.dp(20), room = w - 2 * left;
            Context a = getContext();
            String town = Weather.town(a);
            boolean known = !town.isEmpty() && Weather.known(a);
            int code = known ? Weather.code(a) : 2;
            float r = h * 0.17f;
            sign(ui, Weather.day(a), c, p, known && code == 0 && !Weather.day(a) ? -1 : code, left + r * 1.05f, h * 0.31f, r);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(ui.bold);
            p.setColor(ui.t.ink);
            p.setTextSize(h * 0.29f);
            c.drawText(known ? Weather.degrees(a, "weather-now") : "\u2013\u00B0", left + r * 2 + ui.dp(18), h * 0.41f, p);
            p.setTypeface(ui.medium);
            p.setTextSize(Math.min(h * 0.128f, ui.dp(17)));
            line(c, town.isEmpty() ? a.getString(R.string.weather) : town, left, h * 0.68f, room);
            p.setTypeface(ui.regular);
            p.setTextSize(Math.min(h * 0.112f, ui.dp(15)));
            p.setColor(ui.t.faint);
            String said = town.isEmpty() ? a.getString(R.string.weather_set) : !known ? a.getString(R.string.weather_wait)
                    : a.getString(Weather.words(code)) + "  " + Weather.degrees(a, "weather-high") + " / " + Weather.degrees(a, "weather-low");
            line(c, said, left, h * 0.85f, room);
            setContentDescription(town.isEmpty() ? said : town + ", " + (known ? Weather.degrees(a, "weather-now") + ", " : "") + said);
        }
    }

    private final class Cell extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Cell() {
            super(ui.a);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h * 0.215f, x = w / 2, y = h * 0.33f;
            int level = Math.max(0, Cards.battery(getContext()));
            Intent i = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            boolean charging = i != null && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            int colour = level <= 15 && !charging ? 0xFFFF5A5F : level <= 30 && !charging ? 0xFFFFB02E : ui.t.light ? 0xFF1FA850 : 0xFF32E070;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(r * 0.22f);
            p.setColor(ui.t.ink & 0xFFFFFF | 0x24000000);
            c.drawCircle(x, y, r, p);
            p.setColor(colour);
            c.drawArc(new RectF(x - r, y - r, x + r, y + r), -90, 360 * level / 100f, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(ui.t.ink);
            float s = r * 0.5f;
            if (charging) {
                Path bolt = new Path();
                bolt.moveTo(x + s * 0.25f, y - s);
                bolt.lineTo(x - s * 0.62f, y + s * 0.16f);
                bolt.lineTo(x - s * 0.02f, y + s * 0.16f);
                bolt.lineTo(x - s * 0.25f, y + s);
                bolt.lineTo(x + s * 0.62f, y - s * 0.16f);
                bolt.lineTo(x + s * 0.02f, y - s * 0.16f);
                bolt.close();
                c.drawPath(bolt, p);
            } else {
                c.drawRoundRect(new RectF(x - s * 0.52f, y - s * 0.78f, x + s * 0.52f, y + s * 0.92f), s * 0.2f, s * 0.2f, p);
                c.drawRoundRect(new RectF(x - s * 0.22f, y - s * 1.02f, x + s * 0.22f, y - s * 0.6f), s * 0.1f, s * 0.1f, p);
            }
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(ui.bold);
            p.setTextSize(h * 0.175f);
            c.drawText(level + "%", x, h * 0.755f, p);
            p.setTypeface(ui.regular);
            p.setTextSize(Math.min(h * 0.105f, ui.dp(14)));
            p.setColor(ui.t.faint);
            c.drawText(getContext().getString(charging ? R.string.charging : R.string.battery), x, h * 0.895f, p);
            setContentDescription(getContext().getString(R.string.battery) + " " + level);
        }
    }
}
