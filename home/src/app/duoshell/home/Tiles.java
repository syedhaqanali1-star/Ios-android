// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/** An app's own icon as a tile, in the style the user chose. */
final class Tiles {
    private Tiles() { }

    static Drawable make(Context context, Drawable own, int size, String style, int tint) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (own == null) return new BitmapDrawable(context.getResources(), out);
        Bitmap face = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(face);
        boolean clear = Look.CLEAR.equals(style), dark = Look.DARK.equals(style), tinted = Look.TINTED.equals(style);
        AdaptiveIconDrawable layers = own instanceof AdaptiveIconDrawable ? (AdaptiveIconDrawable) own : null;
        if (clear) {
            wash(c, size, 0x66FFFFFF, 0x33FFFFFF);
        } else if (dark) {
            wash(c, size, 0xFF3A3A40, 0xFF141417);
        } else if (tinted) {
            wash(c, size, mix(tint, Color.BLACK, 0.62f), mix(tint, Color.BLACK, 0.86f));
        }
        if (!clear && !dark && !tinted) {
            if (layers != null) {
                c.drawColor(Color.WHITE);
                layer(c, layers.getBackground(), size);
                layer(c, layers.getForeground(), size);
            } else {
                Shape.old(c, own, size);
            }
        } else {
            Bitmap mark = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Paint how = new Paint(Paint.FILTER_BITMAP_FLAG);
            Drawable plain = layers != null && Build.VERSION.SDK_INT >= 33 && !dark ? layers.getMonochrome() : null;
            if (plain != null) {
                plain = plain.mutate();
                plain.setTint(tinted ? mix(tint, Color.WHITE, 0.25f) : Color.WHITE);
                layer(new Canvas(mark), plain, size);
            } else {
                boolean bare = false;
                if (layers != null) {
                    layer(new Canvas(mark), layers.getForeground(), size);
                    bare = average(mark)[3] < 0.02f;  // some apps draw it all on the background
                    if (bare) layer(new Canvas(mark), layers.getBackground(), size);
                } else Shape.old(new Canvas(mark), own, size);
                if (clear) {
                    ColorMatrix grey = new ColorMatrix();
                    grey.setSaturation(0);
                    how.setColorFilter(new ColorMatrixColorFilter(grey));
                    how.setAlpha(layers == null || bare ? 180 : 225);
                } else if (tinted) {
                    how.setColorFilter(lit(mix(tint, Color.WHITE, 0.25f)));
                } else if (layers != null && !bare) {
                    how.setColorFilter(onDark(mark, layers.getBackground(), size));
                } else {
                    how.setColorFilter(new ColorMatrixColorFilter(new float[] {
                        0.82f, 0, 0, 0, 0, 0, 0.82f, 0, 0, 0, 0, 0, 0.82f, 0, 0, 0, 0, 0, 1, 0}));
                }
            }
            c.drawBitmap(mark, 0, 0, how);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        RectF all = new RectF(0, 0, size, size);
        Path shape = Shape.tile(all);
        Canvas o = new Canvas(out);
        o.drawPath(shape, p);
        Glass.rim(o, all, shape, Math.max(1, size / 60f), clear ? 215 : dark || tinted ? 110 : 170);
        return new BitmapDrawable(context.getResources(), out);
    }

    /** A layer reaches past the visible part by a quarter of it on every side. */
    private static void layer(Canvas c, Drawable d, int size) {
        if (d == null) return;
        int past = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
        d.setBounds(-past, -past, size + past, size + past);
        d.draw(c);
    }

    private static void wash(Canvas c, int size, int top, int bottom) {
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 0, size, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, size, size, p);
    }

    static int mix(int a, int b, float u) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * u),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * u),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u));
    }

    /** Shades of one colour: as light as the picture is. */
    private static ColorMatrixColorFilter lit(int colour) {
        float r = Color.red(colour) / 255f, g = Color.green(colour) / 255f, b = Color.blue(colour) / 255f;
        return new ColorMatrixColorFilter(new float[] {
            0.213f * r, 0.715f * r, 0.072f * r, 0, 0,
            0.213f * g, 0.715f * g, 0.072f * g, 0, 0,
            0.213f * b, 0.715f * b, 0.072f * b, 0, 0,
            0, 0, 0, 1, 0});
    }

    /** What a mark needs to be seen on a dark tile: a white one takes its old background's colour, a black one turns white. */
    private static ColorMatrixColorFilter onDark(Bitmap mark, Drawable background, int size) {
        float[] m = average(mark);
        if (m[3] == 0 || m[3] > 0.92f || m[1] > 0.18f) return null;  // empty, a whole picture, or coloured already
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        layer(new Canvas(b), background, size);
        float[] back = average(b);
        if (m[2] > 0.6f && back[1] > 0.25f)
            return lit(Color.HSVToColor(new float[] {back[0], Math.min(1, back[1]), Math.max(0.85f, back[2])}));
        if (m[2] < 0.4f) return new ColorMatrixColorFilter(new float[] {
            -1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0});
        return null;
    }

    /** Hue, saturation and value of a picture's average colour, and how much of it is filled. */
    private static float[] average(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), n = 0;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        long r = 0, g = 0, bl = 0;
        for (int p : px) {
            if (Color.alpha(p) < 128) continue;
            r += Color.red(p);
            g += Color.green(p);
            bl += Color.blue(p);
            n++;
        }
        float[] out = new float[4];
        if (n == 0) return out;
        float[] hsv = new float[3];
        Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (bl / n), hsv);
        System.arraycopy(hsv, 0, out, 0, 3);
        out[3] = n / (float) px.length;
        return out;
    }
}
