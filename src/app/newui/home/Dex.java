// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

/**
 * Opens New UI Desktop, filling the screen, when Samsung DeX starts on a monitor, and closes it
 * when the monitor goes. DeX lets no app take its own desktop's place; this lays ours over it. As
 * with the lock screen, only the default home app may open a screen by itself.
 */
final class Dex implements DisplayManager.DisplayListener {
    private static final int TRIES = 8;
    private static final long WAIT = 1500;

    private static Dex one;
    private final Context c;
    private int left = -1, coming = -1;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Dex(Context c) {
        this.c = c;
    }

    static void watch(Context c) {
        Dex d = new Dex(c.getApplicationContext());
        one = d;
        c.getSystemService(DisplayManager.class).registerDisplayListener(d, d.main);
    }

    static boolean auto(Context c) {
        return Prefs.on(c, Prefs.DEX);
    }

    /** A second screen that is a desktop: DeX's, or Android's own where its developer option asks for one. A mirror is neither. */
    static boolean on(Context c) {
        try {
            Object manager = c.getSystemService("desktopmode");
            if (manager != null) {
                Object state = manager.getClass().getMethod("getDesktopModeState").invoke(manager);
                int now = (int) state.getClass().getMethod("getEnabled").invoke(state);
                if (now == state.getClass().getField("ENABLED").getInt(null)) return true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // No Samsung, or one that says it another way.
        }
        return desk(c.getResources().getConfiguration())
                || Settings.Global.getInt(c.getContentResolver(), "force_desktop_mode_on_external_displays", 0) == 1;
    }

    private static boolean desk(Configuration now) {
        try {
            return Configuration.class.getField("semDesktopModeEnabled").getInt(now)
                    == Configuration.class.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** A screen beside the phone's own that shows what apps give it: a monitor, by wire or not. */
    static Display screen(Context c) {
        for (Display d : c.getSystemService(DisplayManager.class).getDisplays()) if (monitor(d)) return d;
        return null;
    }

    private static boolean monitor(Display d) {
        return d != null && d.getDisplayId() != Display.DEFAULT_DISPLAY && (d.getFlags() & Display.FLAG_PRESENTATION) != 0 && (d.getFlags() & Display.FLAG_PRIVATE) == 0;
    }

    /**
     * Since One UI 8, DeX is Android's own desktop, and an app is not told that a monitor shows one.
     * There every monitor counts; one that only mirrors the phone then shows the desktop instead.
     */
    private static boolean untold() {
        return android.os.Build.VERSION.SDK_INT >= 36 && "samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER);
    }

    /** A monitor that was there before this app was, or before it was allowed to open anything. */
    static void check(Context c) {
        Display d = screen(c);
        if (d != null && one != null && DesktopActivity.open == null && one.left != d.getDisplayId() && one.coming != d.getDisplayId()) one.later(d.getDisplayId(), TRIES);
    }

    /** Asked for by the user, who may have left it before. */
    static void begin(Context c, int id) {
        if (one != null) one.left = -1;
        try {
            c.startActivity(new Intent(c, DesktopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), full(c, id));
        } catch (RuntimeException e) {
            Log.w("NewUI", "no desktop on this screen", e);
            android.widget.Toast.makeText(c, R.string.failed, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** The user left the desktop: it does not come back by itself on this screen. */
    static void leave(int id) {
        if (one != null) one.left = id;
    }

    @Override
    public void onDisplayAdded(int id) {
        if (id != Display.DEFAULT_DISPLAY) later(id, TRIES);
    }

    @Override
    public void onDisplayRemoved(int id) {
        main.removeCallbacksAndMessages(id);
        if (left == id) left = -1;
        if (coming == id) coming = -1;
        // Its windows would move to the phone.
        DesktopActivity open = DesktopActivity.open;
        if (open != null && open.shownOn == id) open.finishAndRemoveTask();
    }

    @Override
    public void onDisplayChanged(int id) { }

    /** DeX takes some seconds to be there after its screen is. */
    private void later(int id, int tries) {
        coming = id;
        main.postAtTime(() -> {
            Display d = c.getSystemService(DisplayManager.class).getDisplay(id);
            if (d == null || !auto(c) || !Prefs.isDefaultHome(c)) {
                coming = -1;
                return;
            }
            boolean desk = on(c);
            if (!desk) {
                try {
                    desk = desk(c.createDisplayContext(d).getResources().getConfiguration());
                } catch (RuntimeException e) {
                    Log.w("NewUI", "a screen without a context", e);
                }
            }
            if (!desk && tries <= TRIES - 2) desk = untold() && monitor(d);
            if (desk) {
                start(id);
                again(id, 3);
            } else if (tries > 1) {
                later(id, tries - 1);
            } else {
                coming = -1;
            }
        }, id, android.os.SystemClock.uptimeMillis() + WAIT);
    }

    /** DeX's own desktop may come up after ours, and over it: then ours comes once more. */
    private void again(int id, int times) {
        main.postAtTime(() -> {
            DesktopActivity open = DesktopActivity.open;
            boolean there = open != null && open.shownOn == id && (open.shows || open.used);
            if (c.getSystemService(DisplayManager.class).getDisplay(id) == null || left == id) {
                coming = -1;
                return;
            }
            if (!there) start(id);
            if (times > 1) again(id, times - 1);
            else coming = -1;
        }, id, android.os.SystemClock.uptimeMillis() + 2500);
    }

    private void start(int id) {
        try {
            c.startActivity(new Intent(c, DesktopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), full(c, id));
        } catch (RuntimeException e) {
            Log.w("NewUI", "no desktop on this screen", e);
        }
    }

    /** On a given screen, all of it: empty bounds say so to DeX, the windowing mode to Android. */
    static Bundle full(Context c, int id) {
        ActivityOptions o = ActivityOptions.makeBasic();
        Rect at = new Rect(0, 0, 0, 0);
        if (android.os.Build.VERSION.SDK_INT >= 35) {  // there a window gets the size asked for: the screen's
            Display d = c.getSystemService(DisplayManager.class).getDisplay(id);
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            if (d != null) d.getRealMetrics(m);
            at.set(0, 0, m.widthPixels, m.heightPixels);
        }
        o.setLaunchBounds(at);
        if (android.os.Build.VERSION.SDK_INT >= 26) o.setLaunchDisplayId(id);
        Bundle b = o.toBundle();
        b.putInt("android.activity.windowingMode", 1);  // WINDOWING_MODE_FULLSCREEN
        return b;
    }
}
