// SPDX-License-Identifier: GPL-3.0-or-later

package app.duoshell.run;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * What the panel shows while iOS is not there yet: DuoShell's own mark. Two shells slide in
 * from either side and settle one over the other; while iOS starts, they breathe.
 * A function of the time alone, drawn in its own units around x = 0, y growing downwards.
 */
final class BootAnimation {
    /** Seconds after which the picture has arrived; from then on it only idles. */
    static final float INTRO = 1.6f;
    /** The picture's width and how far it reaches above and below the origin. */
    static final float WIDTH = 232, TOP = -150, BOTTOM = 74;

    private static final int VIOLET = 0xFF7C67F2, WHITE = 0xFFF5F5F7;
    private static final float MIDDLE = (TOP + BOTTOM) / 2, HALF_W = 48, HALF_H = 78, ROUND = 26, APART = 26, LIFT = 14;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Draws the picture at `t` seconds, its origin at (cx, cy), `unit` pixels to a unit. */
    void draw(Canvas c, float cx, float cy, float unit, float t) {
        float u = Math.max(0, Math.min(1, t / (INTRO - 0.4f)));
        float in = 1 - (1 - u) * (1 - u) * (1 - u);
        float breath = t < INTRO ? 0 : (float) (0.5 - 0.5 * Math.cos((t - INTRO) * 2 * Math.PI / 2.8));
        float x = APART + 90 * (1 - in) + 5 * breath;
        c.save();
        c.translate(cx, cy);
        c.scale(unit, unit);
        shell(c, -x, MIDDLE - LIFT, VIOLET, in);
        shell(c, x, MIDDLE + LIFT, WHITE, in * (0.92f - 0.12f * breath));
        c.restore();
    }

    private void shell(Canvas c, float x, float y, int color, float opacity) {
        fill.setColor(color);
        fill.setAlpha(Math.round(255 * opacity));
        c.drawRoundRect(x - HALF_W, y - HALF_H, x + HALF_W, y + HALF_H, ROUND, ROUND, fill);
    }
}
