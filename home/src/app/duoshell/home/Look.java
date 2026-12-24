// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.io.File;

/** What the user chose for the home screen's looks, and the picture behind it. */
final class Look {
    static final String STYLE = "style", TINT = "tint", LEFT = "card-left", RIGHT = "card-right", PICTURE = "picture";
    static final String COLOUR = "colour", DARK = "dark", CLEAR = "clear", TINTED = "tinted";
    static final String PHOTO = "photo", SYSTEM = "system";
    static final int[] TINTS = {0xFF7C9BFF, 0xFF4FD1C5, 0xFF7BD88F, 0xFFFFD166, 0xFFFF9F68, 0xFFFF7A8A, 0xFFD59BFF, 0xFFE8E8EE};

    private static String cachedKey;
    private static Bitmap cached, cachedSoft;

    private Look() { }

    static SharedPreferences prefs(Context c) {
        return LockWatch.prefs(c);
    }

    static String style(Context c) {
        // Before there were four styles there was a switch for the clear one.
        return prefs(c).getString(STYLE, prefs(c).getBoolean("clear-icons", false) ? CLEAR : COLOUR);
    }

    static int tint(Context c) {
        return prefs(c).getInt(TINT, TINTS[0]);
    }

    static String card(Context c, String side) {
        return prefs(c).getString(side, LEFT.equals(side) ? Widgets.CLOCK : Widgets.CALENDAR);
    }

    static String picture(Context c) {
        return prefs(c).getString(PICTURE, "tide");
    }

    static File photo(Context c) {
        return new File(c.getFilesDir(), "photo.jpg");
    }

    /** Everything the home screen is built from: where it changes, the screen is built again. */
    static String key(Context c) {
        return style(c) + tint(c) + card(c, LEFT) + card(c, RIGHT) + pictureKey(c);
    }

    private static String pictureKey(Context c) {
        return picture(c) + (PHOTO.equals(picture(c)) ? photo(c).lastModified() : 0);
    }

    /** The picture at the screen's size; for the phone's own wallpaper, `fallback` or null. */
    static synchronized Bitmap backdrop(Context c, int w, int h, String fallback) {
        String kind = picture(c);
        if (SYSTEM.equals(kind)) {
            if (fallback == null) return null;
            kind = fallback;
        }
        String key = pictureKey(c) + kind + w + "x" + h;
        if (key.equals(cachedKey)) return cached;
        Bitmap b = PHOTO.equals(kind) ? crop(BitmapFactory.decodeFile(photo(c).getPath()), w, h) : null;
        if (b == null) b = Backdrop.draw(PHOTO.equals(kind) ? "tide" : kind, w, h);
        cached = b;
        cachedSoft = soften(b);
        cachedKey = key;
        return b;
    }

    /** The last picture out of focus, small: what glass over it shows. */
    static synchronized Bitmap soft() {
        return cachedSoft;
    }

    static Bitmap crop(Bitmap b, int w, int h) {
        if (b == null) return null;
        float s = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((w - b.getWidth() * s) / 2, (h - b.getHeight() * s) / 2);
        new Canvas(out).drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    /** Down to a few pixels, then two box blurs there: cheap, and done once a picture. */
    private static Bitmap soften(Bitmap b) {
        int w = Math.max(8, b.getWidth() / 16), h = Math.max(8, b.getHeight() / 16);
        Bitmap half = Bitmap.createScaledBitmap(b, w * 4, h * 4, true);
        Bitmap s = Bitmap.createScaledBitmap(half, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h], to = new int[w * h];
        s.getPixels(px, 0, w, 0, 0, w, h);
        for (int turn = 0; turn < 2; turn++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int r = 0, g = 0, bl = 0, n = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int p = px[Math.max(0, Math.min(h - 1, y + dy)) * w + Math.max(0, Math.min(w - 1, x + dx))];
                            r += p >> 16 & 255;
                            g += p >> 8 & 255;
                            bl += p & 255;
                            n++;
                        }
                    }
                    to[y * w + x] = 0xFF000000 | r / n << 16 | g / n << 8 | bl / n;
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
