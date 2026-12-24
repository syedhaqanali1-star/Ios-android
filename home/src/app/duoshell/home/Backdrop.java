// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** DuoShell's wallpaper: an evening sky and three soft dunes, lit along their crests. */
final class Backdrop {
    private Backdrop() { }

    static Bitmap draw(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.3f, h, new int[] {0xFF2B2466, 0xFF7A4FC0, 0xFFE9798F, 0xFFF6B27A},
                new float[] {0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.78f, h * 0.2f, w * 0.75f, 0x88FFC9B8, 0x00FFC9B8, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        int[][] dunes = {{0xCC9A56C4, 0xCC4A3AA0}, {0xE0C8588F, 0xE0522F86}, {0xFF6B3A9C, 0xFF1D1A4E}};
        for (int i = 0; i < 3; i++) {
            float top = h * (0.50f + 0.15f * i), lift = h * 0.10f, lean = i % 2 == 0 ? 1 : -1;
            android.graphics.Path d = new android.graphics.Path();
            d.moveTo(-w * 0.1f, top + lift * lean);
            d.cubicTo(w * 0.3f, top - lift * 1.4f * lean, w * 0.6f, top + lift * 1.2f * lean, w * 1.1f, top - lift * 0.7f * lean);
            d.lineTo(w * 1.1f, h);
            d.lineTo(-w * 0.1f, h);
            d.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, top - lift, 0, h, dunes[i][0], dunes[i][1], Shader.TileMode.CLAMP));
            c.drawPath(d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w * 0.005f);
            p.setShader(new LinearGradient(0, 0, w, 0, 0x10FFFFFF, 0x99FFE3D0, Shader.TileMode.CLAMP));
            c.drawPath(d, p);
        }
        return b;
    }
}
