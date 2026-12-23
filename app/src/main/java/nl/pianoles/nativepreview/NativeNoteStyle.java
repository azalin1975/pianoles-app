package nl.pianoles.nativepreview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/** Paint falling notes with the same glass gradient and moving texture as the web roll. */
final class NativeNoteStyle {
    private static final int BEVEL_DP = 3;
    private static final int STRIPE_WIDTH_DP = 30;
    private static final int STRIPE_SPACING_DP = 84;
    private static final int RADIUS_DP = 4;
    private static final int STRIPE_COLOR = 0x3625143e;
    private static final int BEVEL_COLOR = 0x88f2e8ff;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path note = new Path();
    private final Path stripes = new Path();
    private final float bevelSize;
    private final float stripeWidth;
    private final float stripeSpacing;
    private final float radius;

    /**
     * Resolve the shared design dimensions into native view pixels.
     * @param context host context used to resolve display density
     */
    NativeNoteStyle(Context context) {
        bevelSize = LessonStyle.dp(context, BEVEL_DP);
        stripeWidth = LessonStyle.dp(context, STRIPE_WIDTH_DP);
        stripeSpacing = LessonStyle.dp(context, STRIPE_SPACING_DP);
        radius = LessonStyle.dp(context, RADIUS_DP);
    }

    /**
     * Draw a fixed-color note with darker glass at its bottom and light bevels.
     * The note's unclipped geometry anchors the gradient and 45-degree stripes.
     * @param canvas drawing surface
     * @param left visible left edge in pixels
     * @param width visible lane width in pixels
     * @param top visible top of the bar
     * @param bottom visible bottom of the bar
     * @param noteTop unclipped top of the note
     * @param noteBottom unclipped bottom of the note
     * @param leftHand whether this is a left-hand guide note
     * @param backing whether this note belongs to the accompaniment
     * @param gold whether this note is held on time
     * @param opacity overall drawing opacity from zero to one
     */
    void draw(Canvas canvas, float left, float width, float top, float bottom, double noteTop,
            double noteBottom, boolean leftHand, boolean backing, float opacity, boolean gold) {
        float right = left + width;
        float height = bottom - top;
        float corner = Math.min(radius, Math.min(width, height) / 2);
        float bevel = Math.min(bevelSize, width / 3);
        int light = 0xffc4abf2;
        int dark = 0xff8461bd;
        if (gold) {
            light = 0xfffff3a1;
            dark = 0xffffb31a;
        } else if (backing) {
            light = 0xff7957a4;
            dark = 0xff4a2c71;
        } else if (leftHand) {
            light = 0xffd57a95;
            dark = 0xffb4536c;
        }

        note.reset();
        note.addRoundRect(left, top, right, bottom, corner, corner, Path.Direction.CW);
        paint.setShader(new LinearGradient(left, (float) noteTop, left, (float) noteBottom,
                light, dark, Shader.TileMode.CLAMP));
        paint.setAlpha(Math.round(255 * opacity));
        canvas.drawPath(note, paint);
        paint.setShader(null);

        int save = canvas.save();
        canvas.clipPath(note);
        if (width >= 3 && height >= 4) drawStripes(canvas, left, right, top, bottom, noteBottom, opacity);
        paint.setColor(BEVEL_COLOR);
        paint.setAlpha(Math.round(136 * opacity));
        canvas.drawRect(right - bevel, top, right, bottom, paint);
        if (noteBottom <= bottom + 0.01) {
            float bottomBevel = Math.min(bevelSize, height / 2);
            canvas.drawRect(left, bottom - bottomBevel, right - bevel, bottom, paint);
        }
        canvas.restoreToCount(save);
    }

    /**
     * Draw the visible diagonal texture inside the note's rounded clip.
     * @param canvas clipped note surface
     * @param left bar's left edge
     * @param right bar's right edge
     * @param top bar's visible top
     * @param bottom bar's visible bottom
     * @param origin unclipped onset edge
     * @param opacity overall note drawing opacity
     */
    private void drawStripes(Canvas canvas, float left, float right, float top, float bottom,
            double origin, float opacity) {
        float rise = right - left;
        float first = top + (float) ((origin - top) % stripeSpacing) - stripeSpacing;
        stripes.reset();
        for (float y = first; y <= bottom + rise + stripeWidth; y += stripeSpacing) {
            stripes.moveTo(left - stripeWidth, y + stripeWidth);
            stripes.lineTo(right + stripeWidth, y - rise - stripeWidth);
        }
        paint.setColor(STRIPE_COLOR);
        paint.setAlpha(Math.round(54 * opacity));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stripeWidth);
        canvas.drawPath(stripes, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
