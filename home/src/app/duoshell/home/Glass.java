// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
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
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The home screen's glass: a pane that blurs the wallpaper behind it, with light on its rim.
 * On the home screen the blur is of DuoShell's own picture; behind menus it is the system's
 * (Android 12 and later, where the phone has it on).
 */
final class Glass {
    private Glass() { }

    static boolean blurs(Activity a) {
        return Build.VERSION.SDK_INT >= 31 && a.getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
    }

    /**
     * Makes a view a pane of glass over the home screen's own picture: it shows that picture out of
     * focus, in its place. Without one (the phone's wallpaper is behind) it is clear glass.
     */
    static void frost(Activity a, View v, float radius, Bitmap soft) {
        float density = a.getResources().getDisplayMetrics().density;
        if (soft == null) {
            still(a, v, radius);
            return;
        }
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        BitmapShader picture = new BitmapShader(soft, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        p.setShader(picture);
        int[] at = new int[2];
        Matrix m = new Matrix();
        v.setBackground(new Pane(radius, density, true) {
            @Override public void draw(Canvas c) {
                View root = v.getRootView();
                v.getLocationInWindow(at);
                m.setScale(root.getWidth() / (float) soft.getWidth(), root.getHeight() / (float) soft.getHeight());
                m.postTranslate(-at[0], -at[1]);
                picture.setLocalMatrix(m);
                float r = Math.min(radius, getBounds().height() / 2f);
                c.drawRoundRect(new RectF(getBounds()), r, r, p);
                super.draw(c);
            }
        });
    }

    /** A pane without the blur, for what moves with a page: a moving blur costs the phone too much. */
    static void still(Activity a, View v, float radius) {
        v.setBackground(new Pane(radius, a.getResources().getDisplayMetrics().density, false));
    }

    /** What light does on a rounded edge: bright where it falls, faint along the sides, a glint opposite. */
    static void rim(Canvas c, RectF at, float radius, float width, int strength) {
        android.graphics.Path p = new android.graphics.Path();
        p.addRoundRect(at, radius, radius, android.graphics.Path.Direction.CW);
        rim(c, at, p, width, strength);
    }

    /** The same along any outline: the half of the line that falls inside it is drawn. */
    static void rim(Canvas c, RectF at, android.graphics.Path outline, float width, int strength) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * width);
        p.setShader(new LinearGradient(at.left, at.top, at.left + at.width() * 0.6f, at.bottom,
                new int[] {alpha(strength), alpha(strength / 5), alpha(strength / 8), alpha(strength * 3 / 5)},
                new float[] {0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP));
        c.save();
        c.clipPath(outline);
        c.drawPath(outline, p);
        c.restore();
    }

    private static int alpha(int a) {
        return Color.argb(Math.min(255, a), 255, 255, 255);
    }

    private static class Pane extends Drawable {
        private final float radius, density;
        private final boolean clear;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();

        Pane(float radius, float density, boolean clear) {
            this.radius = radius;
            this.density = density;
            this.clear = clear;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            at.set(b);
            int top = clear ? 0x2EFFFFFF : 0x47FFFFFF, bottom = clear ? 0x12FFFFFF : 0x26FFFFFF;
            fill.setShader(new LinearGradient(0, at.top, 0, at.bottom, top, bottom, Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, at.top, 0, at.top + Math.min(at.height(), 22 * density),
                    0x24FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas c) {
            float r = Math.min(radius, at.height() / 2);
            c.drawRoundRect(at, r, r, fill);
            c.drawRoundRect(at, r, r, sheen);
            rim(c, at, r, 1.2f * density, 215);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A view gives a little under the finger and springs back. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void springs(View v) {
        v.setOnTouchListener((view, e) -> {
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).setInterpolator(null).start();
            } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1).scaleY(1).setDuration(280).setInterpolator(new OvershootInterpolator(2.2f)).start();
            }
            return false;  // the click is still the view's own
        });
    }

    /** A menu on a pane of glass. */
    static void menu(Activity a, CharSequence title, CharSequence[] names, Typeface face,
            DialogInterface.OnClickListener chosen) {
        float density = a.getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * density), row = Math.round(52 * density);
        Dialog[] d = new Dialog[1];
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        TextView head = line(a, title, 13, face);
        head.setTextColor(0xCCFFFFFF);
        head.setPadding(pad, 0, pad, 0);
        list.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(40 * density)));
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            View rule = new View(a);
            rule.setBackgroundColor(0x33FFFFFF);
            list.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density / 2))));
            TextView v = line(a, names[i], 17, face);
            v.setPadding(pad, 0, pad, 0);
            v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), null, new ColorDrawable(Color.WHITE)));
            v.setOnClickListener(x -> {
                d[0].dismiss();
                chosen.onClick(d[0], which);
            });
            list.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, row));
        }
        d[0] = sheet(a, list, Math.min(Math.round(300 * density), a.getResources().getDisplayMetrics().widthPixels * 9 / 10), Gravity.CENTER);
    }

    /** Puts content on a pane of glass over a blurred, dimmed screen. */
    static Dialog sheet(Activity a, View content, int width, int gravity) {
        float density = a.getResources().getDisplayMetrics().density;
        Dialog d = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        still(a, scroll, 30 * density);
        scroll.setClipToOutline(true);
        scroll.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 30 * density);
            }
        });
        d.setContentView(scroll);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(gravity);
            boolean soft = blurs(a);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(soft ? 0.35f : 0.72f);
            WindowManager.LayoutParams at = w.getAttributes();
            if (gravity == Gravity.TOP) at.y = Math.round(16 * density);
            if (soft) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                at.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                at.setBlurBehindRadius(Math.round(22 * density));
            }
            w.setAttributes(at);
        }
        d.show();
        return d;
    }

    private static TextView line(Activity a, CharSequence s, float size, Typeface face) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(Color.WHITE);
        v.setTypeface(face);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
}
