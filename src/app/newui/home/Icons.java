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

/** An app's own icon in one of five styles: on dark or clear glass in its own colour, as it is, as a mark in the accent on glass, or in a glass ball. */
final class Icons {
    private Icons() { }

    static Bitmap bitmap(Drawable d, int size) {
        Bitmap out = Bitmap.createBitmap(Math.max(1, size), Math.max(1, size), Bitmap.Config.ARGB_8888);
        Drawable own = d.getConstantState() == null ? d : d.getConstantState().newDrawable();
        own.setBounds(0, 0, out.getWidth(), out.getHeight());
        own.draw(new Canvas(out));
        return out;
    }

    static Drawable make(Context context, Drawable own, int size, String style, int accent) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (Prefs.PHONE.equals(style)) {  // as the phone's own home screen has it, with its shape and its theme
            if (own != null) {
                own.setBounds(0, 0, size, size);
                own.draw(new Canvas(out));
            }
            return new BitmapDrawable(context.getResources(), out);
        }
        Bitmap face = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(face), o = new Canvas(out);
        RectF all = new RectF(0, 0, size, size);
        AdaptiveIconDrawable layers = own instanceof AdaptiveIconDrawable ? (AdaptiveIconDrawable) own : null;
        boolean line = Prefs.LINE.equals(style), ball = Prefs.BUBBLE.equals(style), night = Prefs.NIGHT.equals(style), glass = night || Prefs.GLASS.equals(style);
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
        } else if (glass) {
            if (night) night(c, layers, own, size);
            else glass(c, layers, own, size);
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
        if (glass) {
            // A thick tile: light gathers at its lower edge, lies on its upper half, and runs round its rim.
            p.setShader(new RadialGradient(size * 0.5f, size * 1.12f, size * 0.62f, night ? 0x24FFFFFF : 0x59FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            o.drawRect(all, p);
            p.setShader(new LinearGradient(0, 0, size * 0.45f, size * 0.75f, new int[] {night ? 0x2EFFFFFF : 0x59FFFFFF, night ? 0x0AFFFFFF : 0x14FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            o.drawRect(all, p);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 4; i++) {  // the rounded edge, brightest outside
                p.setShader(new LinearGradient(size * 0.1f, 0, size * 0.75f, size, new int[] {night ? 0x18FFFFFF : 0x30FFFFFF, 0x05FFFFFF, 0x05FFFFFF, night ? 0x10FFFFFF : 0x26FFFFFF}, new float[] {0, 0.35f, 0.65f, 1}, Shader.TileMode.CLAMP));
                p.setStrokeWidth(size * (0.05f + 0.045f * i));
                o.drawPath(shape, p);
            }
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, size / 34f));
        p.setShader(new LinearGradient(0, 0, size * 0.7f, size, new int[] {night ? 0x99C8DCFF : ball || glass ? 0xF2FFFFFF : 0x99FFFFFF, night ? 0x2EC8DCFF : glass ? 0x33FFFFFF : 0x14FFFFFF, night ? 0x66C8DCFF : glass ? 0xB3FFFFFF : 0x4DFFFFFF}, null, Shader.TileMode.CLAMP));
        o.drawPath(shape, p);
        o.restore();
        return new BitmapDrawable(context.getResources(), out);
    }

    /** The icon's own ground as coloured glass, and its mark standing over it, with a shadow on the glass. */
    private static void glass(Canvas c, AdaptiveIconDrawable layers, Drawable own, int size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap ground = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888), mark = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (layers == null) {
            if (own != null) plate(new Canvas(ground), own, size);
            p.setAlpha(0xD0);
            c.drawBitmap(ground, 0, 0, p);
            return;
        }
        layer(new Canvas(ground), layers.getBackground(), size);
        layer(new Canvas(mark), layers.getForeground(), size);
        if (filled(ground) < 0.5f) new Canvas(ground).drawColor(Color.WHITE, android.graphics.PorterDuff.Mode.DST_OVER);
        // An icon that is all mark keeps more of its body, or nothing of it could be told apart.
        float full = filled(mark);
        // Full of colour above, clearer towards the foot, where the picture comes through.
        p.setShader(new android.graphics.ComposeShader(new BitmapShader(ground, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP),
                new LinearGradient(0, 0, 0, size, pale(ground) ? 0xEBFFFFFF : 0xF5FFFFFF, pale(ground) ? 0xA3FFFFFF : 0xBDFFFFFF, Shader.TileMode.CLAMP), android.graphics.PorterDuff.Mode.DST_IN));
        c.drawRect(0, 0, size, size, p);
        p.setShader(null);
        if (full > 0.9f) {
            p.setAlpha(0xD0);
            c.drawBitmap(mark, 0, 0, p);
            return;
        }
        int[] off = new int[2];
        Paint blur = new Paint();
        blur.setMaskFilter(new android.graphics.BlurMaskFilter(size * 0.04f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        Bitmap shade = mark.extractAlpha(blur, off);
        p.setAlpha(255);
        p.setColor(0x4D000000);
        c.drawBitmap(shade, off[0], off[1] + size * 0.03f, p);
        p.setColor(0xFFFFFFFF);
        c.drawBitmap(mark, 0, 0, p);
    }

    /**
     * Dark glass with the icon's mark on it in its own colours. A ground of one strong colour stays, as
     * deep glass of that colour; a ground that is a picture itself stands on the dark glass as a disc.
     */
    private static void night(Canvas c, AdaptiveIconDrawable layers, Drawable own, int size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint tile = new Paint();
        tile.setShader(new LinearGradient(0, 0, 0, size, 0xD62A3A56, 0xEB0A101E, Shader.TileMode.CLAMP));
        Bitmap ground = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888), mark = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (layers == null) {
            if (own == null) {
                c.drawPaint(tile);
                return;
            }
            own.setBounds(0, 0, size, size);
            own.draw(new Canvas(mark));
            if (filled(mark) > 0.74f) {  // a tile of its own
                plate(c, own, size);
                return;
            }
            c.drawPaint(tile);
            int in = size / 6;
            own.setBounds(in, in, size - in, size - in);
            own.draw(c);
            return;
        }
        layer(new Canvas(ground), layers.getBackground(), size);
        layer(new Canvas(mark), layers.getForeground(), size);
        float full = filled(mark);
        int[] g = ground(ground);  // its colour, and how much it varies
        boolean picture = g[1] > 26 && filled(ground) > 0.5f, plain = filled(ground) < 0.5f;
        int hi = Math.max(Color.red(g[0]), Math.max(Color.green(g[0]), Color.blue(g[0]))), lo = Math.min(Color.red(g[0]), Math.min(Color.green(g[0]), Color.blue(g[0])));
        boolean strong = !plain && hi - lo > 60;
        if (full > 0.8f || picture) {
            Bitmap whole = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas w = new Canvas(whole);
            w.drawBitmap(ground, 0, 0, p);
            w.drawBitmap(mark, 0, 0, p);
            if (full > 0.8f) {
                c.drawBitmap(whole, 0, 0, p);
                return;
            }
            c.drawPaint(tile);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(0.80f, 0.80f, size / 2f, size / 2f);
            BitmapShader s = new BitmapShader(whole, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            s.setLocalMatrix(m);
            p.setShader(s);
            c.drawCircle(size / 2f, size / 2f, size * 0.335f, p);
            return;
        }
        if (strong) {
            p.setShader(new LinearGradient(0, 0, 0, size, Sky.mix(g[0], 0xFFFFFFFF, 0.10f), Sky.mix(g[0], 0xFF000000, 0.32f), Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
        } else {
            c.drawPaint(tile);
            // A dark mark was drawn for a light ground: a grey one turns light, a coloured one is lifted.
            int k = ink(mark);
            hi = Math.max(Color.red(k), Math.max(Color.green(k), Color.blue(k)));
            lo = Math.min(Color.red(k), Math.min(Color.green(k), Color.blue(k)));
            if (hi < 120 && hi - lo < 40) p.setColorFilter(new ColorMatrixColorFilter(new float[] {-1, 0, 0, 0, 250, 0, -1, 0, 0, 250, 0, 0, -1, 0, 252, 0, 0, 0, 1, 0}));
            else if (Color.red(k) * 0.3f + Color.green(k) * 0.59f + Color.blue(k) * 0.11f < 105)
                p.setColorFilter(new ColorMatrixColorFilter(new float[] {0.8f, 0, 0, 0, 48, 0, 0.8f, 0, 0, 48, 0, 0, 0.8f, 0, 50, 0, 0, 0, 1, 0}));
        }
        c.drawBitmap(mark, 0, 0, p);
    }

    /** The mean colour of the middle of a picture, and its mean distance from that. */
    private static int[] ground(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 12, 12, true);
        long r = 0, g = 0, bl = 0;
        int n = 0, far = 0;
        for (int x = 2; x < 10; x++) for (int y = 2; y < 10; y++) {
            int p = s.getPixel(x, y);
            r += Color.red(p);
            g += Color.green(p);
            bl += Color.blue(p);
            n++;
        }
        int mean = Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
        for (int x = 2; x < 10; x++) for (int y = 2; y < 10; y++) {
            int p = s.getPixel(x, y);
            far += (Math.abs(Color.red(p) - Color.red(mean)) + Math.abs(Color.green(p) - Color.green(mean)) + Math.abs(Color.blue(p) - Color.blue(mean))) / 3;
        }
        return new int[] {mean, far / n};
    }

    private static int ink(Bitmap b) {
        long r = 0, g = 0, bl = 0, n = 0;
        for (int x = 0; x < b.getWidth(); x += 3) for (int y = 0; y < b.getHeight(); y += 3) {
            int p = b.getPixel(x, y);
            if (Color.alpha(p) < 128) continue;
            r += Color.red(p);
            g += Color.green(p);
            bl += Color.blue(p);
            n++;
        }
        return n == 0 ? Color.WHITE : Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
    }

    private static boolean pale(Bitmap b) {
        int p = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
        return Color.red(p) + Color.green(p) + Color.blue(p) > 660;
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
