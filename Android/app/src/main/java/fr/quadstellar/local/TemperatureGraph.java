package fr.quadstellar.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** UI-thread history. Call invalidate() after changing the sample list. */
final class TemperatureGraph extends View {
    static final class Point {
        final long timeMs;
        final double temperatureC;

        Point(long timeMs, double temperatureC) {
            this.timeMs = timeMs;
            this.temperatureC = temperatureC;
        }
    }

    private static final int MINT = 0xff61e5cf, TEXT = 0xffaec0cf;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path(), area = new Path();
    private final List<Point> samples;
    private final float dp;
    private final DecimalFormat degrees = new DecimalFormat("0.0 '°C'",
            DecimalFormatSymbols.getInstance(L.locale()));
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", L.locale());
    private final SimpleDateFormat dated = new SimpleDateFormat(L.s("MMM d HH:mm", "dd/MM HH:mm"), L.locale());
    private final SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", L.locale());
    private String summary = L.s("No temperature readings", "Aucune mesure de température");
    private Shader shading;

    public TemperatureGraph(Context context, List<TemperatureGraph.Point> samples) {
        super(context);
        this.samples = samples;
        dp = getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setContentDescription(summary);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > 0) shading = new LinearGradient(0, 0, 0, h * 0.83f,
                0x4861e5cf, 0x0361e5cf, Shader.TileMode.CLAMP);
    }

    private void font(float sp, float limitDp, boolean medium) {
        paint.setTypeface(medium ? MEDIUM : Typeface.DEFAULT);
        paint.setTextSize(Math.min(limitDp * dp, TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics())));
    }

    private void label(Canvas canvas, String text, float x, float centerY,
                       Paint.Align align, int color, float maxWidth) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextAlign(align);
        float size = paint.getTextSize();
        float width = paint.measureText(text);
        if (width > maxWidth) paint.setTextSize(size * maxWidth / width);
        canvas.drawText(text, x, centerY - (paint.ascent() + paint.descent()) / 2f, paint);
        paint.setTextSize(size);
    }

    private static boolean valid(Point p) {
        return p != null && !Double.isNaN(p.temperatureC) && !Double.isInfinite(p.temperatureC);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w < 100 * dp || h < 80 * dp) return;
        Point first = null, last = null;
        double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
        int count = 0;
        for (Point p : samples) {
            if (!valid(p)) continue;
            if (first == null || p.timeMs < first.timeMs) first = p;
            if (last == null || p.timeMs >= last.timeMs) last = p;
            low = Math.min(low, p.temperatureC);
            high = Math.max(high, p.temperatureC);
            count++;
        }
        if (count == 0) {
            summary = L.s("No temperature readings", "Aucune mesure de température");
            font(14, 18, false);
            label(canvas, summary, w / 2, h / 2, Paint.Align.CENTER, TEXT, w - 12 * dp);
            return;
        }
        if (count == 1) {
            String value = degrees.format(last.temperatureC);
            String when = L.s("First reading at ", "Première mesure à ") + clock.format(new Date(last.timeMs));
            summary = when + ", " + value;
            font(24, 30, true);
            label(canvas, value, w / 2, h / 2 - 12 * dp, Paint.Align.CENTER, MINT, w);
            font(13, 16, false);
            label(canvas, when, w / 2, h / 2 + 17 * dp, Paint.Align.CENTER, TEXT, w);
            return;
        }

        Date from = new Date(first.timeMs), to = new Date(last.timeMs);
        SimpleDateFormat pattern = day.format(from).equals(day.format(to)) ? clock : dated;
        String start = pattern.format(from), end = pattern.format(to);
        String min = degrees.format(low), max = degrees.format(high);
        summary = count + L.s(" readings from ", " mesures de ") + start + L.s(" to ", " à ") + end
                + ". Minimum " + min + ", maximum " + max
                + L.s(", latest temperature ", ", dernière température ") + degrees.format(last.temperatureC);
        font(13, 17, true);
        label(canvas, "Min  " + min, 0, 11 * dp, Paint.Align.LEFT, TEXT, w * .48f);
        label(canvas, "Max  " + max, w, 11 * dp, Paint.Align.RIGHT, TEXT, w * .48f);

        // Use whole degrees with a range of at least two degrees so 0.1 °C changes stay small.
        int bottomC = (int)Math.floor(low), topC = (int)Math.ceil(high);
        if (topC - bottomC < 2) {
            bottomC = (int)Math.round((low + high) / 2) - 1;
            topC = bottomC + 2;
        }
        font(11, 14, false);
        String upper = topC + "°", lower = bottomC + "°";
        float left = Math.min(w * .24f, Math.max(paint.measureText(upper), paint.measureText(lower)) + 11 * dp);
        float right = w - 7 * dp, top = 36 * dp, bottom = h - 28 * dp;
        label(canvas, upper, 0, top, Paint.Align.LEFT, TEXT, left - 6 * dp);
        label(canvas, lower, 0, bottom, Paint.Align.LEFT, TEXT, left - 6 * dp);
        paint.setStrokeWidth(dp);
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2;
            paint.setColor(i == 1 ? 0x1aaec0cf : 0x32aec0cf);
            canvas.drawLine(left, y, right, y, paint);
        }

        // Keep the time axis proportional even when a reading arrives late.
        curve.rewind();
        long duration = last.timeMs - first.timeMs;
        boolean started = false;
        float fromX = 0, toX = 0, latestY = 0;
        for (Point p : samples) {
            if (!valid(p)) continue;
            double fraction = duration == 0 ? .5 : (double)(p.timeMs - first.timeMs) / duration;
            float x = left + (float)fraction * (right - left);
            float y = bottom - (float)((p.temperatureC - bottomC) / (topC - bottomC)) * (bottom - top);
            if (!started) { curve.moveTo(x, y); fromX = x; started = true; }
            else curve.lineTo(x, y);
            toX = x;
            if (p == last) latestY = y;
        }
        area.set(curve);
        area.lineTo(toX, bottom);
        area.lineTo(fromX, bottom);
        area.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MINT);
        paint.setShader(shading);
        canvas.drawPath(area, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * dp);
        canvas.drawPath(curve, paint);
        paint.setStyle(Paint.Style.FILL);
        float latestX = duration == 0 ? (left + right) / 2 : right;
        paint.setColor(0x3561e5cf);
        canvas.drawCircle(latestX, latestY, 6 * dp, paint);
        paint.setColor(MINT);
        canvas.drawCircle(latestX, latestY, 3 * dp, paint);

        font(12, 15, false);
        if (start.equals(end)) {
            label(canvas, end, (left + right) / 2, h - 9 * dp, Paint.Align.CENTER, TEXT, right - left);
        } else {
            float room = (right - left) * .48f;
            label(canvas, start, left, h - 9 * dp, Paint.Align.LEFT, TEXT, room);
            label(canvas, end, right, h - 9 * dp, Paint.Align.RIGHT, TEXT, room);
        }
    }
}
