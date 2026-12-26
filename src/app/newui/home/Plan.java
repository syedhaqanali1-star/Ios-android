// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A home screen in a file: which apps, folders and widgets lie where. It can be saved, and opened on
 * this phone or another; what is not on the phone is left out. The last one opened is what "Arrange
 * apps again" goes back to.
 */
final class Plan {
    private Plan() { }

    static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0;) {
            out.write(b, 0, n);
            if (out.size() > 1 << 20) throw new IOException("too large for a home screen");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---- kept as the default ----

    private static File file(Context c) {
        return new File(c.getFilesDir(), "default-home.json");
    }

    static void keep(Context c, String text) {
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.w("NewUI", "the file was not kept", e);
        }
    }

    /** The user's own first arrangement; null where there is none. */
    static Store own(Context c, List<App> apps) {
        if (!file(c).exists()) return null;
        try (FileInputStream in = new FileInputStream(file(c))) {
            return read(c, text(in), apps);
        } catch (IOException | JSONException | RuntimeException e) {
            android.util.Log.w("NewUI", "the kept file was not read", e);
            return null;
        }
    }

    /** The grid of the user's own first arrangement, where there is one. */
    static void grid(Context c) {
        if (!file(c).exists()) return;
        try (FileInputStream in = new FileInputStream(file(c))) {
            JSONObject o = new JSONObject(text(in));
            Prefs.of(c).edit().putInt(Prefs.COLUMNS, Math.max(4, Math.min(6, o.optInt("columns", 5)))).putInt(Prefs.ROWS, Math.max(5, Math.min(8, o.optInt("rows", 6)))).commit();
        } catch (IOException | JSONException e) {
            android.util.Log.w("NewUI", "the kept file was not read", e);
        }
    }

    /** The list of all apps as the kept file has it; as it is, where that says nothing of it. */
    static void shelf(Context c, List<App> apps) {
        if (!file(c).exists()) return;
        try (FileInputStream in = new FileInputStream(file(c))) {
            JSONArray drawer = new JSONObject(text(in)).optJSONArray("drawer");
            if (drawer != null) Shelf.take(c, drawer, apps);
        } catch (IOException | JSONException | RuntimeException e) {
            android.util.Log.w("NewUI", "the kept list of apps was not read", e);
        }
    }

    // ---- out of a file ----

    static Store read(Context c, String text, List<App> apps) throws JSONException {
        JSONObject o = new JSONObject(text);
        if (!o.has("newui")) throw new JSONException("no home screen");
        Store s = new Store(c, Math.max(4, Math.min(6, o.optInt("columns", 5))), Math.max(5, Math.min(8, o.optInt("rows", 6))));
        JSONArray pages = o.getJSONArray("pages");
        for (int p = 0; p < Math.min(20, pages.length()); p++) {
            Store.Item[] page = new Store.Item[s.places(p)];
            JSONArray all = pages.getJSONArray(p);
            for (int i = 0; i < all.length(); i++) {
                JSONObject x = all.getJSONObject(i);
                Store.Item item = item(c, x, apps, s);
                int row = x.optInt("row"), column = x.optInt("column");
                if (item != null && row >= 0 && column >= 0 && column < s.columns && s.free(page, row * s.columns + column, item.w, item.h, null)) page[row * s.columns + column] = item;
            }
            s.pages.add(page);
        }
        if (s.pages.isEmpty()) s.pages.add(new Store.Item[s.places(0)]);
        JSONArray dock = o.optJSONArray("dock");
        for (int i = 0; dock != null && i < dock.length() && s.dock.size() < Store.DOCK; i++) {
            Store.Item item = item(c, dock.getJSONObject(i), apps, s);
            if (item == null || item.large()) continue;
            item.w = item.h = 1;
            s.dock.add(item);
        }
        return s;
    }

    /** One of the names an app is given by: its package, all of its id, or, after "name:", a part of its name. */
    static App app(JSONArray any, List<App> apps) {
        for (int i = 0; any != null && i < any.length(); i++) {
            String s = any.optString(i);
            for (App a : apps) if (a.id().equals(s) || a.pkg().equals(s)) return a;
            if (!s.startsWith("name:")) continue;
            String part = s.substring(5).toLowerCase(Locale.ROOT).trim();
            for (App a : apps) if (!part.isEmpty() && (a.key.contains(part) || a.pkg().toLowerCase(Locale.ROOT).contains(part))) return a;
        }
        return null;
    }

    private static Store.Item item(Context c, JSONObject x, List<App> apps, Store s) throws JSONException {
        if (x.has("folder")) {
            List<App> in = new ArrayList<>();
            JSONArray all = x.getJSONArray("apps");
            for (int i = 0; i < all.length(); i++) {
                App a = app(new JSONArray().put(all.get(i)), apps);
                if (a != null && !in.contains(a)) in.add(a);
            }
            if (in.size() < 2) return in.isEmpty() ? null : new Store.Item(in.get(0));
            Store.Item f = new Store.Item(x.getString("folder"), in);
            f.w = Math.max(1, Math.min(s.columns, x.optInt("w", 1)));
            f.h = Math.max(1, Math.min(s.rows, x.optInt("h", 1)));
            return f;
        }
        if (x.has("app")) {
            App a = app(x.getJSONArray("app"), apps);
            return a == null ? null : new Store.Item(a);
        }
        int w = Math.max(1, Math.min(s.columns, x.optInt("w", 1))), h = Math.max(1, Math.min(s.rows, x.optInt("h", 1)));
        AppWidgetProviderInfo is = x.has("widget") ? widget(c, x.getJSONArray("widget"), x.optString("called"), w, h, apps) : null;
        if (is != null) {
            Store.Item hole = new Store.Item("hole", 0, w, h);
            hole.provider = is.provider.flattenToString();
            android.util.Log.i("NewUI", "from the file: " + hole.provider);
            return hole;
        }
        String card = x.optString("card");
        for (String k : Top.KINDS) if (k.equals(card)) return new Store.Item(card, 0, w, h);
        return null;
    }

    /** The very widget where the file names it; else the one of that app that is called so, or is most like that in size. */
    private static AppWidgetProviderInfo widget(Context c, JSONArray of, String called, int w, int h, List<App> apps) {
        float density = c.getResources().getDisplayMetrics().density;
        List<AppWidgetProviderInfo> all = AppWidgetManager.getInstance(c).getInstalledProviders();
        for (int k = 0; k < of.length(); k++) {
            String s = of.optString(k);
            for (AppWidgetProviderInfo i : all) if (i.provider.flattenToString().equals(s)) return i;
            App owner = s.startsWith("name:") ? app(new JSONArray().put(s), apps) : null;
            String pkg = owner != null ? owner.pkg() : s.indexOf('/') > 0 ? s.substring(0, s.indexOf('/')) : s;
            AppWidgetProviderInfo best = null;
            double most = -1e9;
            for (AppWidgetProviderInfo i : all) {
                if (!i.provider.getPackageName().equals(pkg) || (i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
                double cw = Math.max(1, Math.ceil(i.minWidth / density / 78)), ch = Math.max(1, Math.ceil(i.minHeight / density / 112));
                if (android.os.Build.VERSION.SDK_INT >= 31 && i.targetCellWidth > 0 && i.targetCellHeight > 0) {
                    cw = i.targetCellWidth;
                    ch = i.targetCellHeight;
                }
                double score = -Math.abs(cw - w) - 1.6 * Math.abs(ch - h);
                String name = String.valueOf(i.loadLabel(c.getPackageManager())).toLowerCase(Locale.ROOT);
                for (String word : called.toLowerCase(Locale.ROOT).split(" ")) if (!word.isEmpty() && name.contains(word)) score += 3;
                if (score > most) {
                    most = score;
                    best = i;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    // ---- into a file ----

    static String write(Context c, Store s) throws JSONException {
        JSONArray pages = new JSONArray(), dock = new JSONArray();
        for (Store.Item[] page : s.pages) {
            JSONArray all = new JSONArray();
            for (int i = 0; i < page.length; i++) if (page[i] != null) all.put(put(c, page[i]).put("row", i / s.columns).put("column", i % s.columns));
            pages.put(all);
        }
        for (Store.Item i : s.dock) dock.put(put(c, i));
        return new JSONObject().put("newui", 1).put("columns", s.columns).put("rows", s.rows).put("labels", Prefs.on(c, Prefs.LABELS)).put("icons", Prefs.text(c, Prefs.ICONS))
                .put("font", Prefs.on(c, Prefs.FONT) ? "phone" : "own").put("pages", pages).put("dock", dock).put("drawer", Shelf.give(c)).toString(1);
    }

    private static JSONObject put(Context c, Store.Item i) throws JSONException {
        JSONObject o = new JSONObject();
        if (i.large()) {
            o.put("w", i.w).put("h", i.h);
            AppWidgetProviderInfo is = i.widget == 0 ? null : AppWidgetManager.getInstance(c).getAppWidgetInfo(i.widget);
            String of = is != null ? is.provider.flattenToString() : i.provider;
            if (of != null) return o.put("widget", new JSONArray().put(of));
            return o.put("card", i.card);
        }
        if (!i.folder()) return o.put("app", new JSONArray().put(i.apps.get(0).id()).put(i.apps.get(0).pkg()));
        JSONArray in = new JSONArray();
        for (App a : i.apps) in.put(a.id());
        if (i.wide()) o.put("w", i.w).put("h", i.h);
        return o.put("folder", i.name).put("apps", in);
    }
}
