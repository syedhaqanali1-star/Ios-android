// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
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
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * DuoShell's lock screen: the time, the notifications, the torch and the camera. It lies over the
 * phone's own lock, which stays locked beneath: a swipe up asks Android to unlock, and Android
 * asks for the PIN or the finger as ever. This screen never sees them.
 */
public final class LockActivity extends Activity {
    private static final int CARDS = 4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Typeface face;
    private LinearLayout page, cards;
    private ImageView torch;
    private boolean lit;
    private String light;
    private float downY;

    private final BroadcastReceiver unlocked = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { leave(); }
    };
    private final CameraManager.TorchCallback torchState = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (!id.equals(light)) return;
            lit = on;
            torch.setAlpha(on ? 1f : 0.85f);
            torch.setColorFilter(on ? 0xFFFFE08A : Color.WHITE);
        }
    };

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        face = HomeActivity.plain();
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
        Notes.changed = () -> main.post(this::fill);
        fill();
    }

    @Override
    protected void onStop() {
        Notes.changed = null;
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

    /** The page follows the finger up. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        float up = downY - e.getRawY();
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            downY = e.getRawY();
        } else if (what == MotionEvent.ACTION_MOVE && up > dp(12)) {
            page.setTranslationY(-up * 0.6f);
            page.setAlpha(Math.max(0, 1 - up / dp(420)));
        } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
            if (what == MotionEvent.ACTION_UP && up > dp(110)) {
                super.dispatchTouchEvent(cancelled(e));
                unlock();
                return true;
            }
            if (up > dp(12)) {
                super.dispatchTouchEvent(cancelled(e));
                back();
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private static MotionEvent cancelled(MotionEvent e) {
        MotionEvent c = MotionEvent.obtain(e);
        c.setAction(MotionEvent.ACTION_CANCEL);
        return c;
    }

    // ---- the torch and the camera ----

    static String torchId(Context context) {
        if (!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) return null;
        CameraManager m = context.getSystemService(CameraManager.class);
        try {
            for (String id : m.getCameraIdList()) {
                CameraCharacteristics c = m.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) && facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) return id;
            }
        } catch (CameraAccessException | RuntimeException e) {
            return null;
        }
        return null;
    }

    private void toggleTorch() {
        try {
            getSystemService(CameraManager.class).setTorchMode(light, !lit);
        } catch (CameraAccessException | RuntimeException e) {
            android.util.Log.w("DuoShell", "no torch", e);
        }
    }

    private void camera() {
        // The camera's own locked mode: it shows no photos taken before.
        try {
            startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE));
        } catch (RuntimeException e) {
            unlock();
        }
    }

    // ---- the picture ----

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private <T extends TextView> T text(T v, float size, int color) {
        v.setTextSize(size);
        v.setTextColor(color);
        v.setTypeface(face);
        v.setIncludeFontPadding(false);
        return v;
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        back.setImageDrawable(new BitmapDrawable(getResources(), Look.backdrop(this, w, h, "tide")));
        root.addView(back, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(16), dp(72), dp(16), dp(24));
        root.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextClock day = text(new TextClock(this), 20, 0xF2FFFFFF);
        String date = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd");
        day.setFormat12Hour(date);
        day.setFormat24Hour(date);
        day.setGravity(Gravity.CENTER);
        page.addView(day);
        TextClock time = text(new TextClock(this), 96, 0xF2FFF3EA);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTypeface(Typeface.create(face, Typeface.BOLD));
        time.setPadding(0, dp(6), 0, 0);
        time.setGravity(Gravity.CENTER);
        page.addView(time);
        page.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));

        cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        page.addView(cards, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout keys = new FrameLayout(this);
        torch = key(R.drawable.ic_torch, R.string.lock_torch);
        torch.setOnClickListener(v -> toggleTorch());
        torch.setVisibility(light == null ? View.INVISIBLE : View.VISIBLE);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.START);
        at.setMarginStart(dp(24));
        keys.addView(torch, at);
        ImageView camera = key(R.drawable.ic_camera, R.string.lock_camera);
        camera.setOnClickListener(v -> camera());
        at = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END);
        at.setMarginEnd(dp(24));
        keys.addView(camera, at);
        TextView hint = text(new TextView(this), 14, 0xCCFFFFFF);
        hint.setText(R.string.lock_swipe);
        keys.addView(hint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        row.topMargin = dp(20);
        row.bottomMargin = dp(28);
        page.addView(keys, row);
        return root;
    }

    private ImageView key(int icon, int name) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setPadding(dp(16), dp(16), dp(16), dp(16));
        v.setContentDescription(getString(name));
        Glass.still(this, v, dp(28));
        Glass.springs(v);
        return v;
    }

    /** The newest notifications. What they say stays hidden until it is asked for in Options. */
    private void fill() {
        cards.removeAllViews();
        boolean say = LockWatch.prefs(this).getBoolean(LockWatch.TEXT, false);
        List<StatusBarNotification> all = Notes.now();
        for (int i = 0; i < Math.min(CARDS, all.size()); i++) {
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            at.topMargin = dp(8);
            cards.addView(card(all.get(i), say), at);
        }
        if (all.size() > CARDS) {
            TextView more = text(new TextView(this), 13, 0xD9FFFFFF);
            more.setText(getString(R.string.lock_more, all.size() - CARDS));
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, dp(10), 0, 0);
            cards.addView(more);
        }
    }

    private View card(StatusBarNotification s, boolean say) {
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
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        Glass.still(this, card, dp(22));
        ImageView picture = new ImageView(this);
        if (icon != null) picture.setImageDrawable(Tiles.make(this, icon, dp(38), Look.COLOUR, 0));
        card.addView(picture, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, 0, 0);
        TextView title = text(new TextView(this), 15, Color.WHITE);
        title.setText(say ? n.extras.getCharSequence(Notification.EXTRA_TITLE) : app);
        title.setTypeface(Typeface.create(face, Typeface.BOLD));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(title);
        TextView body = text(new TextView(this), 14, 0xE6FFFFFF);
        CharSequence said = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        body.setText(say && said != null ? said : getString(R.string.lock_hidden));
        body.setMaxLines(2);
        body.setEllipsize(TextUtils.TruncateAt.END);
        body.setPadding(0, dp(3), 0, 0);
        words.addView(body);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView when = text(new TextView(this), 12, 0xB3FFFFFF);
        when.setText(System.currentTimeMillis() - s.getPostTime() < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.lock_now)
                : DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL));
        when.setPadding(dp(8), 0, 0, 0);
        card.addView(when);
        card.setOnClickListener(v -> unlock());
        return card;
    }
}
