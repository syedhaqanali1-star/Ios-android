// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** DuoShell's settings: the home screen's looks, the lock screen, and the way to the phone's own settings. */
public final class SettingsActivity extends Activity {
    private static final int PICK = 1;
    private static final int GREY = 0xFF9A9AA2, CARD = 0xFF1C1C1F, BLUE = 0xFF6EA0FF;

    private Typeface face, bold;
    private ScrollView scroll;
    private float edgeX = -1, edgeY;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        overridePendingTransition(R.anim.in_right, R.anim.out_left);
        face = HomeActivity.plain();
        bold = Typeface.create(face, Typeface.BOLD);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom() + dp(24));
            return i;
        });
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.in_left, R.anim.out_right);
    }

    /** A swipe from the left edge goes back, also where the phone has buttons instead of gestures. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            edgeX = e.getX() < dp(28) ? e.getX() : -1;
            edgeY = e.getY();
        } else if (what == MotionEvent.ACTION_UP && edgeX >= 0 && e.getX() - edgeX > dp(90)
                && Math.abs(e.getY() - edgeY) < e.getX() - edgeX) {
            finish();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(CharSequence s, float size, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setTypeface(face);
        return v;
    }

    private void fill() {
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(dp(16), dp(10), dp(16), 0);
        TextView back = text("\u2039  " + getString(R.string.set_back), 17, BLUE);
        back.setPadding(0, dp(8), dp(24), dp(8));
        back.setOnClickListener(v -> finish());
        all.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView title = text(getString(R.string.set_title), 34, Color.WHITE);
        title.setTypeface(bold);
        title.setPadding(dp(4), dp(4), 0, dp(4));
        all.addView(title);

        LinearLayout g = group(all, R.string.set_icons);
        g.addView(styles());
        if (Look.TINTED.equals(Look.style(this))) g.addView(tints());
        g = group(all, R.string.home_wallpaper);
        g.addView(pictures());

        g = group(all, R.string.set_cards);
        card(g, R.string.set_left, Look.LEFT, true);
        card(g, R.string.set_right, Look.RIGHT, false);

        g = group(all, R.string.lock_title);
        boolean lock = LockWatch.on(this), say = LockWatch.prefs(this).getBoolean(LockWatch.TEXT, false);
        row(g, R.drawable.ic_lock, 0xFF5B6CFF, R.string.set_lock, onOff(lock), true, v -> flip(LockWatch.LOCK, !lock));
        row(g, R.drawable.ic_bell, 0xFFFF5A5F, R.string.set_lock_notes, onOff(Notes.allowed(this)), false,
                v -> go(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        row(g, R.drawable.ic_info, 0xFF8E8E98, R.string.set_lock_text, onOff(say), false, v -> flip(LockWatch.TEXT, !say));

        g = group(all, R.string.set_phone);
        phone(g, R.drawable.ic_wifi, 0xFF3B82F6, R.string.set_wifi, Settings.ACTION_WIFI_SETTINGS, true);
        phone(g, R.drawable.ic_bluetooth, 0xFF3B82F6, R.string.set_bluetooth, Settings.ACTION_BLUETOOTH_SETTINGS, false);
        phone(g, R.drawable.ic_signal, 0xFF34B36A, R.string.set_mobile, Settings.ACTION_WIRELESS_SETTINGS, false);
        phone(g, R.drawable.ic_sound, 0xFFFF5A8A, R.string.set_sound, Settings.ACTION_SOUND_SETTINGS, false);
        phone(g, R.drawable.ic_sun, 0xFFF59E0B, R.string.set_display, Settings.ACTION_DISPLAY_SETTINGS, false);
        phone(g, R.drawable.ic_battery, 0xFF34B36A, R.string.widget_battery, Intent.ACTION_POWER_USAGE_SUMMARY, false);
        phone(g, R.drawable.ic_apps, 0xFF7C67F2, R.string.set_apps, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, false);
        phone(g, R.drawable.ic_lock, 0xFF14A3A8, R.string.set_security, Settings.ACTION_SECURITY_SETTINGS, false);
        phone(g, R.drawable.ic_info, 0xFF8E8E98, R.string.set_about, Settings.ACTION_DEVICE_INFO_SETTINGS, false);

        g = group(all, R.string.app_name);
        row(g, R.drawable.ic_swipe, 0xFF7C67F2, R.string.set_gestures, "", true, v -> {
            Toast.makeText(this, R.string.set_gestures_how, Toast.LENGTH_LONG).show();
            go(Settings.ACTION_DISPLAY_SETTINGS);
        });
        boolean desk = Dex.auto(this);
        row(g, R.drawable.ic_apps, 0xFF14A3A8, R.string.set_desk, onOff(desk), false, v -> flip(Dex.AUTO, !desk));
        row(g, R.drawable.ic_lock, 0xFF34B36A, R.string.set_over, onOff(Settings.canDrawOverlays(this)), false, v -> {
            Toast.makeText(this, R.string.set_over_how, Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                go(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            }
        });
        phone(g, R.drawable.ic_home, 0xFF5B6CFF, R.string.home_change, Settings.ACTION_HOME_SETTINGS, false);
        int y = scroll.getScrollY();
        scroll.removeAllViews();
        scroll.addView(all);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.set_on : R.string.set_off);
    }

    private void flip(String key, boolean to) {
        LockWatch.prefs(this).edit().putBoolean(key, to).apply();
        fill();
    }

    private void go(String action) {
        try {
            startActivity(new Intent(action));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // ---- the parts of a page ----

    private LinearLayout group(LinearLayout all, int name) {
        TextView head = text(getString(name), 13, GREY);
        head.setPadding(dp(16), dp(22), 0, dp(7));
        all.addView(head);
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable d = new GradientDrawable();
        d.setColor(CARD);
        d.setCornerRadius(dp(22));
        g.setBackground(d);
        g.setClipToOutline(true);
        all.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return g;
    }

    private void phone(LinearLayout g, int icon, int colour, int name, String action, boolean first) {
        row(g, icon, colour, name, "", first, v -> go(action));
    }

    private void row(LinearLayout g, int icon, int colour, int name, String value, boolean first, View.OnClickListener click) {
        if (!first) {
            View rule = new View(this);
            rule.setBackgroundColor(0xFF303036);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
            at.setMarginStart(dp(58));
            g.addView(rule, at);
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setMinimumHeight(dp(52));
        row.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, new ColorDrawable(Color.WHITE)));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(9));
        i.setBackground(d);
        row.addView(i, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView t = text(getString(name), 17, Color.WHITE);
        t.setPadding(dp(14), dp(8), dp(8), dp(8));
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(text(value, 16, GREY));
        TextView more = text("  \u203A", 20, 0xFF5C5C64);
        row.addView(more);
        row.setOnClickListener(click);
        g.addView(row);
    }

    private void card(LinearLayout g, int name, String side, boolean first) {
        String now = Look.card(this, side);
        row(g, R.drawable.ic_apps, 0xFF14A3A8, name, getString(Widgets.name(now)), first, v -> {
            CharSequence[] names = new CharSequence[Widgets.ALL.length];
            for (int i = 0; i < names.length; i++) names[i] = getString(Widgets.name(Widgets.ALL[i]));
            Glass.menu(this, getString(name), names, face, (d, i) -> choose(side, Widgets.ALL[i]));
        });
    }

    private void choose(String key, String value) {
        LockWatch.prefs(this).edit().putString(key, value).apply();
        fill();
    }

    // ---- the pictures to choose from ----

    private View option(LinearLayout row, View picture, int w, int h, String name, boolean on) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(7), 0, dp(7), 0);
        cell.addView(picture, new LinearLayout.LayoutParams(w, h));
        TextView t = text(name, 13, on ? Color.WHITE : GREY);
        t.setGravity(Gravity.CENTER);
        if (on) t.setTypeface(bold);
        t.setPadding(dp(8), dp(3), dp(8), dp(3));
        if (on) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0xFF3E5FBF);
            d.setCornerRadius(dp(12));
            t.setBackground(d);
        }
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.topMargin = dp(7);
        cell.addView(t, at);
        Glass.springs(cell);
        row.addView(cell);
        return cell;
    }

    private LinearLayout strip() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(9), dp(14), dp(9), dp(14));
        return row;
    }

    private View styles() {
        LinearLayout row = strip();
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        String[] all = {Look.COLOUR, Look.DARK, Look.CLEAR, Look.TINTED};
        int[] names = {R.string.style_colour, R.string.style_dark, R.string.style_clear, R.string.style_tinted};
        for (int i = 0; i < all.length; i++) {
            String style = all[i];
            FrameLayout f = new FrameLayout(this);
            f.setBackground(cropped(Backdrop.draw("tide", dp(66), dp(66)), 18));
            f.setClipToOutline(true);
            ImageView v = new ImageView(this);
            v.setImageDrawable(Tiles.make(this, getDrawable(R.drawable.ic_sample), dp(44), style, Look.tint(this)));
            f.addView(v, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));
            option(row, f, dp(66), dp(66), getString(names[i]), style.equals(Look.style(this))).setOnClickListener(x -> choose(Look.STYLE, style));
        }
        return row;
    }

    private View tints() {
        LinearLayout row = strip();
        row.setPadding(dp(9), 0, dp(9), dp(16));
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int colour : Look.TINTS) {
            View v = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(colour);
            d.setStroke(dp(3), colour == Look.tint(this) ? Color.WHITE : CARD);
            v.setBackground(d);
            v.setOnClickListener(x -> {
                LockWatch.prefs(this).edit().putInt(Look.TINT, colour).apply();
                fill();
            });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(32), dp(32));
            at.setMargins(dp(4), 0, dp(4), 0);
            row.addView(v, at);
        }
        return row;
    }

    private Drawable cropped(Bitmap b, float radius) {
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP));
        new android.graphics.Canvas(out).drawRoundRect(0, 0, b.getWidth(), b.getHeight(), dp(radius), dp(radius), p);
        return new BitmapDrawable(getResources(), out);
    }

    private View pictures() {
        LinearLayout row = strip();
        int w = dp(76), h = dp(150);
        int[] names = {R.string.pic_tide, R.string.pic_dunes, R.string.pic_dawn, R.string.pic_night};
        String now = Look.picture(this);
        for (int i = 0; i < Backdrop.KINDS.length; i++) {
            String kind = Backdrop.KINDS[i];
            ImageView v = new ImageView(this);
            v.setImageDrawable(cropped(Backdrop.draw(kind, w, h), 16));
            option(row, v, w, h, getString(names[i]), kind.equals(now)).setOnClickListener(x -> picture(kind));
        }
        ImageView photo = new ImageView(this);
        BitmapFactory.Options small = new BitmapFactory.Options();
        small.inSampleSize = 8;
        Bitmap b = Look.photo(this).exists() ? Look.crop(BitmapFactory.decodeFile(Look.photo(this).getPath(), small), w, h) : null;
        if (b != null) {
            photo.setImageDrawable(cropped(b, 16));
        } else {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0xFF2C2C31);
            d.setCornerRadius(dp(16));
            photo.setBackground(d);
            photo.setImageResource(R.drawable.ic_camera);
            photo.setScaleType(ImageView.ScaleType.CENTER);
        }
        option(row, photo, w, h, getString(R.string.pic_photo), Look.PHOTO.equals(now)).setOnClickListener(x -> pick());
        TextView own = text(getString(R.string.pic_system_short), 13, Color.WHITE);
        own.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFF2C2C31);
        d.setCornerRadius(dp(16));
        own.setBackground(d);
        option(row, own, w, h, getString(R.string.pic_system), Look.SYSTEM.equals(now)).setOnClickListener(x -> {
            choose(Look.PICTURE, Look.SYSTEM);
            go(Intent.ACTION_SET_WALLPAPER);
        });
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(row);
        return s;
    }

    /** DuoShell draws the picture itself; the phone's wallpaper is set too, for the moments between screens. */
    private void picture(String kind) {
        choose(Look.PICTURE, kind);
        dress(this);
        Toast.makeText(this, R.string.pic_set, Toast.LENGTH_SHORT).show();
    }

    static void dress(Activity a) {
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        android.content.Context c = a.getApplicationContext();
        new Thread(() -> {
            try {
                Bitmap b = Look.backdrop(c, w, h, null);
                if (b != null) WallpaperManager.getInstance(c).setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("DuoShell", "the phone kept its wallpaper", e);
            }
        }, "wallpaper").start();
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri from = data.getData();
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        new Thread(() -> {
            boolean done = false;
            try {
                Bitmap b = Look.crop(read(from, w, h), w, h);
                if (b != null) {
                    try (FileOutputStream out = new FileOutputStream(Look.photo(this))) {
                        done = b.compress(Bitmap.CompressFormat.JPEG, 92, out);
                    }
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("DuoShell", "cannot read the photo", e);
            }
            boolean ok = done;
            runOnUiThread(() -> {
                if (ok) picture(Look.PHOTO);
                else Toast.makeText(this, R.string.home_failed, Toast.LENGTH_SHORT).show();
            });
        }, "photo").start();
    }

    /** The photo no larger than it needs to be, and the way up it was taken. */
    private Bitmap read(Uri from, int w, int h) throws IOException {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), from), (d, info, s) -> {
                d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                float need = Math.max(w / (float) info.getSize().getWidth(), h / (float) info.getSize().getHeight());
                if (need < 1) d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * need)), Math.max(1, Math.round(info.getSize().getHeight() * need)));
            });
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(from)) { BitmapFactory.decodeStream(in, null, o); }
        o.inSampleSize = Math.max(1, Math.min(o.outWidth / w, o.outHeight / h));
        o.inJustDecodeBounds = false;
        try (InputStream in = getContentResolver().openInputStream(from)) { return BitmapFactory.decodeStream(in, null, o); }
    }
}
