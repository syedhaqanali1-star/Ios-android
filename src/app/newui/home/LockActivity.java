// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.service.notification.StatusBarNotification;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lock screen: the day's horizon, what plays, and the notifications by app. It lies over the
 * phone's own lock, which stays locked beneath: a swipe up asks Android to unlock, and Android asks
 * for the PIN or the finger as ever. This screen never sees them.
 */
public final class LockActivity extends Activity {
    private static final int CARDS = 3;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable changed = () -> main.post(this::fill);
    private Ui ui;
    private LinearLayout page, cards;
    private Horizon horizon;
    private NowBar bar;
    private ImageView torch;
    private String light;
    private boolean lit;
    private float downY;

    private final BroadcastReceiver unlocked = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { leave(); }
    };
    private final BroadcastReceiver minute = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { horizon.invalidate(); bar.now(); }
    };
    private final CameraManager.TorchCallback torchState = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (!id.equals(light)) return;
            lit = on;
            torch.setColorFilter(on ? ui.t.accent : ui.t.ink);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setShowWhenLocked(true);
        ui = new Ui(this);
        getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), ui.picture));
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        HomeActivity.inks(this, ui.t.over != 0xFFFFFFFF);
        light = torchId(this);
        setContentView(build());
        IntentFilter f = new IntentFilter(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlocked, f, RECEIVER_NOT_EXPORTED);
        else registerReceiver(unlocked, f);
        if (light != null) getSystemService(CameraManager.class).registerTorchCallback(torchState, main);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(unlocked);
        if (light != null) getSystemService(CameraManager.class).unregisterTorchCallback(torchState);
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver(minute, new IntentFilter(Intent.ACTION_TIME_TICK));
        horizon.invalidate();
        bar.now();
        Notes.watch(changed);
        fill();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(minute);
        Notes.unwatch(changed);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        page.setTranslationY(0);
        page.setAlpha(1);
    }

    /** Back unlocks, as the swipe does: there is no way to be held here. */
    @Override
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        unlock();
    }

    private void leave() {
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    private void unlock() {
        KeyguardManager k = getSystemService(KeyguardManager.class);
        if (!k.isKeyguardLocked()) {
            leave();
            return;
        }
        k.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { leave(); }
            @Override public void onDismissCancelled() { back(); }
            @Override public void onDismissError() { back(); }
        });
    }

    private void back() {
        page.animate().translationY(0).alpha(1).setDuration(220).start();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        float up = downY - e.getRawY();
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            downY = e.getRawY();
        } else if (what == MotionEvent.ACTION_MOVE && up > ui.dp(12)) {
            page.setTranslationY(-up * 0.55f);
            page.setAlpha(Math.max(0, 1 - up / ui.dp(420)));
        } else if ((what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) && up > ui.dp(12)) {
            MotionEvent c = MotionEvent.obtain(e);
            c.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(c);
            c.recycle();
            if (what == MotionEvent.ACTION_UP && up > ui.dp(110)) unlock();
            else back();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    static String torchId(Context c) {
        if (!c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) return null;
        CameraManager m = c.getSystemService(CameraManager.class);
        try {
            for (String id : m.getCameraIdList()) {
                CameraCharacteristics k = m.getCameraCharacteristics(id);
                Integer facing = k.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) return id;
            }
        } catch (CameraAccessException | RuntimeException e) {
            return null;
        }
        return null;
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        page = ui.column();
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(ui.dp(18), i.getSystemWindowInsetTop() + ui.dp(18), ui.dp(18), i.getSystemWindowInsetBottom() + ui.dp(18));
            return i;
        });
        horizon = new Horizon(ui, 1.22f);
        page.addView(horizon, Ui.at(Ui.FULL, ui.dp(282)));
        page.addView(ui.space(1, 0, 1));
        page.addView(new Playing(ui), Ui.at(Ui.FULL, Ui.WRAP));
        cards = ui.column();
        page.addView(cards, Ui.at(Ui.FULL, Ui.WRAP));

        bar = new NowBar(ui);
        LinearLayout.LayoutParams low = Ui.at(ui.dp(252), ui.dp(58), 0, ui.dp(16), 0, 0);
        low.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(bar, low);

        LinearLayout keys = ui.row();
        torch = key(R.drawable.ic_torch, R.string.torch);
        torch.setVisibility(light == null ? View.INVISIBLE : View.VISIBLE);
        torch.setOnClickListener(v -> {
            try {
                getSystemService(CameraManager.class).setTorchMode(light, !lit);
            } catch (CameraAccessException | RuntimeException e) {
                android.util.Log.w("NewUI", "no torch", e);
            }
        });
        ImageView camera = key(R.drawable.ic_camera, R.string.camera);
        camera.setOnClickListener(v -> {
            try {  // the camera's own locked mode, which shows no earlier photos
                startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE));
            } catch (RuntimeException e) {
                unlock();
            }
        });
        TextView hint = ui.text(getString(R.string.swipe_up), 14, ui.t.overFaint);
        hint.setGravity(Gravity.CENTER);
        keys.addView(torch, Ui.at(ui.dp(58), ui.dp(58)));
        keys.addView(hint, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        keys.addView(camera, Ui.at(ui.dp(58), ui.dp(58)));
        page.addView(keys, Ui.at(Ui.FULL, ui.dp(58), ui.dp(12), ui.dp(14), ui.dp(12), 0));
        root.addView(page, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        return root;
    }

    private ImageView key(int icon, int name) {
        ImageView v = ui.icon(icon, ui.t.ink, 17);
        v.setContentDescription(getString(name));
        ui.glass(v, 20);
        ui.press(v);
        return v;
    }

    /** One card for each app, the newest first. What messages say stays hidden until the settings show it. */
    private void fill() {
        cards.removeAllViews();
        Map<String, List<StatusBarNotification>> by = new LinkedHashMap<>();
        for (StatusBarNotification s : Notes.now()) by.computeIfAbsent(s.getPackageName(), k -> new ArrayList<>()).add(s);
        int n = 0;
        for (List<StatusBarNotification> of : by.values()) {
            if (n++ < CARDS) cards.addView(card(of), Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(9), 0, 0));
        }
        if (n > CARDS) {
            TextView more = ui.text(getString(R.string.more, n - CARDS), 13, ui.t.overFaint);
            more.setPadding(0, ui.dp(10), 0, 0);
            more.setGravity(Gravity.CENTER);
            cards.addView(more, Ui.at(Ui.FULL, Ui.WRAP));
        }
    }

    private View card(List<StatusBarNotification> of) {
        StatusBarNotification s = of.get(0);
        Notification n = s.getNotification();
        PackageManager pm = getPackageManager();
        CharSequence app = s.getPackageName();
        Drawable icon = null;
        try {
            app = pm.getApplicationLabel(pm.getApplicationInfo(s.getPackageName(), 0));
            icon = pm.getApplicationIcon(s.getPackageName());
        } catch (PackageManager.NameNotFoundException e) {
            // An app this one cannot see: its package name will do.
        }
        boolean say = Prefs.on(this, Prefs.LOCK_TEXT);
        LinearLayout card = ui.row();
        card.setPadding(ui.dp(14), ui.dp(13), ui.dp(16), ui.dp(13));
        ui.glass(card, 24);
        ImageView v = new ImageView(this);
        if (icon != null) v.setImageDrawable(Icons.make(this, icon, ui.dp(42), Prefs.text(this, Prefs.ICONS), Prefs.accent(this)));
        card.addView(v, Ui.at(ui.dp(42), ui.dp(42)));
        LinearLayout words = ui.column();
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), said = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        TextView head = ui.text(say ? title : app, 16, ui.t.ink);
        head.setTypeface(ui.bold);
        words.addView(head);
        TextView body = ui.text(say && said != null ? said : getResources().getQuantityString(R.plurals.news, of.size(), of.size()), 14, ui.t.faint);
        body.setSingleLine(false);
        body.setMaxLines(2);
        body.setPadding(0, ui.dp(5), 0, 0);
        words.addView(body);
        card.addView(words, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) words.getLayoutParams()).setMarginStart(ui.dp(13));
        long old = System.currentTimeMillis() - s.getPostTime();
        card.addView(ui.text(old < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.now)
                : DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL), 12, ui.t.faint));
        if (of.size() > 1 && say) {
            TextView count = ui.text(String.valueOf(of.size()), 12, ui.t.light ? 0xFFFFFFFF : 0xFF10131A);
            count.setTypeface(ui.bold);
            count.setGravity(Gravity.CENTER);
            ui.lit(count, 11);
            card.addView(count, Ui.at(ui.dp(22), ui.dp(22), ui.dp(8), 0, 0, 0));
        }
        card.setOnClickListener(x -> unlock());
        return card;
    }
}
