// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.ActivityOptions;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.view.Display;

/** Opens the lock screen as the screen goes off, and the desktop as DeX comes. */
public final class Watch extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Dex.watch(this);
        BroadcastReceiver off = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { lock(); }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(off, f, RECEIVER_NOT_EXPORTED);
        else registerReceiver(off, f);
    }

    private void lock() {
        if (!Prefs.on(this, Prefs.LOCK) || !Prefs.isDefaultHome(this) || Dex.on(this)) return;
        if (getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) return;  // a call keeps its own screen
        try {
            startActivity(new Intent(this, LockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                    ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
        } catch (RuntimeException e) {
            android.util.Log.w("NewUI", "no lock screen", e);
        }
    }
}
