// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The weather in full: now, the next hours, and seven days, on one sheet. */
final class Week {
    private Week() { }

    /** False where only the present weather is known. */
    static boolean show(Ui ui, Runnable changed) {
        try {
            JSONObject all = new JSONObject(Prefs.of(ui.a).getString("weather-all", ""));
            make(ui, all, changed);
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    private static void make(Ui ui, JSONObject all, Runnable changed) throws JSONException {
        JSONObject now = all.getJSONObject("current"), hours = all.getJSONObject("hourly"), days = all.getJSONObject("daily");
        LinearLayout col = ui.column();
        col.setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(16));
        TextView town = middle(ui, Weather.town(ui.a), 19, ui.t.ink);
        town.setTypeface(ui.bold);
        col.addView(town, Ui.at(Ui.FULL, Ui.WRAP));
        int code = now.getInt("weather_code");
        boolean light = now.optInt("is_day", 1) == 1;
        LinearLayout big = ui.row();
        big.setGravity(Gravity.CENTER);
        big.addView(new Sign(ui, code, light), Ui.at(ui.dp(74), ui.dp(74), 0, 0, ui.dp(12), 0));
        TextView warm = ui.text(Weather.degrees(ui.a, now.getDouble("temperature_2m")), 62, ui.t.ink);
        warm.setTypeface(ui.medium);
        big.addView(warm);
        col.addView(big, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(6), 0, 0));
        String said = ui.a.getString(Weather.words(code));
        if (now.has("apparent_temperature")) said += "  \u00B7  " + ui.a.getString(R.string.feels, Weather.degrees(ui.a, now.getDouble("apparent_temperature")));
        col.addView(middle(ui, said, 15, ui.t.faint), Ui.at(Ui.FULL, Ui.WRAP, 0, 0, 0, ui.dp(16)));

        // The next hours, in the town's own time.
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
        JSONArray at = hours.getJSONArray("time");
        String here = now.getString("time").substring(0, 13);
        int from = 0;
        for (int i = 0; i < at.length(); i++) if (at.getString(i).startsWith(here)) from = i;
        // The reading may be some hours old.
        from = Math.min(at.length() - 1, from + (int) Math.max(0, (System.currentTimeMillis() - Prefs.of(ui.a).getLong("weather-at", 0)) / 3600000L));
        for (int i = from; i < Math.min(at.length(), from + 24); i++) {
            LinearLayout hour = ui.column();
            hour.setGravity(Gravity.CENTER_HORIZONTAL);
            hour.addView(middle(ui, i == from ? ui.a.getString(R.string.now_word) : time(ui, at.getString(i), true), 13, i == from ? ui.t.accent : ui.t.faint));
            hour.addView(new Sign(ui, hours.getJSONArray("weather_code").optInt(i), hours.getJSONArray("is_day").optInt(i, 1) == 1), Ui.at(ui.dp(34), ui.dp(34), 0, ui.dp(5), 0, ui.dp(3)));
            TextView deg = middle(ui, Weather.degrees(ui.a, hours.getJSONArray("temperature_2m").optDouble(i, 0)), 16, ui.t.ink);
            deg.setTypeface(ui.bold);
            hour.addView(deg);
            int rain = hours.getJSONArray("precipitation_probability").optInt(i, 0);
            hour.addView(middle(ui, rain >= 10 ? rain + "%" : " ", 12, ui.t.accent));
            row.addView(hour, Ui.at(ui.dp(58), Ui.WRAP));
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ui.a);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        ui.clear(scroll, 24);
        col.addView(scroll, Ui.at(Ui.FULL, Ui.WRAP));

        LinearLayout week = ui.column();
        week.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        ui.clear(week, 24);
        JSONArray lows = days.getJSONArray("temperature_2m_min"), highs = days.getJSONArray("temperature_2m_max"), dates = days.getJSONArray("time");
        double least = 1e9, most = -1e9;
        for (int i = 0; i < dates.length(); i++) {
            least = Math.min(least, lows.optDouble(i, least));
            most = Math.max(most, highs.optDouble(i, most));
        }
        for (int i = 0; i < dates.length(); i++) {
            LinearLayout day = ui.row();
            TextView name = ui.text(i == 0 ? ui.a.getString(R.string.today_word) : day(dates.getString(i)), 15, ui.t.ink);
            if (i == 0) name.setTypeface(ui.bold);
            day.addView(name, Ui.at(ui.dp(58), Ui.WRAP));
            day.addView(new Sign(ui, days.getJSONArray("weather_code").optInt(i), true), Ui.at(ui.dp(30), ui.dp(30)));
            int rain = days.getJSONArray("precipitation_probability_max").optInt(i, 0);
            day.addView(middle(ui, rain >= 10 ? rain + "%" : "", 12, ui.t.accent), Ui.at(ui.dp(40), Ui.WRAP));
            TextView low = middle(ui, Weather.degrees(ui.a, lows.optDouble(i, 0)), 15, ui.t.faint), high = middle(ui, Weather.degrees(ui.a, highs.optDouble(i, 0)), 15, ui.t.ink);
            day.addView(low, Ui.at(ui.dp(38), Ui.WRAP));
            day.addView(new Span(ui, (float) ((lows.optDouble(i, least) - least) / Math.max(1, most - least)), (float) ((highs.optDouble(i, most) - least) / Math.max(1, most - least))), new LinearLayout.LayoutParams(0, ui.dp(6), 1));
            high.setTypeface(ui.bold);
            day.addView(high, Ui.at(ui.dp(40), Ui.WRAP));
            week.addView(day, Ui.at(Ui.FULL, ui.dp(42)));
        }
        col.addView(week, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(12), 0, 0));

        LinearLayout more = ui.row();
        if (now.has("wind_speed_10m")) {
            double wind = now.getDouble("wind_speed_10m");
            fact(ui, more, R.string.wind, Weather.fahrenheit(ui.a) ? Math.round(wind * 0.6214) + " mph" : Math.round(wind) + " km/h");
        }
        if (now.has("relative_humidity_2m")) fact(ui, more, R.string.humidity, now.getInt("relative_humidity_2m") + "%");
        fact(ui, more, R.string.sunrise, time(ui, days.getJSONArray("sunrise").optString(0), false));
        fact(ui, more, R.string.sunset, time(ui, days.getJSONArray("sunset").optString(0), false));
        ui.clear(more, 24);
        col.addView(more, Ui.at(Ui.FULL, ui.dp(68), 0, ui.dp(12), 0, 0));

        Dialog[] d = new Dialog[1];
        LinearLayout foot = ui.row();
        TextView by = ui.text(ui.a.getString(R.string.weather_from), 12, ui.t.faint), town2 = ui.text(ui.a.getString(R.string.change_town), 14, ui.t.accent);
        town2.setTypeface(ui.bold);
        town2.setGravity(Gravity.CENTER);
        town2.setPadding(ui.dp(14), 0, ui.dp(6), 0);
        town2.setOnClickListener(v -> {
            d[0].dismiss();
            Weather.ask(ui, changed);
        });
        foot.addView(by, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        foot.addView(town2, Ui.at(Ui.WRAP, ui.dp(44)));
        foot.setPadding(ui.dp(6), 0, 0, 0);
        col.addView(foot, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(6), 0, 0));
        d[0] = ui.sheet(col, ui.dp(400), Gravity.BOTTOM);
    }

    private static TextView middle(Ui ui, CharSequence s, float size, int colour) {
        TextView v = ui.text(s, size, colour);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private static void fact(Ui ui, LinearLayout row, int name, String value) {
        LinearLayout c = ui.column();
        c.setGravity(Gravity.CENTER);
        TextView v = middle(ui, value, 14, ui.t.ink);
        v.setTypeface(ui.bold);
        c.addView(v);
        c.addView(middle(ui, ui.a.getString(name), 12, ui.t.faint));
        row.addView(c, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
    }

    private static String day(String date) {
        try {
            return new SimpleDateFormat("EEE", Locale.getDefault()).format(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(date));
        } catch (ParseException e) {
            return date;
        }
    }

    private static String time(Ui ui, String when, boolean hour) {
        try {
            Date t = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT).parse(when);
            boolean full = DateFormat.is24HourFormat(ui.a);
            return DateFormat.format(full ? "HH:mm" : hour ? "h a" : "h:mm a", t).toString();
        } catch (ParseException e) {
            return "\u2013";
        }
    }

    @SuppressLint("ViewConstructor")
    private static final class Sign extends View {
        private final Ui ui;
        private final int code;
        private final boolean day;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Sign(Ui ui, int code, boolean day) {
            super(ui.a);
            this.ui = ui;
            this.code = code;
            this.day = day;
        }

        @Override
        protected void onDraw(Canvas c) {
            Top.sign(ui, day, c, p, code == 0 && !day ? -1 : code, getWidth() / 2f, getHeight() / 2f, getWidth() * 0.34f);
        }
    }

    /** A day's part of the week's cold and warmth. */
    @SuppressLint("ViewConstructor")
    private static final class Span extends View {
        private final float from, to;
        private final int back;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Span(Ui ui, float from, float to) {
            super(ui.a);
            this.from = from;
            this.to = to;
            back = ui.t.ink & 0xFFFFFF | 0x24000000;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            p.setShader(null);
            p.setColor(back);
            c.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, 0, w, 0, new int[] {0xFF5AA9FF, 0xFF63D8B8, 0xFFFFD25E, 0xFFFF8A4C}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(from * (w - h), 0, Math.max(from * (w - h) + h, h + to * (w - h)), h), r, r, p);
        }
    }
}
