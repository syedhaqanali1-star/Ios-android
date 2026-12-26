// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What stands in the list of all apps, page by page: apps, and folders of them. */
final class Shelf {
    private static final String KEPT = "shelf", OWN = "shelf-own";
    private final Context c;
    private final List<List<Store.Item>> pages = new ArrayList<>();

    /** As it was left; apps that are new come last, those that are gone are left out. */
    Shelf(Context c, List<App> apps) {
        this.c = c;
        Map<String, App> by = new HashMap<>();
        for (App a : apps) by.put(a.id(), a);
        Set<String> placed = new HashSet<>();
        try {
            JSONArray all = new JSONArray(Prefs.of(c).getString(KEPT, "[]"));
            for (int p = 0; p < all.length(); p++) {
                List<Store.Item> page = new ArrayList<>();
                for (int i = 0; i < all.getJSONArray(p).length(); i++) {
                    JSONObject o = all.getJSONArray(p).getJSONObject(i);
                    List<App> in = new ArrayList<>();
                    for (int k = 0; k < o.getJSONArray("apps").length(); k++) {
                        App a = by.get(o.getJSONArray("apps").getString(k));
                        if (a != null && placed.add(a.id())) in.add(a);
                    }
                    if (!in.isEmpty()) page.add(o.has("name") ? new Store.Item(o.getString("name"), in) : new Store.Item(in.get(0)));
                }
                if (!page.isEmpty()) pages.add(page);
            }
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "the list of apps was not read", e);
        }
        List<Store.Item> rest = new ArrayList<>();
        for (App a : apps) if (!placed.contains(a.id())) rest.add(new Store.Item(a));
        if (!rest.isEmpty()) pages.add(rest);
    }

    /** In an order of the user's own, not by name. */
    static boolean own(Context c) {
        return Prefs.of(c).getBoolean(OWN, false);
    }

    static boolean kept(Context c) {
        return Prefs.of(c).contains(OWN);
    }

    static void own(Context c, boolean on) {
        Prefs.of(c).edit().putBoolean(OWN, on).apply();
    }

    /** So many to a page. By name, the folders come first. */
    List<List<Store.Item>> view(int room) {
        List<List<Store.Item>> out = new ArrayList<>();
        if (own(c)) {
            for (List<Store.Item> p : pages) for (int i = 0; i < p.size(); i += room) out.add(p.subList(i, Math.min(p.size(), i + room)));
            return out;
        }
        List<Store.Item> all = new ArrayList<>();
        for (List<Store.Item> p : pages) all.addAll(p);
        java.text.Collator by = java.text.Collator.getInstance();
        all.sort((a, b) -> a.folder() != b.folder() ? a.folder() ? -1 : 1 : by.compare(a.title(), b.title()));
        for (int i = 0; i < all.size(); i += room) out.add(all.subList(i, Math.min(all.size(), i + room)));
        return out;
    }

    List<Store.Item> folders() {
        List<Store.Item> out = new ArrayList<>();
        for (List<Store.Item> p : pages) for (Store.Item i : p) if (i.folder()) out.add(i);
        return out;
    }

    boolean has(Store.Item item) {
        for (List<Store.Item> p : pages) for (Store.Item i : p) if (same(i, item)) return true;
        return false;
    }

    /** The apps may have been read anew since something was held or opened: then they are the same by what they are called. */
    private static boolean same(Store.Item a, Store.Item b) {
        if (a == b) return true;
        if (!a.folder() || !b.folder() || a.apps.size() != b.apps.size()) return false;
        for (int i = 0; i < a.apps.size(); i++) if (!a.apps.get(i).id().equals(b.apps.get(i).id())) return false;
        return true;
    }

    private static int find(List<Store.Item> page, Store.Item folder) {
        for (int i = 0; i < page.size(); i++) if (same(page.get(i), folder)) return i;
        return -1;
    }

    /** By another name. */
    void name(Store.Item folder, String name) {
        for (List<Store.Item> p : pages) for (Store.Item i : p) if (same(i, folder)) i.name = name;
        save();
    }

    /** Into a folder, or, with none given, into a new one where the app stood. */
    Store.Item together(App app, Store.Item folder) {
        for (List<Store.Item> p : pages) for (int i = 0; i < p.size(); i++) {
            Store.Item it = p.get(i);
            if (it.folder() || !it.apps.get(0).id().equals(app.id())) continue;
            if (folder == null) {
                List<App> in = new ArrayList<>();
                in.add(app);
                folder = new Store.Item("", in);
                p.set(i, folder);
            } else {
                for (List<Store.Item> q : pages) if (find(q, folder) >= 0) folder = q.get(find(q, folder));
                p.remove(i);
                folder.apps.add(app);
            }
            save();
            return folder;
        }
        return folder;
    }

    /** Out of its folder, to stand behind it. */
    void out(App app, Store.Item folder) {
        for (List<Store.Item> p : pages) {
            int i = find(p, folder);
            if (i < 0) continue;
            folder = p.get(i);
            folder.apps.removeIf(a -> a.id().equals(app.id()));
            p.add(i + 1, new Store.Item(app));
            if (folder.apps.isEmpty()) p.remove(i);
            break;
        }
        save();
    }

    void ungroup(Store.Item folder) {
        for (List<Store.Item> p : pages) {
            int i = find(p, folder);
            if (i < 0) continue;
            p.remove(i);
            for (App a : folder.apps) p.add(i++, new Store.Item(a));
            break;
        }
        save();
    }

    void save() {
        try {
            Prefs.of(c).edit().putString(KEPT, write(pages)).apply();
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "the list of apps was not kept", e);
        }
    }

    private static String write(List<List<Store.Item>> pages) throws JSONException {
        JSONArray all = new JSONArray();
        for (List<Store.Item> p : pages) {
            JSONArray page = new JSONArray();
            for (Store.Item i : p) {
                JSONArray in = new JSONArray();
                for (App a : i.apps) in.put(a.id());
                JSONObject o = new JSONObject().put("apps", in);
                page.put(i.folder() ? o.put("name", i.name) : o);
            }
            all.put(page);
        }
        return all.toString();
    }

    /** As a home screen file has it. */
    static void take(Context c, JSONArray drawer, List<App> apps) throws JSONException {
        Set<App> placed = new HashSet<>();
        List<List<Store.Item>> pages = new ArrayList<>();
        for (int p = 0; p < drawer.length(); p++) {
            List<Store.Item> page = new ArrayList<>();
            for (int i = 0; i < drawer.getJSONArray(p).length(); i++) {
                JSONObject o = drawer.getJSONArray(p).getJSONObject(i);
                List<App> in = new ArrayList<>();
                if (o.has("app")) {
                    App a = Plan.app(o.getJSONArray("app"), apps);
                    if (a != null && placed.add(a)) page.add(new Store.Item(a));
                    continue;
                }
                JSONArray names = o.getJSONArray("apps");
                for (int k = 0; k < names.length(); k++) {
                    String s = names.getString(k);
                    if (s.startsWith("every:")) {  // all whose name has this in it
                        String part = s.substring(6).toLowerCase(Locale.ROOT);
                        for (App a : apps) if (a.key.contains(part) && placed.add(a)) in.add(a);
                        continue;
                    }
                    App a = Plan.app(new JSONArray().put(s), apps);
                    if (a != null && placed.add(a)) in.add(a);
                }
                if (!in.isEmpty()) page.add(new Store.Item(o.optString("folder"), in));
            }
            if (!page.isEmpty()) pages.add(page);
        }
        Prefs.of(c).edit().putString(KEPT, write(pages)).putBoolean(OWN, true).commit();
    }

    /** For a home screen file. */
    static JSONArray give(Context c) throws JSONException {
        JSONArray all = new JSONArray(Prefs.of(c).getString(KEPT, "[]")), out = new JSONArray();
        for (int p = 0; p < all.length(); p++) {
            JSONArray page = new JSONArray();
            for (int i = 0; i < all.getJSONArray(p).length(); i++) {
                JSONObject o = all.getJSONArray(p).getJSONObject(i);
                page.put(o.has("name") ? new JSONObject().put("folder", o.getString("name")).put("apps", o.getJSONArray("apps")) : new JSONObject().put("app", o.getJSONArray("apps")));
            }
            out.put(page);
        }
        return out;
    }
}
