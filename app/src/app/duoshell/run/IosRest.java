// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.run;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * Shuts iOS down once it has been out of sight for a while. iOS is hundreds of processes; left
 * running behind the phone's own apps it takes memory and keeps the processor warm. The next
 * opening starts it again, in under a minute.
 */
final class IosRest {
    /** Panel preference: iOS goes on running for as long as Android lets it. Off by default. */
    static final String KEEP_RUNNING = "keep-ios-running";
    private static final long AFTER_MS = 3 * 60_000, AGAIN_MS = 60_000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile int turn;  // changes when the panel comes back

    private IosRest() { }

    /** The panel left the screen (main thread). */
    static void later(Context c) {
        wait(c.getApplicationContext(), ++turn, AFTER_MS);
    }

    /** The panel is back (main thread). */
    static void cancel() {
        ++turn;
        main.removeCallbacksAndMessages(null);
    }

    static boolean keeps(Context c) {
        return c.getSharedPreferences("panel", Context.MODE_PRIVATE).getBoolean(KEEP_RUNNING, false);
    }

    private static void wait(Context app, int mine, long ms) {
        main.removeCallbacksAndMessages(null);
        main.postDelayed(() -> {
            if (mine != turn || keeps(app)) return;
            stop(app, mine, false, stopped -> {
                if (!stopped && mine == turn) wait(app, mine, AGAIN_MS);
            });
        }, ms);
    }

    interface Done {
        void done(boolean stopped);
    }

    /** Asked for by the user. `done` comes on the main thread: false where iOS is busy installing. */
    static void now(Context c, Done done) {
        stop(c.getApplicationContext(), turn, true, done);
    }

    private static void stop(Context app, int mine, boolean asked, Done done) {
        new Thread(() -> {
            boolean stopped = tryStop(app, mine, asked);
            main.post(() -> done.done(stopped));
        }, "ios-rest").start();
    }

    /** As BackgroundService.onTaskRemoved: under the boot's lock, and never in the middle of an install. */
    private static boolean tryStop(Context app, int mine, boolean asked) {
        synchronized (Kernel.class) {
            if (mine != turn) return true;  // the panel is back: nothing left to do
            if (DownloadService.running() || Installer.busy()) return false;
            if (!asked && (BackgroundService.soundPlaying() || Setup.firstBoot(app) || Kernel.companionRunning(app)))
                return false;
            if (Kernel.stats == null && !Kernel.panelAnswers(app)) return true;  // not running
            if (new InstallJobs(Device.current(app).home(app)).guestBusy()) return false;
            Kernel.restart(app);  // stops it and waits; the next opening boots
            return true;
        }
    }
}
