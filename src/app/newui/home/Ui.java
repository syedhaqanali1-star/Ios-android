// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.IntConsumer;

/** One screen's picture, theme and letters, and the parts all screens are made of. */
final class Ui {
    static final int FULL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Activity a;
    final Bitmap picture, mid, soft;
    final Theme t;
    final Typeface medium, regular, bold;
    private final float density;

    Ui(Activity a) {
        this.a = a;
        DisplayMetrics m = a.getResources().getDisplayMetrics();
        density = m.density;
        picture = Sky.picture(a, Math.max(320, m.widthPixels), Math.max(320, realHeight(a, m)));
        mid = Sky.mid();
        soft = Sky.soft();
        t = Theme.of(a, soft);
        boolean own = Prefs.on(a, Prefs.FONT);
        medium = own ? theirs(500) : face(500);
        regular = own ? theirs(400) : face(400);
        bold = own ? theirs(600) : face(600);
    }

    private static int realHeight(Activity a, DisplayMetrics m) {
        DisplayMetrics real = new DisplayMetrics();
        a.getWindowManager().getDefaultDisplay().getRealMetrics(real);
        return real.widthPixels == m.widthPixels ? real.heightPixels : m.heightPixels;
    }

    /** The font the user has chosen for the whole phone. */
    private static Typeface theirs(int weight) {
        return Typeface.create(Typeface.DEFAULT, weight > 500 ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** Roboto, which every Android has, in the weight asked for; not the font a phone's maker lets the user put over it. */
    private static Typeface face(int weight) {
        for (String file : new String[] {"/system/fonts/Roboto-Regular.ttf", "/system/fonts/RobotoFlex-Regular.ttf"}) {
            if (!new java.io.File(file).canRead()) continue;
            try {
                Typeface f = new Typeface.Builder(file).setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
                if (f != null) return weight > 500 && Build.VERSION.SDK_INT < 31 ? Typeface.create(f, Typeface.BOLD) : f;
            } catch (RuntimeException e) {
                break;
            }
        }
        return Typeface.create(weight < 400 ? "sans-serif-light" : weight > 500 ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    TextView text(CharSequence s, float size, int colour) {
        return style(new TextView(a), s, size, colour);
    }

    <T extends TextView> T style(T v, CharSequence s, float size, int colour) {
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(colour);
        v.setTypeface(regular);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        return v;
    }

    ImageView icon(int id, int colour, int pad) {
        ImageView v = new ImageView(a);
        v.setImageResource(id);
        v.setColorFilter(colour);
        v.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        return v;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    View space(int w, int h, float weight) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(w, h, weight));
        return v;
    }

    static LinearLayout.LayoutParams at(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams at(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    void failed() {
        Toast.makeText(a, R.string.failed, Toast.LENGTH_SHORT).show();
    }

    void go(Intent i) {
        try {
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            failed();
        }
    }

    // ---- glass ----

    /** Glass that stays where it is: it shows the picture behind it out of focus, in its place. */
    void glass(View v, float radius) {
        pane(v, radius);
        v.setElevation(dp(7));
    }

    /** The same without a shadow, for glass on a page that is scrolled or turned. */
    void pane(View v, float radius) {
        Pane p = new Pane(v, dp(radius), soft, false);
        v.setBackground(p);
        clip(v, dp(radius));
        if (Build.VERSION.SDK_INT < 33) return;
        // Where the glass is moved, the picture stays: it is drawn anew for its new place.
        android.view.ViewTreeObserver.OnPreDrawListener watch = () -> {
            if (v.isShown() && p.moved()) v.invalidate();
            return true;
        };
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View w) { w.getViewTreeObserver().addOnPreDrawListener(watch); }
            @Override public void onViewDetachedFromWindow(View w) { w.getViewTreeObserver().removeOnPreDrawListener(watch); }
        });
    }

    /** Glass on a screen that is out of focus already, or on other glass: only its tint and its edge. */
    void clear(View v, float radius) {
        v.setBackground(new Pane(v, dp(radius), null, false));
        clip(v, dp(radius));
    }

    /** The same, lit in the accent: something chosen. */
    void lit(View v, float radius) {
        v.setBackground(new Pane(v, dp(radius), null, true));
        clip(v, dp(radius));
    }

    private static void clip(View v, float r) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View w, android.graphics.Outline o) {
                o.setRoundRect(0, 0, w.getWidth(), w.getHeight(), Math.min(r, Math.min(w.getWidth(), w.getHeight()) / 2f));
            }
        });
    }

    private final class Pane extends Drawable {
        private final View v;
        private final float radius;
        private final boolean chosen;
        private final Paint back, fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final BitmapShader behind;
        private final Matrix m = new Matrix();
        private final int[] place = new int[2], now = new int[2];
        private final Lens lens;
        private final RectF at = new RectF();

        Pane(View v, float radius, Bitmap soft, boolean chosen) {
            this.v = v;
            this.radius = radius;
            this.chosen = chosen;
            lens = soft != null && Build.VERSION.SDK_INT >= 33 ? new Lens(picture, mid, soft, t, density) : null;
            behind = soft == null ? null : new BitmapShader(soft, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            back = behind == null ? null : new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (back != null) back.setShader(behind);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1, 1.1f * density));
        }

        @Override
        protected void onBoundsChange(Rect b) {
            at.set(b);
            int up = chosen ? t.accent & 0xFFFFFF | 0xD9000000 : behind == null ? t.thinTop : t.top, down = chosen ? t.accent & 0xFFFFFF | 0xB3000000 : behind == null ? t.thinBottom : t.bottom;
            fill.setShader(new LinearGradient(0, at.top, 0, at.bottom, up, down, Shader.TileMode.CLAMP));
            // A soft light slants in from the upper left corner.
            glow.setShader(new LinearGradient(at.left, at.top, at.left + Math.min(at.width(), 260 * density), at.top + Math.min(at.height(), 160 * density),
                    new int[] {0x33FFFFFF, 0x0AFFFFFF, 0x00FFFFFF}, new float[] {0, 0.4f, 1}, Shader.TileMode.CLAMP));
            edge.setShader(new LinearGradient(at.left, at.top, at.left + at.width() * 0.7f, at.bottom,
                    new int[] {Color.argb(t.rim, 255, 255, 255), Color.argb(t.rim / 6, 255, 255, 255), Color.argb(t.rim / 2, 255, 255, 255)}, null, Shader.TileMode.CLAMP));
        }

        boolean moved() {
            v.getLocationInWindow(now);
            return now[0] != place[0] || now[1] != place[1];
        }

        @Override
        public void draw(Canvas c) {
            float r = Math.min(radius, Math.min(at.width(), at.height()) / 2);
            if (lens != null && c.isHardwareAccelerated() && !at.isEmpty()) {
                View root = v.getRootView();
                v.getLocationInWindow(place);
                lens.lay(at.width(), at.height(), r, place[0], place[1], root.getWidth(), root.getHeight());
                back.setShader(lens.shader);
                c.drawRoundRect(at, r, r, back);
                return;
            }
            if (back != null) {
                View root = v.getRootView();
                v.getLocationInWindow(place);
                // A little larger than life, as through a lens.
                float s = 1.06f, sx = root.getWidth() / (float) soft.getWidth() * s, sy = root.getHeight() / (float) soft.getHeight() * s;
                m.setScale(sx, sy);
                m.postTranslate(-place[0] - (s - 1) * (place[0] + at.width() / 2), -place[1] - (s - 1) * (place[1] + at.height() / 2));
                behind.setLocalMatrix(m);
                back.setShader(behind);
                c.drawRoundRect(at, r, r, back);
            }
            c.drawRoundRect(at, r, r, fill);
            c.drawRoundRect(at, r, r, glow);
            float half = edge.getStrokeWidth() / 2;
            c.drawRoundRect(new RectF(at.left + half, at.top + half, at.right - half, at.bottom - half), r - half, r - half, edge);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---- touch ----

    /** A view gives under the finger and springs back. */
    @SuppressLint("ClickableViewAccessibility")
    void press(View v) {
        v.setOnTouchListener((w, e) -> {
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) w.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).setInterpolator(null).start();
            else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL)
                w.animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(new OvershootInterpolator(2)).start();
            return false;
        });
    }

    Drawable ripple() {
        return new RippleDrawable(ColorStateList.valueOf(t.light ? 0x22000000 : 0x33FFFFFF), null, new ColorDrawable(Color.WHITE));
    }

    // ---- sheets and menus ----

    boolean blurs() {
        return Build.VERSION.SDK_INT >= 31 && a.getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
    }

    Dialog sheet(View content, int width, int gravity) {
        Dialog d = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        // Where Android puts what is behind out of focus, the sheet is clear and shows it.
        if (blurs()) clear(scroll, 30);
        else glass(scroll, 30);
        d.setContentView(scroll);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(width, a.getResources().getDisplayMetrics().widthPixels * 94 / 100), WRAP);
            w.setGravity(gravity);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.4f);
            WindowManager.LayoutParams at = w.getAttributes();
            if (gravity == Gravity.BOTTOM) at.y = dp(14);
            if (blurs()) {
                at.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                at.setBlurBehindRadius(dp(24));
            }
            w.setAttributes(at);
        }
        d.show();
        return d;
    }

    void menu(CharSequence title, CharSequence[] names, IntConsumer chosen) {
        LinearLayout list = column();
        list.setPadding(0, dp(8), 0, dp(8));
        Dialog[] d = new Dialog[1];
        TextView head = text(title, 13, t.accent);
        head.setTypeface(bold);
        head.setPadding(dp(24), dp(12), dp(24), dp(8));
        list.addView(head);
        for (int i = 0; i < names.length; i++) {
            int which = i;
            TextView v = text(names[i], 17, t.ink);
            v.setGravity(Gravity.CENTER_VERTICAL);
            v.setPadding(dp(24), 0, dp(24), 0);
            v.setBackground(ripple());
            v.setOnClickListener(x -> {
                d[0].dismiss();
                chosen.accept(which);
            });
            list.addView(v, at(FULL, dp(52)));
        }
        d[0] = sheet(list, dp(330), Gravity.BOTTOM);
    }
}
