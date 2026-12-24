// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;

/**
 * Puts DuoShell's lock screen over the phone's own when the screen goes off. Only the default
 * home app may open a screen by itself, so it needs DuoShell Home to be that. If Android has
 * ended this process, the phone's own lock screen simply shows alone.
 */
public final class LockWatch extends Application {
    static final String LOCK = "lock-screen", TEXT = "lock-text";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", MODE_PRIVATE);
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean(LOCK, true);
    }

    static boolean isDefaultHome(Context c) {
        ResolveInfo r = c.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && c.getPackageName().equals(r.activityInfo.packageName);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Dex.watch(this);
        IntentFilter off = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        BroadcastReceiver watch = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { screenOff(); }
        };
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(watch, off, RECEIVER_NOT_EXPORTED);
        else registerReceiver(watch, off);
    }

    private void screenOff() {
        if (!on(this) || !isDefaultHome(this) || Dex.on(this)) return;  // the phone may sleep beside DeX
        int mode = getSystemService(AudioManager.class).getMode();
        if (mode != AudioManager.MODE_NORMAL) return;  // a call: its own screen stays
        try {
            startActivity(new Intent(this, LockActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) {
            android.util.Log.w("DuoShell", "no lock screen", e);
        }
    }
}
