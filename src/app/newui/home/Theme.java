// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

/** The glass's colours, and the inks that read on it and on the picture. */
final class Theme {
    final int top, bottom, rim, ink, faint, over, overFaint, accent, veil, thinTop, thinBottom;
    /** How clear the glass is, from 0 (frosted) to 1. */
    final float clarity;
    final boolean light;

    private Theme(int top, int bottom, int rim, boolean light, boolean lightBehind, int accent, float clarity) {
        this.clarity = clarity;
        // On a screen that is out of focus already, the clearest glass is a little lighter than what is behind it.
        thinTop = clarity == 1 ? light ? 0x80FFFFFF : 0x2EFFFFFF : top;
        thinBottom = clarity == 1 ? light ? 0x59FFFFFF : 0x14FFFFFF : bottom;
        this.top = top;
        this.bottom = bottom;
        this.rim = rim;
        this.light = light;
        ink = light ? 0xFF14171D : Color.WHITE;
        faint = light ? 0x99141A24 : 0xB8FFFFFF;
        over = lightBehind ? 0xFF14171D : Color.WHITE;
        overFaint = lightBehind ? 0xB3141A24 : 0xD0FFFFFF;
        this.accent = accent;
        veil = light ? 0x66F4F6FA : 0x730A0D14;
    }

    static Theme of(Context c, Bitmap soft) {
        float[] seen = average(soft);
        boolean lightBehind = seen[2] > 0.80f && seen[1] < 0.30f;
        int accent = Prefs.accent(c);
        switch (Prefs.text(c, Prefs.THEME)) {
            case Prefs.FROST: return new Theme(0xB8FFFFFF, 0x8CFFFFFF, 0xF0, true, lightBehind, deep(accent), 0.3f);
            case Prefs.AURORA: return new Theme(Sky.mix(0x4DFFFFFF, accent & 0xFFFFFF | 0x4D000000, 0.45f), 0x1FFFFFFF, 0xE0, lightBehind, lightBehind, lightBehind ? deep(accent) : Sky.mix(accent, Color.WHITE, 0.6f), 0.7f);
            case Prefs.AUTO:
                // The picture's own hue: as a tint for the glass, and brightened for the accent.
                int tint = Color.HSVToColor(new float[] {seen[0], Math.min(0.55f, seen[1]), lightBehind ? 0.97f : 0.34f});
                int own = Color.HSVToColor(new float[] {seen[0], seen[1] < 0.08f ? seen[1] : 0.45f, 1});
                return new Theme(tint & 0xFFFFFF | 0x8C000000, tint & 0xFFFFFF | 0x66000000, 0xC0, lightBehind, lightBehind, lightBehind ? deep(own) : own, 0.4f);
            case Prefs.CRYSTAL: return lightBehind ? new Theme(0x59FFFFFF, 0x33FFFFFF, 0xFF, true, true, deep(accent), 1)
                    : new Theme(seen[2] < 0.42f ? 0x38526A94 : 0x24101626, seen[2] < 0.42f ? 0x242C3C5C : 0x3D0C101C, 0xFF, false, false, Sky.mix(accent, Color.WHITE, 0.45f), 1);
            default: return new Theme(0x7A171A21, 0x8F0D0F14, 0xC0, false, lightBehind, accent, 0.4f);
        }
    }

    /** An accent dark enough to read on light glass. */
    private static int deep(int colour) {
        float[] hsv = new float[3];
        Color.colorToHSV(colour, hsv);
        hsv[1] = Math.min(1, hsv[1] * 1.5f);
        hsv[2] = Math.min(hsv[2], 0.72f);
        return Color.HSVToColor(hsv);
    }

    private static float[] average(Bitmap b) {
        float[] hsv = {210, 0.2f, 0.4f};
        if (b == null) return hsv;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        long r = 0, g = 0, bl = 0;
        for (int p : px) {
            r += p >> 16 & 255;
            g += p >> 8 & 255;
            bl += p & 255;
        }
        Color.RGBToHSV((int) (r / px.length), (int) (g / px.length), (int) (bl / px.length), hsv);
        return hsv;
    }
}
