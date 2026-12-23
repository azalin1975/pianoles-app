package nl.pianoles.nativepreview;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import nl.pianoles.Translations;

/** Render the silent beat dial in the native lesson feedback row. */
@SuppressLint("ViewConstructor")
final class NativeVisualBeatPulse extends View {
    private static final int TRACK = 0xff494057;
    private static final int GOLD = 0xffffce71;
    private static final int MARKER_GOLD = 0xffc99a50;
    private static final int GLOW_TRACK = 0xff946634;
    private static final int GLOW_GOLD = 0xffffe4a8;
    private static final int GLOW_HALO = 0x55ffbf5b;
    private static final int GLOW_MS = 110;
    private static final int DOWNBEAT_GLOW_MS = 145;
    private static final int CENTER = 32;
    private static final int RADIUS = 24;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final Path progress = new Path();
    private final Path diamond = new Path();
    private final PathMeasure perimeter;
    private final float[] markerPosition = new float[2];
    private ScoreBeat beat;
    private long glowUntil;
    private float fraction;
    private int markerCount;
    private boolean glow;
    private String label = "–";

    /**
     * Create the dial with a fixed accessibility label and an initially hidden layout.
     * @param context lesson owner and translation context
     */
    NativeVisualBeatPulse(Context context) {
        super(context);
        setVisibility(GONE);
        setContentDescription(Translations.text("visual_beat_pulse"));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        outline.moveTo(CENTER, CENTER - RADIUS);
        outline.lineTo(CENTER + RADIUS, CENTER);
        outline.lineTo(CENTER, CENTER + RADIUS);
        outline.lineTo(CENTER - RADIUS, CENTER);
        outline.close();
        perimeter = new PathMeasure(outline, true);
        paint.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * Display a score sample without affecting the playback or microphone.
     * @param initialCount the first measure beat count, or zero when hidden
     * @param current beat at the score position, or null while idle or counting in
     * @param position score seconds at original tempo
     * @param running whether the transport is running
     */
    void update(int initialCount, ScoreBeat current, double position, boolean running) {
        boolean visible = initialCount > 0;
        if (visible != (getVisibility() == VISIBLE)) setVisibility(visible ? VISIBLE : GONE);
        if (!visible) {
            beat = null;
            label = "–";
            glowUntil = 0;
            return;
        }
        long now = SystemClock.uptimeMillis();
        boolean animated = ValueAnimator.areAnimatorsEnabled();
        boolean beatChanged = current == null ? beat != null
                : beat == null || current.time != beat.time || current.number != beat.number;
        if (!running || current == null) glowUntil = 0;
        else if (beatChanged) glowUntil = now + (current.accent ? DOWNBEAT_GLOW_MS : GLOW_MS);
        boolean nextGlow = animated && now < glowUntil;
        float nextFraction = 0;
        if (current != null) {
            double elapsed = animated ? (position - current.time) / (current.end - current.time) : 0;
            elapsed = Math.max(0, Math.min(1, elapsed));
            nextFraction = (float) ((current.number - 1 + elapsed) / current.count);
        }
        if (beatChanged) label = current == null ? "–" : Integer.toString(current.number);
        int nextCount = current == null ? initialCount : current.count;
        if (beatChanged || fraction != nextFraction || glow != nextGlow || markerCount != nextCount) {
            markerCount = nextCount;
            beat = current;
            fraction = nextFraction;
            glow = nextGlow;
            invalidate();
        }
    }

    /**
     * Paint the dark track, gold progress and diamonds, and white beat number.
     * @param canvas view canvas in device pixels
     */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth(), getHeight()) / 64f;
        canvas.save();
        canvas.translate((getWidth() - 64 * scale) / 2, (getHeight() - 64 * scale) / 2);
        canvas.scale(scale, scale);
        paint.setStyle(Paint.Style.STROKE);
        if (glow) {
            paint.setStrokeWidth(5);
            paint.setColor(GLOW_HALO);
            canvas.drawPath(outline, paint);
        }
        paint.setStrokeWidth(2);
        paint.setColor(glow ? GLOW_TRACK : TRACK);
        canvas.drawPath(outline, paint);
        if (fraction > 0) {
            paint.setColor(glow ? GLOW_GOLD : GOLD);
            progress.rewind();
            perimeter.getSegment(0, fraction * perimeter.getLength(), progress, true);
            canvas.drawPath(progress, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        drawMarkers(canvas, markerCount);
        paint.setColor(Color.WHITE);
        paint.setTypeface(beat != null && beat.accent ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        paint.setTextSize(26);
        canvas.drawText(label, CENTER, CENTER - (paint.ascent() + paint.descent()) / 2, paint);
        canvas.restore();
    }

    /**
     * Place the beat markers at equal distances along the same outline as progress.
     * @param canvas dial canvas in 64-unit coordinates
     * @param count number of beats in the current complete measure
     */
    private void drawMarkers(Canvas canvas, int count) {
        float length = perimeter.getLength();
        for (int index = 0; index < count; index++) {
            perimeter.getPosTan(length * index / count, markerPosition, null);
            float x = markerPosition[0];
            float y = markerPosition[1];
            float radius = index == 0 ? 4.25f : 2.8f;
            paint.setColor(index == 0 ? GOLD : MARKER_GOLD);
            diamond.rewind();
            diamond.moveTo(x, y - radius);
            diamond.lineTo(x + radius, y);
            diamond.lineTo(x, y + radius);
            diamond.lineTo(x - radius, y);
            diamond.close();
            canvas.drawPath(diamond, paint);
        }
    }
}
