// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** DuoShell's own wallpapers: a sky and three soft ridges, lit along their crests, in four lights. */
final class Backdrop {
    static final String[] KINDS = {"tide", "dunes", "dawn", "night"};

    private Backdrop() { }

    static Bitmap draw(String kind, int w, int h) {
        int[] sky;
        int[][] ridges;
        int glow, crest;
        float gx, gy, lean;
        switch (kind) {
            case "dunes":
                sky = new int[] {0xFF2B2466, 0xFF7A4FC0, 0xFFE9798F, 0xFFF6B27A};
                ridges = new int[][] {{0xCC9A56C4, 0xCC4A3AA0}, {0xE0C8588F, 0xE0522F86}, {0xFF6B3A9C, 0xFF1D1A4E}};
                glow = 0xFFC9B8; crest = 0xFFE3D0; gx = 0.78f; gy = 0.2f; lean = 1;
                break;
            case "dawn":
                sky = new int[] {0xFF5B7FC7, 0xFF9FA8DC, 0xFFF3B7A8, 0xFFF9D9A8};
                ridges = new int[][] {{0xCCE79A9C, 0xCCB76E93}, {0xE0C77A98, 0xE0745A9A}, {0xFF7B609E, 0xFF35366E}};
                glow = 0xFFF0C8; crest = 0xFFF6E4; gx = 0.3f; gy = 0.38f; lean = -1;
                break;
            case "night":
                sky = new int[] {0xFF05070F, 0xFF0D1430, 0xFF1D2A5C, 0xFF2C3E78};
                ridges = new int[][] {{0xCC1D2C5E, 0xCC0E1535}, {0xE0141F48, 0xE00A0F26}, {0xFF0D1430, 0xFF04060D}};
                glow = 0x7FA8FF; crest = 0xA9C4FF; gx = 0.7f; gy = 0.3f; lean = -1;
                break;
            default:  // tide
                sky = new int[] {0xFF1C4E8C, 0xFF2F86B8, 0xFF6CC5C6, 0xFFB9E6D8};
                ridges = new int[][] {{0xCC3FB3B8, 0xCC1F78A8}, {0xE02490A8, 0xE0174F8E}, {0xFF1B5E9E, 0xFF0B2452}};
                glow = 0xE4FFF6; crest = 0xE9FFFB; gx = 0.22f; gy = 0.3f; lean = 1;
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.3f, h * 0.9f, sky, new float[] {0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * gx, h * gy, w * 0.75f, 0x88000000 | glow, glow, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        for (int i = 0; i < 3; i++) {
            float top = h * (0.50f + 0.15f * i), lift = h * 0.10f, tilt = (i % 2 == 0 ? 1 : -1) * lean;
            Path d = new Path();
            d.moveTo(-w * 0.1f, top + lift * tilt);
            d.cubicTo(w * 0.3f, top - lift * 1.4f * tilt, w * 0.6f, top + lift * 1.2f * tilt, w * 1.1f, top - lift * 0.7f * tilt);
            d.lineTo(w * 1.1f, h * 1.1f);
            d.lineTo(-w * 0.1f, h * 1.1f);
            d.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, top - lift, 0, h, ridges[i][0], ridges[i][1], Shader.TileMode.CLAMP));
            c.drawPath(d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.min(w, h) * 0.004f);
            p.setShader(new LinearGradient(0, 0, w, 0, 0x10000000 | crest, 0x99000000 | crest, Shader.TileMode.CLAMP));
            c.drawPath(d, p);
        }
        return b;
    }
}
