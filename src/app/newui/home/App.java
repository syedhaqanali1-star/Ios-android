// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.graphics.drawable.Drawable;

import java.util.Locale;

/** An app on the home screen. */
final class App {
    final String name, key;
    final Drawable icon;
    final ComponentName component;
    long installed;
    int group = R.string.group_other;

    App(String name, Drawable icon, ComponentName component) {
        this.name = name;
        this.key = name.toLowerCase(Locale.getDefault());
        this.icon = icon;
        this.component = component;
    }

    String id() {
        return component.flattenToShortString();
    }

    String pkg() {
        return component.getPackageName();
    }

    /** What the app says it is, else what its name says, else a system app is a utility. */
    static int group(ApplicationInfo info, String name) {
        String s = (info.packageName + " " + name).toLowerCase(Locale.ROOT);
        if (has(s, "bank", "paypal", "wallet", "cashapp", "cash app", "venmo", "zelle", "finance", "credit", "invest", "crypto", "money"))
            return R.string.group_finance;
        if (has(s, "shop", "store.a", "amazon", "alibaba", "aliexpress", "ebay", "etsy", "walmart", "target", "bestbuy", "temu", "shein"))
            return R.string.group_shopping;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            switch (info.category) {
                case ApplicationInfo.CATEGORY_GAME: return R.string.group_games;
                case ApplicationInfo.CATEGORY_AUDIO:
                case ApplicationInfo.CATEGORY_VIDEO: return R.string.group_entertainment;
                case ApplicationInfo.CATEGORY_IMAGE: return R.string.group_creativity;
                case ApplicationInfo.CATEGORY_SOCIAL: return R.string.group_social;
                case ApplicationInfo.CATEGORY_NEWS: return R.string.group_reading;
                case ApplicationInfo.CATEGORY_MAPS: return R.string.group_travel;
                case ApplicationInfo.CATEGORY_PRODUCTIVITY: return R.string.group_productivity;
                default: break;
            }
        }
        if (has(s, "whatsapp", "instagram", "facebook", "messeng", "messag", "telegram", "snapchat", "discord", "twitter", "tiktok", "musically", "reddit", "dialer", "contacts", "phone"))
            return R.string.group_social;
        if (has(s, "game", "minecraft", "roblox", "supercell", "brawl", "clash")) return R.string.group_games;
        if (has(s, "music", "youtube", "netflix", "spotify", "video", "tv", "disney", "hulu", "podcast")) return R.string.group_entertainment;
        if (has(s, "camera", "photo", "gallery", "canva", "bandlab", "edit", "draw", "paint")) return R.string.group_creativity;
        if (has(s, "maps", "uber", "lyft", "travel", "airline", "waze", "transit")) return R.string.group_travel;
        if (has(s, "docs", "drive", "gmail", "mail", "calendar", "note", "office", "excel", "word", "acrobat", "claude", "gpt", "github", "base44"))
            return R.string.group_productivity;
        if (has(s, "book", "news", "kindle", "quran", "bible", "read")) return R.string.group_reading;
        return (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? R.string.group_utilities : R.string.group_other;
    }

    private static boolean has(String s, String... words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }
}
