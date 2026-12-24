// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/** An app's own icon in one of three styles: as it is, as a mark in the accent on glass, or in a glass ball. */
final class Icons {
    private Icons() { }

    static Drawable make(Context context, Drawable own, int size, String style, int accent) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Bitmap face = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(face), o = new Canvas(out);
        RectF all = new RectF(0, 0, size, size);
        AdaptiveIconDrawable layers = own instanceof AdaptiveIconDrawable ? (AdaptiveIconDrawable) own : null;
        boolean line = Prefs.LINE.equals(style), ball = Prefs.BUBBLE.equals(style);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (line) {
            p.setShader(new LinearGradient(0, 0, 0, size, 0x8022262F, 0xA612151B, Shader.TileMode.CLAMP));
            c.drawRect(all, p);
            p.setShader(null);
            Drawable plain = layers != null && Build.VERSION.SDK_INT >= 33 ? layers.getMonochrome() : null;
            if (plain != null) {
                plain = plain.mutate();
                plain.setTint(accent);
                layer(c, plain, size);
            } else if (own != null) {
                Bitmap mark = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                if (layers != null) {
                    layer(new Canvas(mark), layers.getForeground(), size);
                    if (filled(mark) < 0.02f) layer(new Canvas(mark), layers.getBackground(), size);
                } else {
                    plate(new Canvas(mark), own, size);
                }
                float r = Color.red(accent) / 255f, g = Color.green(accent) / 255f, b = Color.blue(accent) / 255f;
                p.setColorFilter(new ColorMatrixColorFilter(new float[] {0.25f * r, 0.7f * r, 0.1f * r, 0, 14, 0.25f * g, 0.7f * g, 0.1f * g, 0, 14,
                    0.25f * b, 0.7f * b, 0.1f * b, 0, 14, 0, 0, 0, 1, 0}));
                c.drawBitmap(mark, 0, 0, p);
                p.setColorFilter(null);
            }
        } else if (layers != null) {
            c.drawColor(Color.WHITE);
            layer(c, layers.getBackground(), size);
            layer(c, layers.getForeground(), size);
        } else if (own != null) {
            plate(c, own, size);
        }
        Path shape = new Path();
        if (ball) shape.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
        else shape = squircle(all);
        p.setShader(new BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        o.drawPath(shape, p);
        o.save();
        o.clipPath(shape);
        if (ball) {
            // Light through a ball: a bright cap, a shaded belly, and a glow where the light leaves again.
            p.setShader(new LinearGradient(0, 0, 0, size * 0.52f, 0x8CFFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP));
            o.drawOval(new RectF(size * 0.13f, size * 0.03f, size * 0.87f, size * 0.50f), p);
            p.setShader(new RadialGradient(size / 2f, size * 0.42f, size * 0.62f, new int[] {0, 0, 0x73000000}, new float[] {0, 0.66f, 1}, Shader.TileMode.CLAMP));
            o.drawRect(all, p);
            p.setShader(new RadialGradient(size * 0.5f, size * 1.02f, size * 0.42f, 0x8CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            o.drawRect(all, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, size / 34f));
        p.setShader(new LinearGradient(0, 0, size * 0.7f, size, new int[] {ball ? 0xE6FFFFFF : 0x99FFFFFF, 0x14FFFFFF, 0x4DFFFFFF}, null, Shader.TileMode.CLAMP));
        o.drawPath(shape, p);
        o.restore();
        return new BitmapDrawable(context.getResources(), out);
    }

    /** A superellipse, as wide as the box. */
    static Path squircle(RectF at) {
        Path p = new Path();
        double n = 4.2;
        for (int i = 0; i < 180; i++) {
            double t = i * Math.PI / 90, x = Math.cos(t), y = Math.sin(t);
            float px = at.centerX() + at.width() / 2 * (float) (Math.signum(x) * Math.pow(Math.abs(x), 2 / n));
            float py = at.centerY() + at.height() / 2 * (float) (Math.signum(y) * Math.pow(Math.abs(y), 2 / n));
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.close();
        return p;
    }

    private static void layer(Canvas c, Drawable d, int size) {
        if (d == null) return;
        int past = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
        d.setBounds(-past, -past, size + past, size + past);
        d.draw(c);
    }

    private static float filled(Bitmap b) {
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        int n = 0;
        for (int p : px) if (Color.alpha(p) > 127) n++;
        return n / (float) px.length;
    }

    /** An icon that is one picture: with a plate of its own it is spread to fill the tile, else it stands on white. */
    private static void plate(Canvas c, Drawable icon, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(b));
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        int l = size, t = size, r = -1, m = -1, solid = 0;
        for (int i = 0; i < px.length; i++) {
            if (Color.alpha(px[i]) < 200) continue;
            solid++;
            l = Math.min(l, i % size);
            r = Math.max(r, i % size);
            t = Math.min(t, i / size);
            m = Math.max(m, i / size);
        }
        int w = r - l + 1, h = m - t + 1;
        int[] corners = {0, 0, 0, 0};
        boolean plate = w > size / 2 && h > size / 2 && Math.min(w, h) >= 0.9f * Math.max(w, h) && solid >= 0.775f * w * h;
        if (plate) {
            int in = Math.max(1, w / 22);
            corners = new int[] {px[(t + in) * size + l + w / 2], px[(m - in) * size + l + w / 2], px[(t + h / 2) * size + l + in], px[(t + h / 2) * size + r - in]};
            for (int p : corners) plate &= Color.alpha(p) > 200;
        }
        if (plate) {
            int red = 0, green = 0, blue = 0;
            for (int p : corners) {
                red += Color.red(p);
                green += Color.green(p);
                blue += Color.blue(p);
            }
            c.drawColor(Color.rgb(red / 4, green / 4, blue / 4));
            c.drawBitmap(b, new Rect(l, t, r + 1, m + 1), new RectF(0, 0, size, size), new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            c.drawColor(Color.WHITE);
            int in = size / 7;
            icon.setBounds(in, in, size - in, size - in);
            icon.draw(c);
        }
    }
}
