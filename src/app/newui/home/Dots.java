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
    private final android.graphics.Path house = new android.graphics.Path();
    boolean home, plus;  // the marks of the home screen, and the place for one page more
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
        float d = ui.dp(100) / 100f, r = 3.5f * d, step = 17.5f * d, x = getWidth() / 2f - (count - 1) * step / 2, y = getHeight() / 2f;
        for (int i = 0; i < count; i++, x += step) {
            float on = Math.max(0, 1 - Math.abs(at - i));
            p.setColor(ui.t.over & 0xFFFFFF | Math.round(255 * (0.42f + 0.58f * on)) << 24);
            if (home && i == 0) {  // the page beside them all
                c.drawRoundRect(new RectF(x - r, y - r * 0.85f, x + r, y - r * 0.30f), r, r, p);
                c.drawRoundRect(new RectF(x - r, y + r * 0.30f, x + r, y + r * 0.85f), r, r, p);
            } else if (home && i == 1) {  // the first
                house.rewind();
                house.moveTo(x, y - r * 1.15f);
                house.lineTo(x + r * 1.1f, y - r * 0.25f);
                house.lineTo(x + r * 1.1f, y + r);
                house.lineTo(x - r * 1.1f, y + r);
                house.lineTo(x - r * 1.1f, y - r * 0.25f);
                house.close();
                c.drawPath(house, p);
            } else if (plus && i == count - 1) {
                c.drawRoundRect(new RectF(x - r, y - d * 0.9f, x + r, y + d * 0.9f), d, d, p);
                c.drawRoundRect(new RectF(x - d * 0.9f, y - r, x + d * 0.9f, y + r), d, d, p);
            } else {
                c.drawCircle(x, y, r, p);
            }
        }
    }
}
