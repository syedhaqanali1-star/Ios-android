// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.io.File;
import java.util.Calendar;

/** What the user chose. */
final class Prefs {
    static final String THEME = "theme", ACCENT = "accent", SKY = "sky", ICONS = "icons", COLUMNS = "columns", ROWS = "rows", SIZE = "icon-size", LABELS = "labels",
            TOP = "top", PULL = "pull", LOCK = "lock", LOCK_TEXT = "lock-text", DEX = "dex", LAYOUT = "layout", DOCK = "dock", NOTE = "note",
            WIDGETS = "widgets", DESK = "desk-dock", FONT = "font", LIST = "list";
    static final String CRYSTAL = "crystal", SMOKE = "smoke", FROST = "frost", AURORA = "aurora", AUTO = "auto";
    static final String ENGINE = "engine", PHONE = "phone", NIGHT = "night", GLASS = "glass", ORIGINAL = "original", LINE = "line", BUBBLE = "bubble";
    static final String PHOTO = "photo";
    static final int[] ACCENTS = {0xFF6FB7FF, 0xFF5FE0C2, 0xFFA5E36A, 0xFFFFCB57, 0xFFFF9566, 0xFFFF7D9C, 0xFFB79BFF, 0xFFE6EAF2};

    private Prefs() { }

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("newui", Context.MODE_PRIVATE);
    }

    static SharedPreferences uses(Context c) {
        return c.getSharedPreferences("uses", Context.MODE_PRIVATE);
    }

    static String text(Context c, String key) {
        String other = "";
        switch (key) {
            case THEME: other = CRYSTAL; break;
            case SKY: other = "silk"; break;
            case ICONS: other = NIGHT; break;
            case TOP: other = "cards"; break;
            case ENGINE: other = "google"; break;
            case PULL: other = "search"; break;
            default: break;
        }
        return of(c).getString(key, other);
    }

    static boolean on(Context c, String key) {
        return of(c).getBoolean(key, !LOCK_TEXT.equals(key) && !FONT.equals(key) && !LIST.equals(key));
    }

    static int accent(Context c) {
        return of(c).getInt(ACCENT, ACCENTS[0]);
    }

    static int columns(Context c) {
        return of(c).getInt(COLUMNS, 4);
    }

    /** Cards over the apps of the first page, or a large clock over a page full of them. */
    static boolean cards(Context c) {
        return "cards".equals(text(c, TOP));
    }

    static int rows(Context c) {
        return of(c).getInt(ROWS, 6);
    }

    static int icon(Context c) {
        return of(c).getInt(SIZE, 58);
    }

    static File photo(Context c) {
        return new File(c.getFilesDir(), "photo.jpg");
    }

    /** All that the screens are built from: where it changes, they are built again. The living sky changes by the hour. */
    static String look(Context c) {
        String sky = text(c, SKY);
        return of(c).getLong("arranged", 0) + text(c, THEME) + accent(c) + text(c, ICONS) + hidden(c).size() + ":" + columns(c) + "x" + rows(c) + "/" + icon(c) + on(c, LABELS) + on(c, FONT) + text(c, ENGINE) + sky
                + (PHOTO.equals(sky) ? photo(c).lastModified() : "living".equals(sky) ? Calendar.getInstance().get(Calendar.HOUR_OF_DAY) : 0);
    }

    static boolean isDefaultHome(Context c) {
        ResolveInfo r = c.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && c.getPackageName().equals(r.activityInfo.packageName);
    }

    /** The apps left out of the list and the search. */
    static java.util.Set<String> hidden(Context c) {
        return new java.util.HashSet<>(of(c).getStringSet("hidden", new java.util.HashSet<>()));
    }

    static void hide(Context c, String id, boolean on) {
        java.util.Set<String> all = hidden(c);
        if (on) all.add(id);
        else all.remove(id);
        of(c).edit().putStringSet("hidden", all).apply();
    }

    static void used(Context c, App app) {
        String key = app.id();
        uses(c).edit().putInt(key, uses(c).getInt(key, 0) + 1).apply();
    }
}
