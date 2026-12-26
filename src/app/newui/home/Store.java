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
    static final int DOCK = 5, NOW = 2;

    /** An app; a folder of apps where there is a name; one of this app's cards; or a widget of another app. The last two may take several places. */
    static final class Item {
        String name;  // null: one app
        final List<App> apps = new ArrayList<>();
        String card;      // a card of this app's own; "hole" for a place a widget is to come to
        String provider;  // for a hole: which widget, if that is known
        int widget;       // the number Android gave the widget
        int w = 1, h = 1;

        Item(String card, int widget, int w, int h) {
            this.card = card;
            this.widget = widget;
            this.w = w;
            this.h = h;
        }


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

        /** Neither an app nor a folder. */
        boolean large() {
            return apps.isEmpty();
        }

        /** A folder over several places, its apps to be opened right there. */
        boolean wide() {
            return folder() && (w > 1 || h > 1);
        }

        String title() {
            if (large()) return "";
            return folder() ? name : apps.get(0).name;
        }
    }

    private final Context c;
    final int columns, rows;
    final List<Item[]> pages = new ArrayList<>();
    final List<Item> dock = new ArrayList<>();

    Store(Context c) {
        this(c, Prefs.columns(c), Prefs.rows(c));
    }

    Store(Context c, int columns, int rows) {
        this.rows = rows;
        this.c = c;
        this.columns = columns;
    }

    int places(int page) {
        return columns * rows;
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
            int was = Prefs.of(c).getInt("layout-columns", columns), wasRows = Prefs.of(c).getInt("layout-rows", rows);
            for (int p = 0; p < all.length(); p++) {
                JSONObject page = all.getJSONObject(p);
                Item[] at = new Item[places(p)];
                List<Item> rest = new ArrayList<>();
                Map<Item, Integer> wanted = new HashMap<>();
                for (java.util.Iterator<String> i = page.keys(); i.hasNext();) {
                    String key = i.next();
                    Item item = read(page.getJSONObject(key), by);
                    if (item == null) continue;
                    int k = Integer.parseInt(key);
                    if (was != columns) {  // the same row and column of a wider or narrower page
                        int col = k % was;
                        if (item.large() && col + item.w == was && columns > was) item.w = columns - col;  // to the edge, as before
                        else if (item.large() && col < columns) item.w = Math.min(item.w, columns - col);
                        k = col < columns ? k / was * columns + col : places(p);
                    }
                    if (wasRows < rows && "search".equals(item.card) && k / columns == wasRows - 1) k += (rows - wasRows) * columns;
                    item.w = Math.min(item.w, columns);
                    item.h = Math.min(item.h, rows);
                    wanted.put(item, k);
                    if (free(at, k, item.w, item.h, null)) at[k] = item;
                    else rest.add(item);  // there are fewer places than there were
                }
                pages.add(at);
                rest.sort((a, b) -> Boolean.compare(b.large(), a.large()));
                for (Item item : rest) {  // a bar at the foot stays at the foot
                    int k = wanted.get(item), to = Math.min(k / columns, rows - item.h) * columns + Math.min(k % columns, columns - item.w);
                    if (!item.large() || !lay(p, to, item)) add(item);
                }
            }
            JSONArray d = new JSONArray(Prefs.of(c).getString(Prefs.DOCK, "[]"));
            for (int i = 0; i < d.length() && dock.size() < DOCK; i++) {
                Item item = read(d.getJSONObject(i), by);
                if (item == null) continue;
                item.w = item.h = 1;
                dock.add(item);
            }
        } catch (JSONException | NumberFormatException e) {
            pages.clear();
            dock.clear();
            fresh(apps);
            return;
        }
        if (pages.isEmpty()) pages.add(new Item[places(0)]);
        int grid = Prefs.of(c).getInt("grid", 0);
        if (grid < 1) {
            // Arranged when the dock came with four: its fifth place is filled, once.
            for (App a : Apps.basics(c, apps)) {
                if (dock.size() >= DOCK) break;
                boolean there = false;
                for (Item i : dock) there |= i.apps.contains(a);
                if (there) continue;
                for (Item[] page : pages) for (int i = 0; i < page.length; i++) if (page[i] != null && !page[i].folder() && page[i].apps.contains(a)) page[i] = null;
                dock.add(new Item(a));
            }
        }
        if (grid < NOW) {
            // Arranged when what stands over the first page's apps was no part of the grid.
            Item[] was = pages.get(0), now = new Item[places(0)];
            pages.set(0, now);
            int from = cards(now);
            List<Item> rest = new ArrayList<>();
            for (int i = 0; i < was.length; i++) {
                if (was[i] == null) continue;
                if (free(now, i + from, 1, 1, null)) now[i + from] = was[i];
                else rest.add(was[i]);
            }
            for (Item i : rest) add(i);
            Prefs.of(c).edit().putInt("grid", NOW).apply();
            save();
        }
    }

    /** This app's cards on the first page; where the apps begin under them. */
    private int cards(Item[] at) {
        if (!Prefs.cards(c)) {
            at[0] = new Item("horizon", 0, columns, 2);
            return 2 * columns;
        }
        at[0] = new Item("clock", 0, columns, 1);
        at[columns] = new Item("keys", 0, columns, 1);
        at[2 * columns] = new Item("weather", 0, columns - 2, 1);
        at[3 * columns - 2] = new Item("battery", 0, 2, 1);
        at[(rows - 1) * columns] = new Item("search", 0, columns, 1);
        return 3 * columns;
    }

    /** A page of another arrangement, on this one's grid; what finds no place there is added behind. */
    Item[] adopt(Store from, int page) {
        Item[] was = from.pages.get(page), now = new Item[places(0)];
        List<Item> rest = new ArrayList<>();
        for (int i = 0; i < was.length; i++) {
            Item it = was[i];
            if (it == null) continue;
            if (it.w == from.columns) it.w = columns;
            it.w = Math.min(it.w, columns);
            it.h = Math.min(it.h, rows);
            int k = Math.min(i / from.columns, rows - it.h) * columns + Math.min(i % from.columns, columns - it.w);
            if (free(now, k, it.w, it.h, null)) now[k] = it;
            else rest.add(it);
        }
        for (Item it : rest) {
            for (int k = 0; k < now.length; k++) if (free(now, k, it.w, it.h, null)) {
                now[k] = it;
                it = null;
                break;
            }
            if (it != null) left.add(it);
        }
        return now;
    }

    /** What adopt() had no place for: to be added once the page is in. */
    final List<Item> left = new ArrayList<>();

    /** The same page once more. A widget of another app cannot be shown twice under one number: it comes as a place for the same one. */
    Item[] twin(Item[] page, java.util.function.IntFunction<String> provider) {
        Item[] out = new Item[page.length];
        for (int i = 0; i < page.length; i++) {
            Item it = page[i];
            if (it == null) continue;
            if (it.large()) {
                out[i] = new Item(it.widget != 0 ? "hole" : it.card, 0, it.w, it.h);
                out[i].provider = it.widget != 0 ? provider.apply(it.widget) : it.provider;
            } else {
                out[i] = it.folder() ? new Item(it.name, it.apps) : new Item(it.apps.get(0));
                out[i].w = it.w;
                out[i].h = it.h;
            }
        }
        return out;
    }

    // ---- places ----

    /** What covers each place of a page. */
    Item[] covered(Item[] page) {
        Item[] out = new Item[page.length];
        for (int i = 0; i < page.length; i++) {
            Item it = page[i];
            if (it == null) continue;
            for (int y = 0; y < it.h; y++) for (int x = 0; x < it.w; x++) {
                int k = i + y * columns + x;
                if (k < out.length) out[k] = it;
            }
        }
        return out;
    }

    /** Whether something so large fits there, without `but` itself counting. */
    boolean free(Item[] page, int place, int w, int h, Item but) {
        if (place < 0 || place % columns + w > columns || place / columns + h > page.length / columns) return false;
        Item[] on = covered(page);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            Item i = on[place + y * columns + x];
            if (i != null && i != but) return false;
        }
        return true;
    }

    /** Lays something large there; the apps that were there find other places. False where another large thing is in the way. */
    boolean lay(int page, int place, Item item) {
        Item[] at = pages.get(page);
        if (place < 0 || place % columns + item.w > columns || place / columns + item.h > at.length / columns) return false;
        Item[] on = covered(at);
        List<Item> gone = new ArrayList<>();
        for (int y = 0; y < item.h; y++) for (int x = 0; x < item.w; x++) {
            Item i = on[place + y * columns + x];
            if (i == null || i == item) continue;
            if (i.large() || i.wide()) return false;
            gone.add(i);
        }
        for (int i = 0; i < at.length; i++) if (at[i] == item || gone.contains(at[i])) at[i] = null;
        at[place] = item;
        for (Item i : gone) if (!near(page, place, i)) add(i);
        return true;
    }

    /** Into the free place of a page that is nearest to one. */
    boolean near(int page, int place, Item item) {
        Item[] at = pages.get(page);
        int best = -1;
        double far = 1e9;
        for (int i = 0; i < at.length; i++) {
            if (!free(at, i, item.w, item.h, null)) continue;
            double d = Math.hypot(i % columns - place % columns, i / columns - place / columns);
            if (d < far) {
                far = d;
                best = i;
            }
        }
        if (best >= 0) at[best] = item;
        return best >= 0;
    }

    private Item read(JSONObject o, Map<String, App> by) throws JSONException {
        if (o.has("card") || o.has("widget")) {
            Item i = new Item(o.has("card") ? o.getString("card") : null, o.optInt("widget"), Math.max(1, o.optInt("w", 1)), Math.max(1, o.optInt("h", 1)));
            i.provider = o.has("provider") ? o.getString("provider") : null;
            return i;
        }
        List<App> in = new ArrayList<>();
        JSONArray keys = o.getJSONArray("apps");
        for (int i = 0; i < keys.length(); i++) {
            App a = by.get(keys.getString(i));
            if (a != null) in.add(a);  // else it was uninstalled
        }
        if (in.isEmpty()) return null;
        if (!o.has("name") || in.size() < 2) return new Item(in.get(0));
        Item f = new Item(o.getString("name"), in);
        f.w = Math.max(1, o.optInt("w", 1));
        f.h = Math.max(1, o.optInt("h", 1));
        return f;
    }

    private static JSONObject write(Item item) throws JSONException {
        if (item.large()) {
            JSONObject o = new JSONObject().put("w", item.w).put("h", item.h);
            if (item.card != null) o.put("card", item.card);
            else o.put("widget", item.widget);
            if (item.provider != null) o.put("provider", item.provider);
            return o;
        }
        JSONArray keys = new JSONArray();
        for (App a : item.apps) keys.put(a.id());
        JSONObject o = new JSONObject().put("apps", keys);
        return item.folder() ? o.put("name", item.name).put("w", item.w).put("h", item.h) : o;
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
            Prefs.of(c).edit().putString(Prefs.LAYOUT, all.toString()).putString(Prefs.DOCK, d.toString()).putInt("layout-columns", columns).putInt("layout-rows", rows).apply();
        } catch (JSONException e) {
            android.util.Log.w("NewUI", "the layout was not saved", e);
        }
    }

    private static Item plain(Item item) {
        if (item == null || item.large() && item.card == null && item.widget == 0) return null;
        return item.folder() && item.apps.size() == 1 ? new Item(item.apps.get(0)) : item;
    }

    static boolean empty(Item[] page) {
        for (Item i : page) if (i != null) return false;
        return true;
    }

    /** Into the first place with room for it. */
    void add(Item item) {
        for (Item[] page : pages) {
            for (int i = 0; i < page.length; i++) {
                if (free(page, i, item.w, item.h, null)) {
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
        Store own = Plan.own(c, apps);
        if (own != null && own.columns == columns && own.rows == rows) {
            pages.addAll(own.pages);
            dock.addAll(own.dock);
            Prefs.of(c).edit().putInt("grid", NOW).putBoolean("bring", true).apply();
            save();
            return;
        }
        for (App a : Apps.basics(c, apps)) dock.add(new Item(a));
        Prefs.of(c).edit().putInt("grid", NOW).apply();
        Set<App> used = new HashSet<>();
        for (Item i : dock) used.add(i.apps.get(0));
        pages.add(new Item[places(0)]);
        Item[] first = pages.get(0);
        String[] wanted = {"gallery", "photos", "calendar", "clock", "settings", "play store", "youtube", "maps", "gmail", "whatsapp", "instagram", "weather", "notes", "music", "files"};
        int from = cards(first), n = 0, full = (Prefs.cards(c) ? rows - 4 : rows - 3) * columns;
        for (String w : wanted) {
            for (App a : apps) {
                if (n < full && !used.contains(a) && a.key.contains(w)) {
                    first[from + n++] = new Item(a);
                    used.add(a);
                    break;
                }
            }
        }
        for (App a : apps) {
            if (n >= full) break;
            if (used.add(a)) first[from + n++] = new Item(a);
        }
        int[] groups = {R.string.group_social, R.string.group_games, R.string.group_entertainment, R.string.group_shopping, R.string.group_productivity,
            R.string.group_creativity, R.string.group_finance, R.string.group_travel, R.string.group_utilities};
        for (int g : groups) {
            List<App> in = new ArrayList<>();
            for (App a : apps) if (a.group == g && !used.contains(a)) in.add(a);
            if (in.size() < 2) continue;
            used.addAll(in);
            Item folder = new Item(c.getString(g), in);
            add(folder);
        }
        save();
    }
}
