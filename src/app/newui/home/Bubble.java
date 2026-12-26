// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** What can be done with something that is held: it stays clear in its place while the rest goes out of focus, with a glass of choices beside it. */
final class Bubble {
    private final Ui ui;
    private final Dialog d;
    private final LinearLayout box, acts, rows;

    Bubble(Ui ui, CharSequence title) {
        this.ui = ui;
        d = new Dialog(ui.a, android.R.style.Theme_Translucent_NoTitleBar);
        box = ui.column();
        TextView head = ui.text(title, 13, ui.t.accent);
        head.setTypeface(ui.bold);
        head.setGravity(Gravity.CENTER);
        head.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(2));
        box.addView(head, Ui.at(Ui.FULL, Ui.WRAP));
        acts = ui.row();
        acts.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(4));
        box.addView(acts, Ui.at(Ui.FULL, ui.dp(76)));
        rows = ui.column();
        box.addView(rows);
    }

    /** One of the choices side by side. */
    void act(int icon, int name, Runnable go) {
        LinearLayout v = ui.column();
        v.setGravity(Gravity.CENTER);
        v.addView(ui.icon(icon, ui.t.ink, 0), Ui.at(ui.dp(23), ui.dp(23)));
        TextView t = ui.text(ui.a.getString(name), 12, ui.t.ink);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(1), ui.dp(8), ui.dp(1), 0);
        v.addView(t, Ui.at(Ui.FULL, Ui.WRAP));
        ui.press(v);
        v.setOnClickListener(x -> {
            d.dismiss();
            go.run();
        });
        acts.addView(v, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
    }

    /** One of the things an app offers by itself. */
    void row(Drawable icon, CharSequence name, Runnable go) {
        if (rows.getChildCount() == 0) {
            View line = new View(ui.a);
            line.setBackgroundColor(ui.t.ink & 0xFFFFFF | 0x26000000);
            rows.addView(line, Ui.at(Ui.FULL, Math.max(1, ui.dp(1) / 2), ui.dp(18), 0, ui.dp(18), ui.dp(4)));
            rows.setPadding(0, 0, 0, ui.dp(8));
        }
        LinearLayout v = ui.row();
        v.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        v.setBackground(ui.ripple());
        ImageView i = new ImageView(ui.a);
        if (icon != null) i.setImageDrawable(icon);
        else i.setImageResource(R.drawable.ic_link);
        v.addView(i, Ui.at(ui.dp(28), ui.dp(28), 0, 0, ui.dp(14), 0));
        v.addView(ui.text(name, 16, ui.t.ink), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        v.setOnClickListener(x -> {
            d.dismiss();
            go.run();
        });
        rows.addView(v, Ui.at(Ui.FULL, ui.dp(48)));
    }

    /** Beside what is there on the screen, which looks like this. */
    void show(Rect at, Bitmap seen) {
        FrameLayout all = new FrameLayout(ui.a);
        all.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        all.setOnClickListener(v -> d.dismiss());
        ImageView copy = new ImageView(ui.a);
        copy.setImageBitmap(seen);
        copy.setScaleType(ImageView.ScaleType.FIT_XY);
        all.addView(copy, new FrameLayout.LayoutParams(at.width(), at.height()));
        if (ui.blurs()) ui.clear(box, 28);
        else ui.glass(box, 28);
        box.setClickable(true);
        all.addView(box, new FrameLayout.LayoutParams(ui.dp(acts.getChildCount() > 4 ? 336 : 300), Ui.WRAP));
        all.setAlpha(0);
        d.setContentView(all);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setStatusBarColor(0);
            w.setNavigationBarColor(0);
            if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
            if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
            w.setLayout(Ui.FULL, Ui.FULL);
            w.setDimAmount(0.32f);
            WindowManager.LayoutParams p = w.getAttributes();
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (ui.blurs()) {
                p.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                p.setBlurBehindRadius(ui.dp(22));
            }
            w.setAttributes(p);
        }
        d.show();
        all.post(() -> {
            int[] o = new int[2];
            all.getLocationOnScreen(o);
            int gap = ui.dp(12), x0 = at.left - o[0], y0 = at.top - o[1], wide = box.getWidth(), high = box.getHeight();
            copy.setTranslationX(x0);
            copy.setTranslationY(y0);
            int x = Math.max(gap, Math.min(all.getWidth() - wide - gap, x0 + at.width() / 2 - wide / 2)), y = y0 + at.height() + gap;
            if (y + high > all.getHeight() - ui.dp(36)) y = y0 - gap - high;
            if (y < ui.dp(40)) y = Math.max(ui.dp(40), (all.getHeight() - high) / 2);
            box.setTranslationX(x);
            box.setTranslationY(y);
            // It grows from what is held.
            box.setPivotX(Math.max(0, Math.min(wide, x0 + at.width() / 2f - x)));
            box.setPivotY(y > y0 ? 0 : high);
            box.setScaleX(0.6f);
            box.setScaleY(0.6f);
            box.setAlpha(0);
            all.setAlpha(1);
            copy.animate().scaleX(1.05f).scaleY(1.05f).setDuration(220).start();
            box.animate().scaleX(1).scaleY(1).alpha(1).setDuration(240).setInterpolator(new OvershootInterpolator(0.9f)).start();
        });
    }
}
