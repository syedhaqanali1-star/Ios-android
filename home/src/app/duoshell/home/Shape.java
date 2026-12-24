// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The tiles' outline, and how an old icon, which brings an outline of its own, is fitted into it. */
final class Shape {
    /** How round: 2 is a circle, and the higher the squarer. The curve has no corner where it starts. */
    private static final double N = 3.7;

    private Shape() { }

    /** A superellipse that fills the box. */
    static Path tile(RectF at) {
        Path p = new Path();
        float cx = at.centerX(), cy = at.centerY(), rx = at.width() / 2, ry = at.height() / 2;
        for (int i = 0; i < 180; i++) {
            double t = i * Math.PI / 90, x = Math.cos(t), y = Math.sin(t);
            float px = cx + rx * (float) (Math.signum(x) * Math.pow(Math.abs(x), 2 / N));
            float py = cy + ry * (float) (Math.signum(y) * Math.pow(Math.abs(y), 2 / N));
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.close();
        return p;
    }

    /**
     * Draws an icon that is one picture. A picture on a plate (a square, a circle) is spread until
     * the plate is the tile; a bare mark stands on white.
     */
    static void old(Canvas c, Drawable icon, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(b));
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        int l = size, t = size, r = -1, bottom = -1, solid = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (Color.alpha(px[y * size + x]) < 200) continue;
                solid++;
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                bottom = Math.max(bottom, y);
            }
        }
        int w = r - l + 1, h = bottom - t + 1;
        boolean even = w > 0 && h > 0 && Math.min(w, h) >= 0.85f * Math.max(w, h);
        if (even && solid >= 0.775f * w * h) {
            // The plate's colour, just inside the middles of its four sides, fills the corners it lacks.
            int in = Math.max(1, w / 25), mx = l + w / 2, my = t + h / 2;
            int[] at = {px[(t + in) * size + mx], px[(bottom - in) * size + mx], px[my * size + l + in], px[my * size + r - in]};
            int red = 0, green = 0, blue = 0;
            for (int p : at) {
                red += Color.red(p);
                green += Color.green(p);
                blue += Color.blue(p);
            }
            c.drawColor(Color.rgb(red / 4, green / 4, blue / 4));
            android.graphics.Paint smooth = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(b, new Rect(l, t, r + 1, bottom + 1), new RectF(0, 0, size, size), smooth);
        } else {
            c.drawColor(Color.WHITE);
            int in = size / 7;
            icon.setBounds(in, in, size - in, size - in);
            icon.draw(c);
        }
    }
}
