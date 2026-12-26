// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Which page shows: two short lines for Today, a dot for each home page, the present one drawn out long. */
@SuppressLint("ViewConstructor")
final class Dots extends View {
    private final Ui ui;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int count;
    private float at;

    Dots(Ui ui) {
        super(ui.a);
        this.ui = ui;
    }

    float at() {
        return at;
    }

    void set(int count, float at) {
        this.count = count;
        this.at = at;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = ui.dp(100) / 100f, r = 3.2f * d, step = 15 * d, more = 9 * d, x = getWidth() / 2f - ((count - 1) * step + more) / 2, y = getHeight() / 2f;
        for (int i = 0; i < count; i++) {
            float on = Math.max(0, 1 - Math.abs(at - i)), wide = more * on;
            p.setColor(ui.t.over & 0xFFFFFF | Math.round(255 * (0.38f + 0.62f * on)) << 24);
            if (i == 0) {
                c.drawRoundRect(new RectF(x - r * 1.3f, y - r, x + r * 1.3f + wide * 0.5f, y - r * 0.25f), r, r, p);
                c.drawRoundRect(new RectF(x - r * 1.3f, y + r * 0.25f, x + r * 0.6f + wide * 0.5f, y + r), r, r, p);
            } else {
                c.drawRoundRect(new RectF(x - r, y - r, x + r + wide, y + r), r, r, p);
            }
            x += step + wide;
        }
    }
}
