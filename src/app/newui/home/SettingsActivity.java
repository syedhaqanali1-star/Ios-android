// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.Manifest;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.ArrayList;
import java.io.FileOutputStream;
import java.io.IOException;

/** The settings, on the same glass they change. */
public final class SettingsActivity extends Activity {
    private static final int PICK = 1, PEOPLE = 2, SAVE = 3;
    private Ui ui;
    private ScrollView scroll;
    private float edgeX = -1, edgeY;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        overridePendingTransition(R.anim.in_right, R.anim.out_left);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom() + Math.round(24 * getResources().getDisplayMetrics().density));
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

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            edgeX = e.getX() < ui.dp(28) ? e.getX() : -1;
            edgeY = e.getY();
        } else if (what == MotionEvent.ACTION_UP && edgeX >= 0 && e.getX() - edgeX > ui.dp(90) && Math.abs(e.getY() - edgeY) < e.getX() - edgeX) {
            finish();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    /** All of it, anew: the page wears what was just chosen. */
    private void fill() {
        ui = new Ui(this);
        BitmapDrawable soft = new BitmapDrawable(getResources(), ui.soft);
        soft.setFilterBitmap(true);
        getWindow().setBackgroundDrawable(new LayerDrawable(new Drawable[] {soft, new ColorDrawable(ui.t.veil)}));
        HomeActivity.inks(this, ui.t.light);
        LinearLayout all = ui.column();
        all.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), 0);
        LinearLayout head = ui.row();
        ImageView back = ui.icon(R.drawable.ic_left, ui.t.ink, 11);
        back.setContentDescription(getString(R.string.back));
        ui.clear(back, 22);
        ui.press(back);
        back.setOnClickListener(v -> finish());
        head.addView(back, Ui.at(ui.dp(44), ui.dp(44), 0, 0, ui.dp(14), 0));
        TextView title = ui.text(getString(R.string.customize), 28, ui.t.ink);
        title.setTypeface(ui.bold);
        all.addView(head);
        // The name large and alone, as far down as a thumb would like it.
        title.setTextSize(34);
        title.setGravity(Gravity.CENTER);
        all.addView(title, Ui.at(Ui.FULL, Ui.WRAP, 0, ui.dp(14), 0, ui.dp(26)));

        LinearLayout g = group(all, R.string.glass);
        choices(g, Prefs.THEME, new String[] {Prefs.CRYSTAL, Prefs.SMOKE, Prefs.FROST, Prefs.AURORA, Prefs.AUTO}, new int[] {R.string.crystal, R.string.smoke, R.string.frost, R.string.aurora, R.string.auto});
        LinearLayout colours = ui.row();
        colours.setGravity(Gravity.CENTER);
        colours.setPadding(0, ui.dp(2), 0, ui.dp(16));
        for (int c : Prefs.ACCENTS) {
            View v = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(c);
            if (c == Prefs.accent(this)) d.setStroke(ui.dp(3), ui.t.ink);
            v.setBackground(d);
            v.setOnClickListener(x -> {
                Prefs.of(this).edit().putInt(Prefs.ACCENT, c).apply();
                fill();
            });
            colours.addView(v, Ui.at(ui.dp(31), ui.dp(31), ui.dp(4), 0, ui.dp(4), 0));
        }
        g.addView(colours);

        g = group(all, R.string.wallpaper);
        LinearLayout pictures = g;
        g.addView(skies());
        g = group(all, R.string.icon_style);
        g.addView(icons());

        g = group(all, R.string.home_screen);
        LinearLayout ofHome = g;
        sizes(g, R.string.columns, Prefs.COLUMNS, Prefs.columns(this), new int[] {4, 5, 6}, new String[] {"4", "5", "6"});
        sizes(g, R.string.rows, Prefs.ROWS, Prefs.rows(this), new int[] {5, 6, 7, 8}, new String[] {"5", "6", "7", "8"});
        sizes(g, R.string.icon_size, Prefs.SIZE, Prefs.icon(this), new int[] {50, 58, 66}, new String[] {getString(R.string.small), getString(R.string.medium), getString(R.string.big)});
        flip(g, R.drawable.ic_info, R.string.labels, Prefs.LABELS);
        flip(g, R.drawable.ic_info, R.string.phone_font, Prefs.FONT);
        row(g, R.drawable.ic_picture, R.string.copy_home, "", v -> startActivity(new Intent(this, ImportActivity.class)));
        {
            String town = Weather.town(this);
            row(g, R.drawable.ic_spark, R.string.weather_place, town.isEmpty() ? getString(R.string.off) : town, v -> Weather.ask(ui, this::fill));
            row(g, R.drawable.ic_info, R.string.weather_unit, Weather.fahrenheit(this) ? "\u00B0F" : "\u00B0C", v -> {
                Prefs.of(this).edit().putBoolean("fahrenheit", !Weather.fahrenheit(this)).apply();
                fill();
            });
        }
        row(g, R.drawable.ic_search, R.string.engine, Engines.now(this).name, v -> Search.pick(ui, this::fill));
        boolean notes = "notes".equals(Prefs.text(this, Prefs.PULL));
        row(g, R.drawable.ic_search, R.string.swipe_down, getString(notes ? R.string.pull_notes : R.string.pull_search), v -> put(Prefs.PULL, notes ? "search" : "notes"));
        row(g, R.drawable.ic_home, R.string.file_save, "", v -> save());
        java.util.Set<String> gone = Prefs.hidden(this);
        if (!gone.isEmpty()) row(g, R.drawable.ic_lock, R.string.hidden, String.valueOf(gone.size()), v -> {
            List<String> ids = new ArrayList<>(gone);
            CharSequence[] names = new CharSequence[ids.size()];
            for (int i = 0; i < names.length; i++) {
                try {
                    names[i] = getPackageManager().getActivityInfo(android.content.ComponentName.unflattenFromString(ids.get(i)), 0).loadLabel(getPackageManager());
                } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
                    names[i] = ids.get(i);
                }
            }
            ui.menu(getString(R.string.hidden_show), names, i -> {
                Prefs.hide(this, ids.get(i), false);
                fill();
            });
        });
        row(g, R.drawable.ic_apps, R.string.arrange, "", v -> ui.menu(getString(R.string.arrange_sure), new CharSequence[] {getString(R.string.arrange_yes), getString(R.string.cancel)}, i -> {
            if (i == 0) Plan.grid(this);
            if (i == 0) Prefs.of(this).edit().putBoolean("shelf-new", true).commit();
            if (i == 0) Prefs.of(this).edit().remove(Prefs.LAYOUT).remove(Prefs.DOCK).putInt(Prefs.COLUMNS, Prefs.columns(this)).putLong("arranged", System.currentTimeMillis()).commit();
            if (i == 0) Toast.makeText(this, R.string.arranged, Toast.LENGTH_SHORT).show();
        }));

        g = group(all, R.string.lock_screen);
        flip(g, R.drawable.ic_lock, R.string.lock_on, Prefs.LOCK);
        flip(g, R.drawable.ic_info, R.string.lock_text, Prefs.LOCK_TEXT);

        g = group(all, R.string.allow);
        row(g, R.drawable.ic_bell, R.string.allow_notes, onOff(Notes.allowed(this)), v -> go(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        boolean people = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        row(g, R.drawable.ic_search, R.string.allow_people, onOff(people), v -> {
            if (people) go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
            else requestPermissions(new String[] {Manifest.permission.READ_CONTACTS}, PEOPLE);
        });
        row(g, R.drawable.ic_lock, R.string.allow_top, onOff(Settings.canDrawOverlays(this)), v -> {
            Toast.makeText(this, R.string.allow_top_how, Toast.LENGTH_LONG).show();
            go(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        });

        g = group(all, R.string.app_name);
        flip(g, R.drawable.ic_apps, R.string.dex_auto, Prefs.DEX);
        android.view.Display big = Dex.screen(this);
        if (big != null) row(g, R.drawable.ic_apps, R.string.open_desktop, "", v -> Dex.begin(this, big.getDisplayId()));
        row(g, R.drawable.ic_home, R.string.home_app, onOff(Prefs.isDefaultHome(this)), v -> go(new Intent(Settings.ACTION_HOME_SETTINGS)));
        int y = scroll.getScrollY();
        String to = getIntent().getStringExtra("to");
        if (to != null) {
            getIntent().removeExtra("to");
            scroll.postDelayed(() -> scroll.smoothScrollTo(0, Math.max(0, ("home".equals(to) ? ofHome : pictures).getTop() - ui.dp(60))), 350);
        }
        scroll.removeAllViews();
        scroll.addView(all);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.on : R.string.off);
    }

    private void go(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    private void put(String key, String value) {
        Prefs.of(this).edit().putString(key, value).apply();
        fill();
    }

    private LinearLayout group(LinearLayout all, int name) {
        TextView head = ui.text(getString(name), 14, ui.t.accent);
        head.setTypeface(ui.bold);
        head.setPadding(ui.dp(16), ui.dp(24), 0, ui.dp(9));
        all.addView(head);
        LinearLayout g = ui.column();
        ui.clear(g, 26);
        all.addView(g, Ui.at(Ui.FULL, Ui.WRAP));
        return g;
    }

    private void row(LinearLayout g, int icon, int name, String value, View.OnClickListener click) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        row.setMinimumHeight(ui.dp(62));
        row.setBackground(ui.ripple());
        ImageView disc = ui.icon(icon, 0xFFFFFFFF, 7);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(ui.dp(11));
        d.setColor(icon == R.drawable.ic_lock ? 0xFF2FAE78 : icon == R.drawable.ic_bell ? 0xFFF08A3C : icon == R.drawable.ic_picture ? 0xFFE0609A : icon == R.drawable.ic_spark ? 0xFF2BA9C4
                : icon == R.drawable.ic_apps ? 0xFF7467EE : icon == R.drawable.ic_info ? 0xFF7484A2 : 0xFF3F86F5);
        disc.setBackground(d);
        row.addView(disc, Ui.at(ui.dp(34), ui.dp(34), 0, 0, ui.dp(15), 0));
        TextView t = ui.text(getString(name), 16, ui.t.ink);
        t.setSingleLine(false);
        t.setMaxLines(2);
        row.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView v = ui.text(value, 14, ui.t.faint);
        v.setPadding(ui.dp(10), 0, 0, 0);
        row.addView(v);
        row.setOnClickListener(click);
        g.addView(row, Ui.at(Ui.FULL, Ui.WRAP));
    }

    private void flip(LinearLayout g, int icon, int name, String key) {
        boolean on = Prefs.on(this, key);
        row(g, icon, name, onOff(on), v -> {
            Prefs.of(this).edit().putBoolean(key, !on).apply();
            fill();
        });
    }

    /** One of a few numbers, behind its name. */
    private void sizes(LinearLayout g, int name, String key, int now, int[] values, String[] names) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(18), ui.dp(9), ui.dp(12), ui.dp(9));
        row.addView(ui.text(getString(name), 16, ui.t.ink), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        for (int i = 0; i < values.length; i++) {
            int value = values[i];
            boolean on = value == now;
            TextView v = ui.text(names[i], 14, on ? (ui.t.light ? 0xFFFFFFFF : 0xFF10131A) : ui.t.ink);
            if (on) v.setTypeface(ui.bold);
            v.setContentDescription(getString(name) + " " + names[i]);
            v.setGravity(Gravity.CENTER);
            if (on) ui.lit(v, 19);
            else ui.clear(v, 19);
            ui.press(v);
            v.setOnClickListener(x -> {
                Prefs.of(this).edit().putInt(key, value).apply();
                fill();
            });
            row.addView(v, Ui.at(ui.dp(names[i].length() > 2 ? 72 : 46), ui.dp(38), ui.dp(3), 0, ui.dp(3), 0));
        }
        g.addView(row);
    }

    /** One of a few, side by side. */
    private void choices(LinearLayout g, String key, String[] values, int[] names) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(10), ui.dp(14), ui.dp(10), ui.dp(12));
        String now = Prefs.text(this, key);
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            boolean on = value.equals(now);
            TextView v = ui.text(getString(names[i]), 14, on ? (ui.t.light ? 0xFFFFFFFF : 0xFF10131A) : ui.t.ink);
            if (on) v.setTypeface(ui.bold);
            v.setGravity(Gravity.CENTER);
            if (on) ui.lit(v, 20);
            else ui.clear(v, 20);
            ui.press(v);
            v.setOnClickListener(x -> {
                put(key, value);
            });
            row.addView(v, new LinearLayout.LayoutParams(0, ui.dp(42), 1));
            ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(ui.dp(3), 0, ui.dp(3), 0);
        }
        g.addView(row);
    }

    private View labelled(View picture, int w, int h, String name, boolean on, Runnable choose) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        cell.addView(picture, Ui.at(w, h));
        TextView t = ui.text(name, 13, on ? ui.t.accent : ui.t.ink);
        if (on) t.setTypeface(ui.bold);
        t.setPadding(0, ui.dp(8), 0, 0);
        cell.addView(t);
        ui.press(cell);
        cell.setOnClickListener(v -> choose.run());
        return cell;
    }

    private Drawable cropped(Bitmap b, float radius) {
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawRoundRect(0, 0, b.getWidth(), b.getHeight(), ui.dp(radius), ui.dp(radius), p);
        return new BitmapDrawable(getResources(), out);
    }

    private View skies() {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(10), ui.dp(16), ui.dp(10), ui.dp(16));
        int w = ui.dp(80), h = ui.dp(148);
        int[] names = {R.string.silk, R.string.flow, R.string.living, R.string.aurora, R.string.graphite, R.string.porcelain};
        String now = Prefs.text(this, Prefs.SKY);
        for (int i = 0; i < Sky.KINDS.length; i++) {
            String kind = Sky.KINDS[i];
            ImageView v = new ImageView(this);
            v.setImageDrawable(cropped(Sky.draw(kind, w, h, Sky.hour(), Prefs.accent(this)), 18));
            row.addView(labelled(v, w, h, getString(names[i]), kind.equals(now), () -> sky(kind)));
        }
        FrameLayout photo = new FrameLayout(this);
        BitmapFactory.Options small = new BitmapFactory.Options();
        small.inSampleSize = 8;
        Bitmap b = Prefs.photo(this).exists() ? BitmapFactory.decodeFile(Prefs.photo(this).getPath(), small) : null;
        if (b != null) {
            photo.setBackground(cropped(Sky.crop(b, w, h), 18));
        } else {
            ui.clear(photo, 18);
            photo.addView(ui.icon(R.drawable.ic_camera, ui.t.ink, 0), new FrameLayout.LayoutParams(ui.dp(26), ui.dp(26), Gravity.CENTER));
        }
        row.addView(labelled(photo, w, h, getString(R.string.photo), Prefs.PHOTO.equals(now), this::pick));
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(row);
        return s;
    }

    private View icons() {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER);
        row.setPadding(ui.dp(4), ui.dp(16), ui.dp(4), ui.dp(16));
        String[] all = {Prefs.NIGHT, Prefs.PHONE, Prefs.GLASS, Prefs.ORIGINAL, Prefs.LINE, Prefs.BUBBLE};
        int[] names = {R.string.icons_night, R.string.icons_phone, R.string.icons_glass, R.string.original, R.string.line, R.string.bubble};
        String now = Prefs.text(this, Prefs.ICONS);
        for (int i = 0; i < all.length; i++) {
            String style = all[i];
            LinearLayout pair = ui.row();
            for (int id : new int[] {R.drawable.ic_sample_a, R.drawable.ic_sample_b}) {
                ImageView v = new ImageView(this);
                v.setImageDrawable(Icons.make(this, getDrawable(id), ui.dp(35), style, Prefs.accent(this)));
                pair.addView(v, Ui.at(ui.dp(35), ui.dp(35), ui.dp(2), 0, ui.dp(2), 0));
            }
            row.addView(labelled(pair, Ui.WRAP, ui.dp(35), getString(names[i]), style.equals(now), () -> put(Prefs.ICONS, style)));
        }
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(row);
        return s;
    }

    private void sky(String kind) {
        put(Prefs.SKY, kind);
        dress(this);
    }

    /** The app draws its picture itself; the phone's wallpaper is set too, for the moments between screens. */
    static void dress(Activity a) {
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        a.getWindowManager().getDefaultDisplay().getRealMetrics(m);
        android.content.Context c = a.getApplicationContext();
        new Thread(() -> {
            try {
                WallpaperManager.getInstance(c).setBitmap(Sky.picture(c, m.widthPixels, m.heightPixels), null, true, WallpaperManager.FLAG_SYSTEM);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("NewUI", "the phone kept its wallpaper", e);
            }
        }, "wallpaper").start();
    }

    /** The arrangement as a file, to keep or to open on another phone. */
    @SuppressWarnings("deprecation")
    private void save() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "My home screen.json"), SAVE);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    private void save(Uri to) {
        new Thread(() -> {
            boolean ok = false;
            try (java.io.OutputStream out = getContentResolver().openOutputStream(to)) {
                Store s = new Store(this);
                s.load(Apps.read(this, 48, Prefs.ORIGINAL, 0));
                out.write(Plan.write(this, s).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ok = true;
            } catch (IOException | org.json.JSONException | RuntimeException e) {
                android.util.Log.w("NewUI", "the file was not written", e);
            }
            int said = ok ? R.string.file_saved : R.string.failed;
            runOnUiThread(() -> Toast.makeText(this, said, Toast.LENGTH_SHORT).show());
        }, "save").start();
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK);
        } catch (RuntimeException e) {
            ui.failed();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SAVE && result == RESULT_OK && data != null && data.getData() != null) save(data.getData());
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri from = data.getData();
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        new Thread(() -> {
            boolean done = false;
            try {
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), from), (d, info, s) -> {
                    d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    float need = Math.max(w / (float) info.getSize().getWidth(), h / (float) info.getSize().getHeight());
                    if (need < 1) d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * need)), Math.max(1, Math.round(info.getSize().getHeight() * need)));
                });
                try (FileOutputStream out = new FileOutputStream(Prefs.photo(this))) {
                    done = Sky.crop(b, w, h).compress(Bitmap.CompressFormat.JPEG, 92, out);
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("NewUI", "cannot read the photo", e);
            }
            boolean ok = done;
            runOnUiThread(() -> {
                if (ok) sky(Prefs.PHOTO);
                else ui.failed();
            });
        }, "photo").start();
    }
}
