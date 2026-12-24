// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.text.format.DateFormat;
import android.view.MotionEvent;
import android.view.View;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The day as a horizon: an arc from midnight to midnight, lit as far as the day has come, with a
 * point of light at this moment. Under it the time, the date, and what comes next.
 */
@SuppressLint("ViewConstructor")
final class Horizon extends View {
    private final Ui ui;
    private final float size;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Runnable onTime, onDate;

    /** `size` is 1 on the home screen and larger on the lock screen. */
    Horizon(Ui ui, float size) {
        super(ui.a);
        this.ui = ui;
        this.size = size;
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);  // a box behind the clock, once a key was used
    }

    void taps(Runnable time, Runnable date) {
        onTime = time;
        onDate = date;
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getEventTime() - e.getDownTime() < 400) {
            Runnable r = e.getY() < getHeight() * 0.68f ? onTime : onDate;
            if (r != null) r.run();
        }
        return super.onTouchEvent(e);
    }

    /** The time as glass: bright where the light falls on it, clear below, with a lit edge. */
    private void digits(Canvas c, String time, float x, float y, float d) {
        int ink = ui.t.over & 0xFFFFFF;
        boolean white = ui.t.over == 0xFFFFFFFF;
        p.setTypeface(ui.medium);
        p.setTextSize(84 * d);
        p.setFontFeatureSettings("tnum");
        android.graphics.Path path = new android.graphics.Path();
        p.getTextPath(time, 0, time.length(), x, y, path);
        path.op(path, new android.graphics.Path(), android.graphics.Path.Op.UNION);  // one outline: a digit's strokes lie over each other
        p.setFontFeatureSettings(null);
        float top = y - 62 * d;
        p.setShader(new LinearGradient(0, top, 0, y, new int[] {ink | 0xF0000000, ink | 0xB8000000, ink | 0x8C000000}, null, Shader.TileMode.CLAMP));
        p.setShadowLayer(9 * d, 0, 3 * d, white ? 0x47000018 : 0x1F203050);
        c.drawPath(path, p);
        p.clearShadowLayer();
        c.save();
        c.clipPath(path);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * d);
        p.setShader(new LinearGradient(0, top, 14 * d, y, new int[] {white ? 0xFFFFFFFF : ink | 0xFF000000, ink | 0x26000000, white ? 0xE6FFFFFF : ink | 0xC0000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
        p.setShader(null);
    }

    private static String pattern(Locale l, String s) {
        return DateFormat.getBestDateTimePattern(l, s);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = ui.dp(100) / 100f * size;
        Calendar now = Calendar.getInstance();
        float day = (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)) / 1440f;

        // The arc: a wide, flat piece of a circle.
        float left = w * 0.07f, right = w * 0.93f, rise = Math.min(h * 0.30f, 54 * d), base = 8 * d + rise;
        android.graphics.Path arc = new android.graphics.Path();
        arc.moveTo(left, base);
        arc.quadTo(w / 2, base - 2 * rise, right, base);
        PathMeasure m = new PathMeasure(arc, false);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.6f * d);
        p.setShader(null);
        p.setColor(ui.t.over & 0xFFFFFF | 0x3D000000);
        c.drawPath(arc, p);
        android.graphics.Path gone = new android.graphics.Path();
        m.getSegment(0, m.getLength() * day, gone, true);
        p.setStrokeWidth(2.6f * d);
        p.setShader(new LinearGradient(left, 0, Math.max(left + 1, left + (right - left) * day), 0, ui.t.accent & 0xFFFFFF | 0x1A000000, ui.t.accent, Shader.TileMode.CLAMP));
        c.drawPath(gone, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        float[] at = new float[2];
        for (int i = 0; i <= 4; i++) {  // midnight, six, noon, six, midnight
            m.getPosTan(m.getLength() * i / 4, at, null);
            p.setColor(ui.t.over & 0xFFFFFF | 0x80000000);
            c.drawCircle(at[0], at[1], 1.9f * d, p);
        }
        m.getPosTan(m.getLength() * day, at, null);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(at[0], at[1], 17 * d, ui.t.accent & 0xFFFFFF | 0x99000000, ui.t.accent & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(at[0], at[1], 17 * d, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(at[0], at[1], 5 * d, p);

        Locale l = Locale.getDefault();
        boolean full = DateFormat.is24HourFormat(getContext());
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(ui.t.over);
        float y = base + 68 * d;
        digits(c, DateFormat.format(full ? "HH:mm" : "h:mm", now).toString(), w / 2, y, d);
        p.setColor(ui.t.over);
        p.setTypeface(ui.bold);
        p.setTextSize(16 * d);
        y += 29 * d;
        c.drawText(DateFormat.format(pattern(l, "EEEEMMMMd"), now).toString(), w / 2, y, p);
        AlarmManager.AlarmClockInfo next = getContext().getSystemService(AlarmManager.class).getNextAlarmClock();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        String more = next != null && next.getTriggerTime() - System.currentTimeMillis() < 86400000L
                ? getContext().getString(R.string.alarm_at, DateFormat.format(pattern(l, full ? "EEEHHmm" : "EEEhmma"), new Date(next.getTriggerTime())))
                : getContext().getString(hour < 5 ? R.string.good_night : hour < 12 ? R.string.good_morning : hour < 18 ? R.string.good_afternoon : R.string.good_evening);
        p.setTypeface(ui.regular);
        p.setTextSize(14 * d);
        p.setColor(ui.t.overFaint);
        c.drawText(more, w / 2, y + 22 * d, p);
        setContentDescription(DateFormat.format(pattern(l, full ? "EEEEMMMMdHHmm" : "EEEEMMMMdhmma"), now));
    }
}
