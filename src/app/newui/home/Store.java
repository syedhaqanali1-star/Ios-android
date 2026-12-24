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
import java.util.Map;
import java.util.Set;

/** What lies where on the home screen: apps and folders in the places of the pages, and in the dock. */
final class Store {
    static final int DOCK = 5, ROWS = 6, UNDER = 3;

    /** An app, or a folder of apps where there is a name. */
    static final class Item {
        String name;  // null: one app
        final List<App> apps = new ArrayList<>();

        Item(App app) {
            apps.add(app);
        }

        Item(String name, List<App> in) {
            this.name = name;
            apps.addAll(in);
        }

        boolean folder() {
            return name != null;
        }

        String title() {
            return folder() ? name : apps.get(0).name;
        }
    }

    private final Context c;
    final int columns;
    final List<Item[]> pages = new ArrayList<>();
    final List<Item> dock = new ArrayList<>();

    Store(Context c, int columns) {
        this.c = c;
        this.columns = columns;
    }

    /** Under the cards of the first page there are three rows, else six. */
    int places(int page) {
        return columns * (page == 0 && Prefs.cards(c) ? UNDER : ROWS);
    }

    void load(List<App> apps) {
        pages.clear();
        dock.clear();
        String saved = Prefs.of(c).getString(Prefs.LAYOUT, null);
        if (saved == null) {
            fresh(apps);
            return;
        }
        Map<String, App> by = new HashMap<>();
        for (App a : apps) by.put(a.id(), a);
        try {
            JSONArray all = new JSONArray(saved);
            for (int p = 0; p < all.length(); p++) {
                JSONObject page = all.getJSONObject(p);
                Item[] at = new Item[places(p)];
                List<Item> rest = new ArrayList<>();
                for (java.util.Iterator<String> i = page.keys(); i.hasNext();) {
                    String key = i.next();
                    Item item = read(page.getJSONObject(key), by);
                    if (item == null) continue;
                    int k = Integer.parseInt(key);
                    if (k < at.length && at[k] == null) at[k] = item;
                    else rest.add(item);  // there are fewer places than there were
                }
                pages.add(at);
                for (Item item : rest) add(item);
            }
            JSONArray d = new JSONArray(Prefs.of(c).getString(Prefs.DOCK, "[]"));
            for (int i = 0; i < d.length() && dock.size() < DOCK; i++) {
                Item item = read(d.getJSONObject(i), by);
                if (item != null) dock.add(item);
            }
        } catch (JSONException | NumberFormatException e) {
            pages.clear();
            dock.clear();
            fresh(apps);
            return;
        }
        if (pages.isEmpty()) pages.add(new Item[places(0)]);
        if (Prefs.of(c).getInt("grid", 0) < 1) {
            // Arranged when the dock came with four: its fifth place is filled, once.
            for (App a : Apps.basics(c, apps)) {
                if (dock.size() >= DOCK) break;
                boolean there = false;
                for (Item i : dock) there |= i.apps.contains(a);
                if (there) continue;
                for (Item[] page : pages) for (int i = 0; i < page.length; i++) if (page[i] != null && !page[i].folder() && page[i].apps.contains(a)) page[i] = null;
                dock.add(new Item(a));
            }
            Prefs.of(c).edit().putInt("grid", 1).apply();
            save();
        }
    }

    private static Item read(JSONObject o, Map<String, App> by) throws JSONException {
        List<App> in = new ArrayList<>();
        JSONArray keys = o.getJSONArray("apps");
        for (int i = 0; i < keys.length(); i++) {
            App a = by.get(keys.getString(i));
            if (a != null) in.add(a);  // else it was uninstalled
        }
        if (in.isEmpty()) return null;
        return o.has("name") && in.size() > 1 ? new Item(o.getString("name"), in) : new Item(in.get(0));
    }

    private static JSONObject write(Item item) throws JSONException {
        JSONArray keys = new JSONArray();
        for (App a : item.apps) keys.put(a.id());
        JSONObject o = new JSONObject().put("apps", keys);
        return item.folder() ? o.put("name", item.name) : o;
    }

    void save() {
        // An empty last page goes; a folder left with one app is that app.
        for (Item[] page : pages) for (int i = 0; i < page.length; i++) page[i] = plain(page[i]);
        for (int i = dock.size() - 1; i >= 0; i--) {
            Item item = plain(dock.get(i));
            if (item == null) dock.remove(i);
            else dock.set(i, item);
        }
        while (pages.size() > 1 && empty(pages.get(pages.size() - 1))) pages.remove(pages.size() - 1);
        try {
            JSONArray all = new JSONArray(), d = new JSONArray();
            for (Item[] page : pages) {
                JSONObject o = new JSONObject();
                for (int i = 0; i < page.length; i++) if (page[i] != null) o.put(String.valueOf(i), write(page[i]));
                all.put(o);
            }
            for (Item item : dock) d.put(write(item));
            Prefs.of(c).edit().putString(Prefs.LAYOUT, all.toString()).putString(Prefs.DOCK, d.toString()).apply();
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "the layout was not saved", e);
        }
    }

    private static Item plain(Item item) {
        if (item == null || item.apps.isEmpty()) return null;
        return item.folder() && item.apps.size() == 1 ? new Item(item.apps.get(0)) : item;
    }

    static boolean empty(Item[] page) {
        for (Item i : page) if (i != null) return false;
        return true;
    }

    /** Into the first free place, from the second page's on where the first is full. */
    void add(Item item) {
        for (Item[] page : pages) {
            for (int i = 0; i < page.length; i++) {
                if (page[i] == null) {
                    page[i] = item;
                    return;
                }
            }
        }
        Item[] page = new Item[places(pages.size())];
        page[0] = item;
        pages.add(page);
    }

    boolean has(App app) {
        for (Item[] page : pages) for (Item i : page) if (i != null && i.apps.contains(app)) return true;
        for (Item i : dock) if (i.apps.contains(app)) return true;
        return false;
    }

    /** The first arrangement: the apps most phones are used for, folders of the rest by kind. */
    private void fresh(List<App> apps) {
        for (App a : Apps.basics(c, apps)) dock.add(new Item(a));
        Prefs.of(c).edit().putInt("grid", 1).apply();
        Set<App> used = new HashSet<>();
        for (Item i : dock) used.add(i.apps.get(0));
        pages.add(new Item[places(0)]);
        Item[] first = pages.get(0);
        String[] wanted = {"gallery", "photos", "calendar", "clock", "settings", "play store", "youtube", "maps", "gmail", "whatsapp", "instagram", "weather", "notes", "music", "files"};
        int n = 0, full = Prefs.cards(c) ? places(0) : 4 * columns;
        for (String w : wanted) {
            for (App a : apps) {
                if (n < full && !used.contains(a) && a.key.contains(w)) {
                    first[n++] = new Item(a);
                    used.add(a);
                    break;
                }
            }
        }
        for (App a : apps) {
            if (n >= full) break;
            if (used.add(a)) first[n++] = new Item(a);
        }
        int[] groups = {R.string.group_social, R.string.group_games, R.string.group_entertainment, R.string.group_shopping, R.string.group_productivity,
            R.string.group_creativity, R.string.group_finance, R.string.group_travel, R.string.group_utilities};
        for (int g : groups) {
            List<App> in = new ArrayList<>();
            for (App a : apps) if (a.group == g && !used.contains(a)) in.add(a);
            if (in.size() < 2) continue;
            used.addAll(in);
            Item folder = new Item(c.getString(g), in);
            if (n < places(0)) first[n++] = folder;
            else add(folder);
        }
        save();
    }
}
