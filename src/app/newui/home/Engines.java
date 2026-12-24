// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The Internet's search engines, one of which the user chooses. Each one's sign is the one its own
 * site gives, fetched from there once and kept.
 */
final class Engines {
    static final class Engine {
        final String key, name, search, suggest, app;
        final String[] signs;
        final int colour;

        Engine(String key, String name, int colour, String search, String suggest, String app, String... signs) {
            this.key = key;
            this.name = name;
            this.colour = colour;
            this.search = search;
            this.suggest = suggest;
            this.app = app;
            this.signs = signs;
        }

        /** Where it searches for something: that takes the place of %s, or stands at the end. */
        String to(String typed) {
            return search.contains("%s") ? search.replace("%s", Uri.encode(typed)) : search + Uri.encode(typed);
        }

        boolean own() {
            return key.startsWith("own-");
        }
    }

    private static final Engine[] ALL = {
        new Engine("google", "Google", 0xFF4285F4, "https://www.google.com/search?q=", "https://suggestqueries.google.com/complete/search?client=firefox&q=", "com.google.android.googlequicksearchbox",
                "https://www.google.com/images/branding/googleg/1x/googleg_standard_color_128dp.png", "https://www.google.com/favicon.ico"),
        new Engine("bing", "Bing", 0xFF0C8484, "https://www.bing.com/search?q=", "https://api.bing.com/osjson.aspx?query=", "com.microsoft.bing", "https://www.bing.com/favicon.ico"),
        new Engine("duckduckgo", "DuckDuckGo", 0xFFDE5833, "https://duckduckgo.com/?q=", "https://duckduckgo.com/ac/?type=list&q=", "com.duckduckgo.mobile.android",
                "https://duckduckgo.com/assets/icons/meta/DDG-iOS-icon_152x152.png", "https://duckduckgo.com/favicon.ico"),
        new Engine("yahoo", "Yahoo", 0xFF6001D2, "https://search.yahoo.com/search?p=", "https://ff.search.yahoo.com/gossip?output=fxjson&command=", "com.yahoo.mobile.client.android.yahoo", "https://www.yahoo.com/favicon.ico", "https://s.yimg.com/rz/l/favicon.ico"),
        new Engine("brave", "Brave", 0xFFFB542B, "https://search.brave.com/search?q=", "https://search.brave.com/api/suggest?q=", "com.brave.browser", "https://brave.com/apple-touch-icon.png", "https://brave.com/favicon.ico"),
        new Engine("ecosia", "Ecosia", 0xFF36ACB8, "https://www.ecosia.org/search?q=", "https://ac.ecosia.org/autocomplete?type=list&q=", "com.ecosia.android", "https://www.ecosia.org/apple-touch-icon.png", "https://www.ecosia.org/favicon.ico"),
        new Engine("startpage", "Startpage", 0xFF6573FF, "https://www.startpage.com/do/search?q=", null, "com.startpage", "https://www.startpage.com/apple-touch-icon.png", "https://www.startpage.com/favicon.ico"),
        new Engine("oklyro", "Oklyro", 0xFF5B6CFF, "https://oklyro.com/?q=%s&t=all", null, "com.oklyro", "https://oklyro.com/apple-touch-icon.png", "https://oklyro.com/favicon.ico"),
        new Engine("youtube", "YouTube", 0xFFFF0000, "https://www.youtube.com/results?search_query=", "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=", "com.google.android.youtube", "https://www.gstatic.com/youtube/img/branding/favicon/favicon_144x144.png", "https://www.youtube.com/favicon.ico"),
        new Engine("wikipedia", "Wikipedia", 0xFF54595D, "https://en.wikipedia.org/w/index.php?search=", "https://en.wikipedia.org/w/api.php?action=opensearch&search=", "org.wikipedia", "https://en.wikipedia.org/static/apple-touch/wikipedia.png"),
    };

    private static final Set<String> asked = Collections.synchronizedSet(new HashSet<>());

    private Engines() { }

    /** The user's own first, then those that come with the app. */
    static List<Engine> all(Context c) {
        List<Engine> out = new ArrayList<>();
        try {
            JSONArray own = new JSONArray(Prefs.of(c).getString("engines", "[]"));
            for (int i = 0; i < own.length(); i++) {
                org.json.JSONObject o = own.getJSONObject(i);
                String to = o.getString("search");
                out.add(new Engine(o.getString("key"), o.getString("name"), 0xFF5B6CFF, to, null, "", root(to) + "/apple-touch-icon.png", root(to) + "/favicon.ico"));
            }
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "own engines are lost", e);
        }
        Collections.addAll(out, ALL);
        return out;
    }

    private static String root(String url) {
        Uri u = Uri.parse(url);
        return u.getScheme() + "://" + u.getEncodedAuthority();
    }

    /**
     * The address of a search, made from what the user gives: the link of any search done there, in
     * which what was searched for is found and taken out; or one with %s in it. Null if it is none.
     */
    static String form(String given) {
        String s = given.trim();
        if (s.isEmpty() || s.contains(" ")) return null;
        if (!s.matches("(?i)https?://.*")) s = "https://" + s;
        if (!s.matches("(?i)https?://[^/?#]+\\.[^/?#]{2,}.*")) return null;
        if (s.contains("%s")) return s;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)([?&#](?:q|query|search_query|search|searchterm|keyword|keywords|term|text|p|s|k|w|wd)=)([^&#]*)").matcher(s);
        if (m.find()) return s.substring(0, m.end(1)) + "%s" + s.substring(m.end());
        m = java.util.regex.Pattern.compile("(?i)(/(?:search|s)/)([^/?#]+)").matcher(s);
        if (m.find()) return s.substring(0, m.end(1)) + "%s" + s.substring(m.end());
        if (s.indexOf('?') >= 0) return null;
        return s.replaceAll("#.*$", "").replaceAll("/$", "") + "/?q=%s";
    }

    /** Keeps an engine of the user's own, and searches with it from now on. */
    static void add(Context c, String name, String form) {
        try {
            JSONArray own = new JSONArray(Prefs.of(c).getString("engines", "[]"));
            String key = "own-" + System.currentTimeMillis();
            own.put(new org.json.JSONObject().put("key", key).put("name", name).put("search", form));
            Prefs.of(c).edit().putString("engines", own.toString()).putString(Prefs.ENGINE, key).apply();
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "an engine was not kept", e);
        }
    }

    static void remove(Context c, Engine gone) {
        try {
            JSONArray own = new JSONArray(Prefs.of(c).getString("engines", "[]")), left = new JSONArray();
            for (int i = 0; i < own.length(); i++) if (!gone.key.equals(own.getJSONObject(i).getString("key"))) left.put(own.getJSONObject(i));
            SharedPreferences.Editor e = Prefs.of(c).edit().putString("engines", left.toString());
            if (gone.key.equals(Prefs.text(c, Prefs.ENGINE))) e.remove(Prefs.ENGINE);
            e.apply();
            file(c, gone).delete();
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "an engine was not removed", e);
        }
    }

    static Engine now(Context c) {
        String key = Prefs.text(c, Prefs.ENGINE);
        for (Engine e : all(c)) if (e.key.equals(key)) return e;
        return ALL[0];
    }

    /** Searches for it, or goes there where it is an address. */
    static void go(Ui ui, String typed) {
        String s = typed.trim();
        if (s.isEmpty()) return;
        keep(ui.a, s);
        boolean address = s.matches("(?i)(https?://\\S+|[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,12}(/\\S*)?)");
        String to = !address ? now(ui.a).to(s) : s.matches("(?i)https?://.*") ? s : "https://" + s;
        ui.go(new Intent(Intent.ACTION_VIEW, Uri.parse(to)));
    }

    // ---- what was searched for ----

    static List<String> recent(Context c) {
        List<String> out = new ArrayList<>();
        for (String s : Prefs.of(c).getString("searched", "").split("\n")) if (!s.isEmpty()) out.add(s);
        return out;
    }

    private static void keep(Context c, String s) {
        List<String> all = recent(c);
        all.remove(s);
        all.add(0, s.replace('\n', ' '));
        Prefs.of(c).edit().putString("searched", String.join("\n", all.subList(0, Math.min(6, all.size())))).apply();
    }

    static void forget(Context c) {
        Prefs.of(c).edit().remove("searched").apply();
    }

    /** What the engine thinks is being typed. Comes on the main thread; nothing where it has no answer. */
    static void suggest(Context c, String typed, Consumer<List<String>> then) {
        Engine e = now(c);
        if (e.suggest == null) return;
        new Thread(() -> {
            List<String> out = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(new String(Weather.bytes(e.suggest + Uri.encode(typed)), "UTF-8"));
                JSONArray all = a.optJSONArray(1);
                for (int i = 0; all != null && i < all.length() && out.size() < 7; i++) if (all.opt(i) instanceof String && !all.getString(i).equals(typed)) out.add(all.getString(i));
            } catch (IOException | JSONException | RuntimeException x) {
                android.util.Log.i("NewUI", "no suggestions: " + x);
            }
            new Handler(Looper.getMainLooper()).post(() -> then.accept(out));
        }, "suggest").start();
    }

    // ---- their signs ----

    private static File file(Context c, Engine e) {
        return new File(c.getFilesDir(), "sign-" + e.key + ".png");
    }

    /** Shows the engine's sign: as kept, else its app's icon, else its letter until the site's own is here. */
    static void sign(Context c, Engine e, ImageView v) {
        v.setTag(e.key);
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(android.view.View w, android.graphics.Outline o) {
                int in = w.getPaddingLeft(), wide = w.getWidth() - 2 * in;
                o.setRoundRect(in, in, w.getWidth() - in, w.getHeight() - in, wide * 0.27f);
            }
        });
        Bitmap kept = file(c, e).exists() ? BitmapFactory.decodeFile(file(c, e).getPath()) : null;
        if (kept != null) {
            v.setImageDrawable(new BitmapDrawable(c.getResources(), kept));
            return;
        }
        Drawable own = null;
        try {
            own = c.getPackageManager().getApplicationIcon(e.app);
        } catch (android.content.pm.PackageManager.NameNotFoundException x) {
            // Not on this phone.
        }
        v.setImageDrawable(own != null ? own : letter(c, e));
        if (!asked.add(e.key)) {
            v.postDelayed(() -> { if (e.key.equals(v.getTag()) && file(c, e).exists()) sign(c, e, v); }, 4000);
            return;
        }
        new Thread(() -> {
            Bitmap best = null;
            List<String> signs = new ArrayList<>(Arrays.asList(e.signs));
            if (e.own() || e.key.equals("oklyro")) signs.addAll(0, linked(root(e.search)));
            for (String url : signs) {
                try {
                    byte[] b = Weather.bytes(url);
                    best = BitmapFactory.decodeByteArray(b, 0, b.length);
                } catch (IOException | RuntimeException x) {
                    android.util.Log.i("NewUI", e.key + ": " + x);
                }
                if (best != null && best.getWidth() >= 16) break;
            }
            android.util.Log.i("NewUI", "sign of " + e.key + ": " + (best == null ? "none" : best.getWidth() + " wide"));
            if (best == null) {
                asked.remove(e.key);
                return;
            }
            try (FileOutputStream out = new FileOutputStream(file(c, e))) {
                best.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (IOException x) {
                android.util.Log.w("NewUI", "a sign was not kept", x);
            }
            Bitmap got = best;
            new Handler(Looper.getMainLooper()).post(() -> { if (e.key.equals(v.getTag())) v.setImageDrawable(new BitmapDrawable(c.getResources(), got)); });
        }, "sign").start();
    }

    /** The signs a site's first page names, the largest kind first. Drawings (SVG) are left out: Android reads none. */
    private static List<String> linked(String root) {
        List<String> out = new ArrayList<>();
        try {
            String page = new String(Weather.bytes(root + "/"), "UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)<link\\b[^>]*>").matcher(page);
            while (m.find()) {
                String tag = m.group();
                java.util.regex.Matcher rel = java.util.regex.Pattern.compile("(?i)rel=[\"']?([^\"'>]*)").matcher(tag), href = java.util.regex.Pattern.compile("(?i)href=[\"']?([^\"' >]+)").matcher(tag);
                if (!rel.find() || !href.find() || !rel.group(1).toLowerCase(java.util.Locale.ROOT).contains("icon")) continue;
                String to = new java.net.URL(new java.net.URL(root + "/"), href.group(1).replace("&amp;", "&")).toString();
                if (to.startsWith("data:") || to.toLowerCase(java.util.Locale.ROOT).contains(".svg")) continue;
                if (rel.group(1).toLowerCase(java.util.Locale.ROOT).contains("apple")) out.add(0, to);
                else out.add(to);
            }
        } catch (IOException | RuntimeException e) {
            android.util.Log.i("NewUI", root + ": " + e);
        }
        return out;
    }

    private static Drawable letter(Context c, Engine e) {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas to = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 96, Sky.mix(e.colour, 0xFFFFFFFF, 0.2f), e.colour, Shader.TileMode.CLAMP));
        to.drawCircle(48, 48, 48, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(56);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        to.drawText(e.name.substring(0, 1).toUpperCase(java.util.Locale.ROOT), 48, 68, p);
        return new BitmapDrawable(c.getResources(), b);
    }
}
