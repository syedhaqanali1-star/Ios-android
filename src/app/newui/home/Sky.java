// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Calendar;

/**
 * The picture behind everything: light falling through large sheets of glass. "Living" takes its
 * colours from the hour, from dawn over noon to night; the others stay as they are.
 */
final class Sky {
    static final String[] KINDS = {"silk", "flow", "living", "aurora", "graphite", "porcelain"};

    // The living sky through the day: the hour, then its colours from the top down.
    private static final float[] HOURS = {0, 5, 6.5f, 9, 13, 17, 19, 21, 24};
    private static final int[][] DAY = {
        {0xFF060A1C, 0xFF0F1A3E, 0xFF23346B}, {0xFF101535, 0xFF38346E, 0xFF8A5B84}, {0xFF33508F, 0xFFB37F9C, 0xFFF6B58A},
        {0xFF2C6BB5, 0xFF62A9D9, 0xFFBEE0E6}, {0xFF1F6FC4, 0xFF58ACE3, 0xFFB5E0EE}, {0xFF2F62A8, 0xFF8FA6C4, 0xFFF4C793},
        {0xFF2B2F6B, 0xFFA45583, 0xFFF38F63}, {0xFF0B1030, 0xFF2A2A62, 0xFF5B4A86}, {0xFF060A1C, 0xFF0F1A3E, 0xFF23346B}};

    private static String cachedKey;
    private static Bitmap cached, cachedMid, cachedSoft;

    private Sky() { }

    static synchronized Bitmap picture(Context c, int w, int h) {
        String key = Prefs.look(c) + w + "x" + h;
        if (key.equals(cachedKey)) return cached;
        String kind = Prefs.text(c, Prefs.SKY);
        Bitmap b = null;
        if (Prefs.PHOTO.equals(kind)) {
            Bitmap photo = BitmapFactory.decodeFile(Prefs.photo(c).getPath());
            if (photo != null) b = crop(photo, w, h);
        }
        if (b == null) b = draw(kind, w, h, hour(), Prefs.accent(c));
        cached = b;
        cachedMid = soften(b, 6, 2);
        cachedSoft = soften(b, 20, 3);
        cachedKey = key;
        return b;
    }

    /** The last picture out of focus and small: what glass over it shows. */
    static synchronized Bitmap soft() {
        return cachedSoft;
    }

    /** The same, less far out of focus: what the clearest glass shows. */
    static synchronized Bitmap mid() {
        return cachedMid;
    }

    static float hour() {
        Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60f;
    }

    static int mix(int a, int b, float u) {
        return Color.argb(Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * u), Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * u),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * u), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u));
    }

    static Bitmap draw(String kind, int w, int h, float hour, int accent) {
        if ("silk".equals(kind)) return Bitmap.createBitmap(Silk.paint(w, h, accent), w, h, Bitmap.Config.ARGB_8888);
        if ("flow".equals(kind)) {
            int k = w > 400 ? 2 : 1;  // slow colours: half the size does
            Bitmap b = Bitmap.createBitmap(Flow.paint(w / k, h / k), w / k, h / k, Bitmap.Config.ARGB_8888);
            return k == 1 ? b : Bitmap.createScaledBitmap(b, w, h, true);
        }
        int[] sky;
        int glow, sheet;
        float gx, gy;
        switch (kind) {
            case "aurora":
                sky = new int[] {0xFF1A1147, 0xFF5B2FA8, 0xFF1FA2B8};
                glow = 0xFF5FA8; gx = 0.85f; gy = 0.30f; sheet = 0xFFFFFF;
                break;
            case "graphite":
                sky = new int[] {0xFF0B0D11, 0xFF1A1E26, 0xFF323947};
                glow = 0x7E93B8; gx = 0.2f; gy = 0.12f; sheet = 0xC9D6EC;
                break;
            case "porcelain":
                sky = new int[] {0xFFF3F5F8, 0xFFDDE4EC, 0xFFBFCBDA};
                glow = 0xFFFFFF; gx = 0.75f; gy = 0.15f; sheet = 0xFFFFFF;
                break;
            default:
                int i = 0;
                while (i < HOURS.length - 2 && hour >= HOURS[i + 1]) i++;
                float u = Math.max(0, Math.min(1, (hour - HOURS[i]) / (HOURS[i + 1] - HOURS[i])));
                sky = new int[] {mix(DAY[i][0], DAY[i + 1][0], u), mix(DAY[i][1], DAY[i + 1][1], u), mix(DAY[i][2], DAY[i + 1][2], u)};
                float day = (hour - 6) / 13;  // the sun's way over the sky; at night the moon stands high
                boolean sun = day >= 0 && day <= 1;
                glow = sun ? 0xFFE2B0 : 0x9DB4FF;
                gx = sun ? 0.08f + 0.84f * day : 0.74f;
                gy = sun ? 0.44f - 0.34f * (float) Math.sin(Math.PI * day) : 0.15f;
                sheet = 0xFFFFFF;
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.15f, h, sky, new float[] {0, 0.55f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float size = Math.max(w, h);
        p.setShader(new RadialGradient(w * gx, h * gy, size * 0.42f, new int[] {0xB0000000 | glow, 0x40000000 | glow, glow}, new float[] {0, 0.35f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        // The sheets: large, tilted, one behind another, each lit along its upper edge.
        float[][] at = {{0.62f, 0.30f, 0.62f}, {0.30f, 0.62f, 0.56f}, {0.80f, 0.92f, 0.60f}};
        for (int i = 0; i < 3; i++) {
            c.save();
            c.rotate(-24, w * at[i][0], h * at[i][1]);
            float half = size * at[i][2] / 2, r = half * 0.34f, x = w * at[i][0], y = h * at[i][1];
            RectF box = new RectF(x - half, y - half * 0.7f, x + half, y + half * 0.7f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom, 0x30000000 | sheet, 0x05000000 | sheet, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, size * 0.0011f));
            p.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom, new int[] {0x8C000000 | sheet, 0x14000000 | sheet, 0x3C000000 | sheet}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
        return b;
    }

    static Bitmap crop(Bitmap b, int w, int h) {
        float s = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((w - b.getWidth() * s) / 2, (h - b.getHeight() * s) / 2);
        new Canvas(out).drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static Bitmap soften(Bitmap b, int less, int turns) {
        int w = Math.max(8, b.getWidth() / less), h = Math.max(8, b.getHeight() / less);
        Bitmap s = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, Math.min(b.getWidth(), w * 4), Math.min(b.getHeight(), h * 4), true), w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h], to = new int[w * h];
        s.getPixels(px, 0, w, 0, 0, w, h);
        for (int turn = 0; turn < turns; turn++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int r = 0, g = 0, bl = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int p = px[Math.max(0, Math.min(h - 1, y + dy)) * w + Math.max(0, Math.min(w - 1, x + dx))];
                            r += p >> 16 & 255;
                            g += p >> 8 & 255;
                            bl += p & 255;
                        }
                    }
                    to[y * w + x] = 0xFF000000 | r / 9 << 16 | g / 9 << 8 | bl / 9;
                }
            }
            int[] t = px;
            px = to;
            to = t;
        }
        s.setPixels(px, 0, w, 0, 0, w, h);
        return s;
    }
}
