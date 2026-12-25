// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.provider.MediaStore;
import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.List;

/** The phone's apps, for the home screen and for the desktop. */
final class Apps {
    private Apps() { }

    /** Every app with its icon, by name. Slow: not on the main thread. */
    static List<App> read(Context c, int size, String style, int tint) {
        List<App> found = new ArrayList<>();
        try {
            for (LauncherActivityInfo info : c.getSystemService(LauncherApps.class).getActivityList(null, Process.myUserHandle())) {
                if (c.getPackageName().equals(info.getComponentName().getPackageName())) continue;
                App app = new App(String.valueOf(info.getLabel()), Icons.make(c, Prefs.PHONE.equals(style) ? themed(c, info) : icon(c, info), size, style, tint), info.getComponentName());
                app.installed = info.getFirstInstallTime();
                app.group = App.group(info.getApplicationInfo(), app.name);
                found.add(app);
            }
        } catch (SecurityException | IllegalStateException e) {
            android.util.Log.w("NewUI", "apps unavailable", e);
        }
        java.text.Collator order = java.text.Collator.getInstance();
        found.sort((a, b) -> order.compare(a.name, b.name));
        return found;
    }

    /**
     * An app's own icon. Read from the app's resources, not through the launcher service, which on
     * some phones answers with the theme's icons.
     */
    private static Drawable icon(Context c, LauncherActivityInfo info) {
        Drawable own = null;
        try {
            PackageManager pm = c.getPackageManager();
            int id = pm.getActivityInfo(info.getComponentName(), 0).getIconResource();
            Resources res = pm.getResourcesForApplication(info.getApplicationInfo());
            if (id != 0) own = res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
            // The service's icon will do.
        }
        return own != null ? own : info.getIcon(0);
    }

    /** The icon as the phone's own home screen shows it. Samsung's dresses icons in the theme and says how through a call of its own. */
    private static Drawable themed(Context c, LauncherActivityInfo info) {
        PackageManager pm = c.getPackageManager();
        for (String name : new String[] {"semGetActivityIconForIconTray", "getActivityIconForIconTray"}) {
            try {
                Object d = pm.getClass().getMethod(name, android.content.ComponentName.class, int.class).invoke(pm, info.getComponentName(), 1);
                if (d instanceof Drawable) return (Drawable) d;
            } catch (ReflectiveOperationException | RuntimeException e) {
                // Not this phone, or not this version.
            }
        }
        return info.getIcon(DisplayMetrics.DENSITY_XXHIGH);
    }

    /** Phone, messages, browser and camera: whichever of the apps the user has for them. */
    static List<App> basics(Context c, List<App> apps) {
        Intent[] kinds = {
            new Intent(Intent.ACTION_DIAL),
            new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        };
        List<App> used = new ArrayList<>();
        for (Intent kind : kinds) {
            ResolveInfo r = c.getPackageManager().resolveActivity(kind, PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || r.activityInfo == null) continue;
            App app = null;
            for (App a : apps) {
                if (!a.component.getPackageName().equals(r.activityInfo.packageName) || used.contains(a)) continue;
                if (app == null || a.component.getClassName().equals(r.activityInfo.name)) app = a;
            }
            if (app != null) used.add(app);
        }
        for (String more : new String[] {"gallery", "photos", "music", "settings", "clock", "mail"}) {  // up to a full dock
            for (App a : apps) if (used.size() < Store.DOCK && !used.contains(a) && a.key.contains(more)) { used.add(a); break; }
        }
        return used;
    }
}
