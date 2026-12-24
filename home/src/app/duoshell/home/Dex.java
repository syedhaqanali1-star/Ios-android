// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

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
 * Opens DuoShell Desktop, filling the screen, when Samsung DeX starts on a monitor, and closes it
 * when the monitor goes. DeX lets no app take its own desktop's place; this lays ours over it. As
 * with the lock screen, only the default home app may open a screen by itself.
 */
final class Dex implements DisplayManager.DisplayListener {
    static final String AUTO = "desk-auto";
    private static final int TRIES = 8;
    private static final long WAIT = 1500;

    private final Context c;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Dex(Context c) {
        this.c = c;
    }

    static void watch(Context c) {
        Dex d = new Dex(c.getApplicationContext());
        c.getSystemService(DisplayManager.class).registerDisplayListener(d, d.main);
    }

    static boolean auto(Context c) {
        return LockWatch.prefs(c).getBoolean(AUTO, true);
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

    @Override
    public void onDisplayAdded(int id) {
        if (id != Display.DEFAULT_DISPLAY) later(id, TRIES);
    }

    @Override
    public void onDisplayRemoved(int id) {
        main.removeCallbacksAndMessages(id);
        // Its windows would move to the phone.
        DesktopActivity open = DesktopActivity.open;
        if (open != null && open.shownOn == id) open.finishAndRemoveTask();
    }

    @Override
    public void onDisplayChanged(int id) { }

    /** DeX takes some seconds to be there after its screen is. */
    private void later(int id, int left) {
        main.postAtTime(() -> {
            Display d = c.getSystemService(DisplayManager.class).getDisplay(id);
            if (d == null || !auto(c) || !LockWatch.isDefaultHome(c)) return;
            boolean desk = on(c);
            if (!desk) {
                try {
                    desk = desk(c.createDisplayContext(d).getResources().getConfiguration());
                } catch (RuntimeException e) {
                    Log.w("DuoShell", "a screen without a context", e);
                }
            }
            if (desk) start(id);
            else if (left > 1) later(id, left - 1);
        }, id, android.os.SystemClock.uptimeMillis() + WAIT);
    }

    private void start(int id) {
        try {
            c.startActivity(new Intent(c, DesktopActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), full(id));
        } catch (RuntimeException e) {
            Log.w("DuoShell", "no desktop on this screen", e);
        }
    }

    /** On a given screen, all of it: empty bounds say so to DeX, the windowing mode to Android. */
    static Bundle full(int id) {
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchBounds(new Rect(0, 0, 0, 0));
        if (android.os.Build.VERSION.SDK_INT >= 26) o.setLaunchDisplayId(id);
        Bundle b = o.toBundle();
        b.putInt("android.activity.windowingMode", 1);  // WINDOWING_MODE_FULLSCREEN
        return b;
    }
}
