package nl.pianoles.nativepreview;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Decode shared score fingering and draw the keyboard's finger badges. */
final class NativeFingering {
    private static final int BACKGROUND = 0xff281638;
    private static final int LEFT_BORDER = 0xffff81bd;
    private static final int RIGHT_BORDER = 0xffd2b5ff;
    private static final int DIGIT = 0xffffd76a;
    private static final String[] DIGITS = {"", "1", "2", "3", "4", "5"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Prepare a dedicated paint so badges do not modify the note or key paints. */
    NativeFingering() {
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * Resolve one marker from the attack-aligned score track.
     * @param track encoded score metadata, possibly empty
     * @param index ordinal of the corresponding onset row
     * @return digit 1–5, key moment A–E, or zero when absent
     */
    static char marker(String track, int index) {
        return index < track.length() ? track.charAt(index) : '0';
    }

    /**
     * Determine whether a marker should be visible at the chosen assistance level.
     * @param mode off, key or all
     * @param marker digit 1–5, key moment A–E, or zero for a rest
     * @return digit 1–5, or zero when no digit should be shown
     */
    static int visible(String mode, char marker) {
        if ("off".equals(mode)) return 0;
        if (marker >= 'A' && marker <= 'E') return marker - 'A' + 1;
        if ("all".equals(mode) && marker >= '1' && marker <= '5') return marker - '0';
        return 0;
    }

    /**
     * Draw the left hand as a square and the right hand as a circle.
     * @param canvas view drawing surface
     * @param x horizontal center in pixels
     * @param y vertical center in pixels
     * @param radius half the badge width in pixels
     * @param leftHand whether the note uses the left hand
     */
    private void drawShape(Canvas canvas, float x, float y, float radius, boolean leftHand) {
        if (leftHand) {
            canvas.drawRect(x - radius, y - radius, x + radius, y + radius, paint);
        } else {
            canvas.drawCircle(x, y, radius, paint);
        }
    }

    /**
     * Draw a centered finger badge on a key or falling note.
     * @param canvas view drawing surface
     * @param finger visible number from 1 to 5
     * @param x horizontal center in pixels
     * @param y vertical center in pixels
     * @param radius half the badge width in pixels
     * @param density pixels per logical unit
     * @param leftHand whether to draw the square, rose-colored left-hand badge
     */
    void draw(Canvas canvas, int finger, float x, float y, float radius, float density, boolean leftHand) {
        if (radius < 3 * density) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BACKGROUND);
        drawShape(canvas, x, y, radius, leftHand);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.min(1.5f * density, radius / 4));
        paint.setColor(leftHand ? LEFT_BORDER : RIGHT_BORDER);
        drawShape(canvas, x, y, radius, leftHand);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(DIGIT);
        paint.setTextSize(radius * 1.48f);
        canvas.drawText(DIGITS[finger], x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
