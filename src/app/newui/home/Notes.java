// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * The phone's notifications, for the lock screen, where the user has given access to them.
 * They are read when the screen shows and kept nowhere; the app has no Internet permission.
 */
public final class Notes extends NotificationListenerService {
    private static volatile Notes connected;
    private static final java.util.Set<Runnable> WATCH = new java.util.concurrent.CopyOnWriteArraySet<>();

    static void watch(Runnable r) {
        WATCH.add(r);
    }

    static void unwatch(Runnable r) {
        WATCH.remove(r);
    }

    /** The apps with something new, for the dots on their icons. */
    static java.util.Set<String> apps() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (StatusBarNotification s : now()) out.add(s.getPackageName());
        return out;
    }

    static boolean allowed(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(new ComponentName(c, Notes.class).flattenToString());
    }

    /** What a lock screen shows: no running services, no groups' headers, nothing its app keeps secret. */
    static List<StatusBarNotification> now() {
        List<StatusBarNotification> out = new ArrayList<>();
        Notes n = connected;
        if (n == null) return out;
        try {
            StatusBarNotification[] all = n.getActiveNotifications();
            if (all == null) return out;
            for (StatusBarNotification s : all) {
                Notification x = s.getNotification();
                if (s.isOngoing() || (x.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                        || x.visibility == Notification.VISIBILITY_SECRET) continue;
                CharSequence title = x.extras.getCharSequence(Notification.EXTRA_TITLE);
                if (title != null && title.length() > 0) out.add(s);
            }
        } catch (SecurityException e) {
            return out;
        }
        out.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        return out;
    }

    @Override public void onListenerConnected() { connected = this; tell(); }
    @Override public void onListenerDisconnected() { connected = null; tell(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { tell(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { tell(); }

    private static void tell() {
        for (Runnable r : WATCH) r.run();
    }
}
