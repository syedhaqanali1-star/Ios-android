// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** The glass panel a swipe down on the right of the home screen brings: the torch, the volume, and shortcuts. */
final class Controls {
    private final Activity a;
    private final Typeface face;
    private final Consumer<Intent> open;
    private Dialog dialog;
    private boolean lit;

    private Controls(Activity a, Typeface face, Consumer<Intent> open) {
        this.a = a;
        this.face = face;
        this.open = open;
    }

    static void show(Activity a, Typeface face, Consumer<Intent> open) {
        new Controls(a, face, open).show();
    }

    private int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private void show() {
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(dp(14), dp(18), dp(14), dp(18));
        LinearLayout top = new LinearLayout(a), bottom = new LinearLayout(a);
        // Android lets only itself switch these, so its own small panels open over this one's place.
        go(top, R.drawable.ic_wifi, R.string.set_wifi, new Intent(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS));
        go(top, R.drawable.ic_bluetooth, R.string.set_bluetooth, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        go(top, R.drawable.ic_plane, R.string.ctl_plane, new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        go(top, R.drawable.ic_sun, R.string.set_display, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        torch(bottom);
        go(bottom, R.drawable.ic_timer, R.string.ctl_timer, new Intent(AlarmClock.ACTION_SET_TIMER));
        go(bottom, R.drawable.ic_camera, R.string.lock_camera, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        go(bottom, R.drawable.ic_home_sliders_small, R.string.set_title, new Intent(a, SettingsActivity.class));
        all.addView(top);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.topMargin = dp(14);
        all.addView(bottom, at);
        at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        at.topMargin = dp(18);
        all.addView(volume(), at);
        dialog = Glass.sheet(a, all, Math.min(dp(380), a.getResources().getDisplayMetrics().widthPixels * 94 / 100), Gravity.TOP);
    }

    private View volume() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(6), 0);
        Glass.still(a, row, dp(26));
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_sound);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        AudioManager m = a.getSystemService(AudioManager.class);
        SeekBar bar = new SeekBar(a);
        bar.setContentDescription(a.getString(R.string.ctl_volume));
        bar.setMax(m.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        bar.setProgress(m.getStreamVolume(AudioManager.STREAM_MUSIC));
        android.content.res.ColorStateList white = android.content.res.ColorStateList.valueOf(Color.WHITE);
        bar.setProgressTintList(white);
        bar.setThumbTintList(white);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user) m.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private void go(LinearLayout row, int icon, int name, Intent to) {
        button(row, icon, name).setOnClickListener(v -> {
            dialog.dismiss();
            open.accept(to);
        });
    }

    private void torch(LinearLayout row) {
        String id = LockActivity.torchId(a);
        ImageView v = button(row, R.drawable.ic_torch, R.string.lock_torch);
        if (id == null) {
            v.setAlpha(0.4f);
            return;
        }
        CameraManager m = a.getSystemService(CameraManager.class);
        CameraManager.TorchCallback state = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String which, boolean on) {
                if (!which.equals(id)) return;
                lit = on;
                v.setColorFilter(on ? 0xFFFFE08A : Color.WHITE);
            }
        };
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { m.registerTorchCallback(state, new Handler(Looper.getMainLooper())); }
            @Override public void onViewDetachedFromWindow(View x) { m.unregisterTorchCallback(state); }
        });
        v.setOnClickListener(x -> {
            try {
                m.setTorchMode(id, !lit);
            } catch (CameraAccessException | RuntimeException e) {
                android.util.Log.w("DuoShell", "no torch", e);
            }
        });
    }

    private ImageView button(LinearLayout row, int icon, int name) {
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView v = new ImageView(a);
        v.setImageResource(icon);
        v.setPadding(dp(17), dp(17), dp(17), dp(17));
        v.setContentDescription(a.getString(name));
        Glass.still(a, v, dp(30));
        Glass.springs(v);
        cell.addView(v, new LinearLayout.LayoutParams(dp(60), dp(60)));
        TextView t = new TextView(a);
        t.setText(name);
        t.setTextSize(12);
        t.setTextColor(Color.WHITE);
        t.setTypeface(face);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(5), 0, 0);
        cell.addView(t);
        row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return v;
    }
}
