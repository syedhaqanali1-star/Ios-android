// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The weather of the one town the user typed in, from Open-Meteo (open-meteo.com, CC BY 4.0). Nothing
 * is sent but the town, and not before there is one.
 */
final class Weather {
    private static final long HOUR = 3600000L;
    private static final AtomicBoolean asking = new AtomicBoolean();

    private Weather() { }

    static String town(Context c) {
        return Prefs.of(c).getString("town", "");
    }

    static boolean fahrenheit(Context c) {
        return Prefs.of(c).getBoolean("fahrenheit", Arrays.asList("US", "LR", "BS", "BZ", "KY", "PW", "FM", "MH").contains(Locale.getDefault().getCountry()));
    }

    /** Whether there is a reading that is not too old to show. */
    static boolean known(Context c) {
        return System.currentTimeMillis() - Prefs.of(c).getLong("weather-at", 0) < 6 * HOUR;
    }

    static String degrees(Context c, String key) {
        double v = Prefs.of(c).getFloat(key, 0);
        return Math.round(fahrenheit(c) ? v * 9 / 5 + 32 : v) + "\u00B0";
    }

    static String degrees(Context c, double v) {
        return Math.round(fahrenheit(c) ? v * 9 / 5 + 32 : v) + "\u00B0";
    }

    static int code(Context c) {
        return Prefs.of(c).getInt("weather-code", 0);
    }

    static boolean day(Context c) {
        return Prefs.of(c).getBoolean("weather-day", true);
    }

    /** The World Meteorological Organization's numbers, in seven kinds. */
    static int words(int code) {
        if (code == 0) return R.string.clear;
        if (code <= 2) return R.string.partly;
        if (code == 3) return R.string.cloudy;
        if (code == 45 || code == 48) return R.string.fog;
        if (code >= 95) return R.string.storm;
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return R.string.snow;
        return R.string.rain;
    }

    /** Asks again where the last answer is an hour old. */
    static void refresh(Context context, Runnable then) {
        Context c = context.getApplicationContext();
        SharedPreferences p = Prefs.of(c);
        long now = System.currentTimeMillis(), age = now - p.getLong("weather-at", 0), tried = now - p.getLong("weather-tried", 0);
        if (town(c).isEmpty() || age >= 0 && age < HOUR && p.contains("weather-all") || tried >= 0 && tried < HOUR / 12 || !asking.compareAndSet(false, true)) return;
        p.edit().putLong("weather-tried", now).apply();
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject(patiently("https://api.open-meteo.com/v1/forecast?latitude=" + p.getString("lat", "0") + "&longitude=" + p.getString("lon", "0")
                        + "&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m&hourly=temperature_2m,weather_code,is_day,precipitation_probability"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset&forecast_days=7&timezone=auto"));
                JSONObject is = o.getJSONObject("current"), day = o.getJSONObject("daily");
                p.edit().putFloat("weather-now", (float) is.getDouble("temperature_2m")).putInt("weather-code", is.getInt("weather_code"))
                        .putBoolean("weather-day", is.optInt("is_day", 1) == 1)
                        .putFloat("weather-high", (float) day.getJSONArray("temperature_2m_max").getDouble(0))
                        .putFloat("weather-low", (float) day.getJSONArray("temperature_2m_min").getDouble(0))
                        .putString("weather-all", o.toString()).putLong("weather-at", System.currentTimeMillis()).apply();
            } catch (IOException | JSONException | RuntimeException e) {
                android.util.Log.w("NewUI", "no weather: " + e);
            } finally {
                asking.set(false);
            }
            new Handler(Looper.getMainLooper()).post(then);
        }, "weather").start();
    }

    /** Three times, as a first call on a weak connection often fails. */
    private static String patiently(String url) throws IOException {
        for (int left = 2; ; left--) {
            try {
                return get(url);
            } catch (IOException e) {
                if (left == 0) throw e;
                android.os.SystemClock.sleep(2500);
            }
        }
    }

    private static String get(String url) throws IOException {
        return new String(bytes(url), "UTF-8");
    }

    /** What an address answers. */
    static byte[] bytes(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) NewUIHome");
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0 && out.size() < 1 << 20;) out.write(b, 0, n);
            return out.toByteArray();
        } finally {
            h.disconnect();
        }
    }

    // ---- which town ----

    static void ask(Ui ui, Runnable then) {
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(22), ui.dp(20), ui.dp(22), ui.dp(18));
        TextView head = ui.text(ui.a.getString(R.string.weather_where), 18, ui.t.ink);
        head.setTypeface(ui.bold);
        box.addView(head);
        EditText field = ui.style(new EditText(ui.a), town(ui.a), 17, ui.t.ink);
        field.setHint(R.string.weather_town);
        field.setHintTextColor(ui.t.faint);
        field.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        ui.clear(field, 24);
        box.addView(field, Ui.at(Ui.FULL, ui.dp(50), 0, ui.dp(14), 0, ui.dp(10)));
        LinearLayout found = ui.column();
        box.addView(found);
        TextView go = ui.text(ui.a.getString(R.string.weather_find), 16, ui.t.light ? 0xFFFFFFFF : 0xFF10131A);
        go.setTypeface(ui.bold);
        go.setGravity(Gravity.CENTER);
        ui.lit(go, 24);
        ui.press(go);
        box.addView(go, Ui.at(Ui.FULL, ui.dp(48), 0, ui.dp(8), 0, ui.dp(10)));
        TextView note = ui.text(ui.a.getString(R.string.weather_note), 12, ui.t.faint);
        note.setSingleLine(false);
        box.addView(note);
        Dialog d = ui.sheet(box, ui.dp(360), Gravity.CENTER);
        go.setOnClickListener(v -> find(ui, field.getText().toString().trim(), found, d, then));
        field.setOnEditorActionListener((v, id, e) -> {
            go.performClick();
            return true;
        });
        field.requestFocus();
    }

    private static void find(Ui ui, String typed, LinearLayout found, Dialog d, Runnable then) {
        if (typed.length() < 2) return;
        Activity a = ui.a;
        // "Springfield, MA": the service looks for the town alone, and what follows chooses among the ones it has.
        String town = typed.split(",")[0].trim(), rest = typed.contains(",") ? typed.substring(typed.indexOf(',') + 1).trim().toLowerCase(Locale.ROOT) : "";
        new Thread(() -> {
            JSONArray all = null;
            try {
                all = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=8&format=json&language=" + Locale.getDefault().getLanguage() + "&name=" + Uri.encode(town))).optJSONArray("results");
                if (all == null) all = new JSONArray();
            } catch (IOException | JSONException | RuntimeException e) {
                android.util.Log.w("NewUI", "no towns: " + e);
            }
            JSONArray got = all;
            a.runOnUiThread(() -> {
                if (a.isDestroyed() || !d.isShowing()) return;
                found.removeAllViews();
                if (got == null || got.length() == 0) {
                    Toast.makeText(a, got == null ? R.string.weather_off : R.string.weather_none, Toast.LENGTH_LONG).show();
                    return;
                }
                int shown = 0;
                for (int turn = 0; turn < 2; turn++) {  // those that fit what followed the comma first
                    for (int i = 0; i < got.length() && shown < 5; i++) {
                        JSONObject o = got.optJSONObject(i);
                        if (o == null) continue;
                        String name = o.optString("name"), where = o.optString("admin1") + (o.optString("admin1").isEmpty() ? "" : ", ") + o.optString("country");
                        boolean fits = !rest.isEmpty() && where.toLowerCase(Locale.ROOT).contains(rest);
                        if (fits != (turn == 0)) continue;
                        shown++;
                        TextView v = ui.text(name + "  \u00B7  " + where, 15, ui.t.ink);
                        v.setGravity(Gravity.CENTER_VERTICAL);
                        v.setPadding(ui.dp(6), 0, ui.dp(6), 0);
                        v.setBackground(ui.ripple());
                        v.setOnClickListener(x -> {
                            Prefs.of(a).edit().putString("town", name).putString("lat", String.format(Locale.ROOT, "%.3f", o.optDouble("latitude")))
                                    .putString("lon", String.format(Locale.ROOT, "%.3f", o.optDouble("longitude"))).remove("weather-at").remove("weather-all").remove("weather-tried").apply();
                            d.dismiss();
                            then.run();
                        });
                        found.addView(v, Ui.at(Ui.FULL, ui.dp(46)));
                    }
                }
            });
        }, "towns").start();
    }
}
