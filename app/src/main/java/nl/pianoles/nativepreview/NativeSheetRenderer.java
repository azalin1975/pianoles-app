package nl.pianoles.nativepreview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.List;
import java.util.Map;

/** Render native staff notation from the same written layout as the browser. */
final class NativeSheetRenderer {
    private static final int PAPER = 0xfff5f1e8;
    private static final int INK = 0xff282438;
    private static final int CURSOR = 0xbf8b4cc2;
    private static final int[] GOLD_COLORS = {0xbfffb300, 0xa6ffb300, 0x66ffb300, 0x00ffb300};
    private static final int[] GLOW_COLORS = {0xbfaa7add, 0xa6aa7add, 0x66aa7add, 0x00aa7add};
    private static final int TIMED_GLOW_WINDOW = 35;
    private static final float[] GLOW_STOPS = {0, .52f, .76f, 1};
    private static final int[] TREBLE_SHARPS = {8, 5, 9, 6, 3, 7, 4};
    private static final int[] BASS_SHARPS = {6, 3, 7, 4, 1, 5, 2};
    private static final int[] TREBLE_FLATS = {4, 7, 3, 6, 2, 5, 1};
    private static final int[] BASS_FLATS = {2, 5, 1, 4, 0, 3, -1};

    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tie = new Path();
    private Typeface bravura;

    /**
     * Keep the app context and load the built-in music font on first use.
     * @param context host for display density and the packaged font
     */
    NativeSheetRenderer(Context context) { this.context = context; }

    /**
     * Draw the visible passage with a synchronized measure cursor.
     * @param canvas native view surface
     * @param sheet notation for the selected arrangement
     * @param width available width in pixels
     * @param height notation area above the keyboard, in pixels
     * @param position current transport time in seconds
     * @param hints whether pitch names accompany noteheads
     * @param held on-time onsets in seconds by held pitch
     * @param timed whether the glow follows playback time
     * @param showCursor whether transport has started and its position marker should be visible
     * @param leadStart start of the practice lead-in in score seconds
     * @param origin original phrase start in centiseconds
     * @param fingerMode selected fingering visibility
     * @param notes onset-ordered practice notes in local score coordinates
     * @param full whether performance events lack hand assignments
     */
    void draw(Canvas canvas, NativeSheetMusic.Layout sheet, float width, float height,
            double position, boolean hints, Map<Integer, Double> held, boolean timed, boolean showCursor,
            double leadStart, double origin,
            String fingerMode, List<ScoreNote> notes, boolean full) {
        if (bravura == null) bravura = Typeface.createFromAsset(context.getAssets(), "fonts/Bravura.otf");
        if (height < 1 || width < 1) return;
        int columns = Math.max(1, Math.min(4, (int) (width / dp(220))));
        float systemHeight = dp(sheet.bass.length == 2 ? 204 : 119);
        int count = height >= systemHeight * 2 ? 2 : 1;
        float rowHeight = height / count;
        double now = position * 100;
        int current = 0;
        while (current + 1 < sheet.measures.size() && now >= sheet.measures.get(current).end) current++;
        int section = current;
        NativeSheetMusic.Measure signature = sheet.measures.get(current);
        while (section > 0 && signature.sameSignature(sheet.measures.get(section - 1))) section--;
        int start = section + (current - section) / columns * columns;
        double glowing = Double.NaN;
        if (timed && position >= 0) {
            glowing = timedAttack(sheet, current, now + origin);
        }
        paint.setColor(PAPER);
        canvas.drawRect(0, 0, width, height, paint);
        for (int row = 0; row < count; row++) {
            if (start >= sheet.measures.size()) break;
            int bars = 1;
            NativeSheetMusic.Measure first = sheet.measures.get(start);
            while (bars < columns && start + bars < sheet.measures.size()
                    && first.sameSignature(sheet.measures.get(start + bars))) bars++;
            drawSystem(canvas, sheet, start, bars, width, row * rowHeight, rowHeight, now, showCursor ? current : -1,
                    leadStart * 100, hints, glowing, held, origin, fingerMode, notes, full);
            start += bars;
        }
    }

    /**
     * Find the latest written attack at the clock position in nearby bars.
     * @param sheet current notation
     * @param current cursor measure index
     * @param now playback time in original score centiseconds
     * @return attack to highlight, or NaN when the last attack has faded
     */
    private static double timedAttack(NativeSheetMusic.Layout sheet, int current, double now) {
        int latest = -1;
        int end = Math.min(sheet.measures.size() - 1, current + 1);
        for (int index = Math.max(0, current - 1); index <= end; index++) {
            for (NativeSheetMusic.Symbol symbol : sheet.measures.get(index).symbols) {
                int attack = symbol.attack;
                if (attack >= 0 && attack <= now && attack > latest) latest = attack;
            }
        }
        if (latest < 0 || now - latest >= TIMED_GLOW_WINDOW) return Double.NaN;
        return latest;
    }

    /**
     * Draw a responsive line of measures. The next line never moves the cursor.
     * @param canvas native drawing surface
     * @param sheet notation and measure timing
     * @param start first measure on this line
     * @param columns measures per line
     * @param width area width
     * @param top line's upper boundary
     * @param height line height
     * @param now transport centiseconds
     * @param current current bar index, or -1 to omit the cursor
     * @param leadStart start of the practice lead-in in score centiseconds
     * @param hints whether note names are displayed
     * @param attack current target in original centiseconds
     * @param held held practice onsets in seconds
     * @param origin phrase offset in centiseconds
     * @param fingerMode selected fingering visibility
     * @param notes onset-ordered practice notes
     * @param full whether performance events lack hand assignments
     */
    private void drawSystem(Canvas canvas, NativeSheetMusic.Layout sheet, int start, int columns,
            float width, float top, float height, double now, int current, double leadStart, boolean hints, double attack, Map<Integer, Double> held,
            double origin, String fingerMode, List<ScoreNote> notes, boolean full) {
        int count = sheet.bass.length;
        int[][] bounds = staffBounds(sheet, start, columns);
        int unitsHigh = (count - 1) * 4;
        for (int[] range : bounds) unitsHigh += range[1] - range[0];
        float step = Math.min(dp(6), Math.max(1, (height - dp(12)) / unitsHigh));
        float nextTop = top + (height - unitsHigh * step) / 2;
        float[] bases = new float[count];
        for (int staff = 0; staff < count; staff++) {
            int[] range = bounds[staff];
            bases[staff] = nextTop + range[1] * step;
            nextTop += (range[1] - range[0] + 4) * step;
        }
        float margin = dp(12);
        NativeSheetMusic.Measure signature = sheet.measures.get(start);
        int characters = String.valueOf(signature.numerator).length();
        float left = margin + step * (10 + Math.abs(signature.keySignature) * 2.6f + characters * 2);
        float right = width - margin;
        // Reserve the lead-in as a fraction of a measure, using the same opening
        // clock segment as the cursor. This preserves its speed across score time zero.
        double leadMeasures = start == 0 ? Math.max(0, -signature.fraction(leadStart)) : 0;
        float measureWidth = (float) ((right - left) / (columns + leadMeasures));
        float notationLeft = left + (float) leadMeasures * measureWidth;
        if (measureWidth <= 0) return;
        int save = canvas.save();
        canvas.clipRect(0, top, width, top + height);
        for (int staff = 0; staff < count; staff++) {
            drawStaff(canvas, margin, right, bases[staff], step,
                    sheet.bass[staff], signature);
        }
        for (int column = 0; column < columns && start + column < sheet.measures.size(); column++) {
            NativeSheetMusic.Measure measure = sheet.measures.get(start + column);
            float barLeft = notationLeft + column * measureWidth;
            float barRight = barLeft + measureWidth;
            float inset = Math.min(step * 2.5f, measureWidth * .08f);
            float content = measureWidth - 2 * inset;
            float firstBase = bases[0];
            float lastBase = bases[count - 1];
            line(canvas, barRight, firstBase - 8 * step, barRight, lastBase, INK, 1);
            text(canvas, String.valueOf(measure.number), barLeft + dp(2), firstBase - step * 11, dp(10));
            drawMeasureMarks(canvas, measure.marks, barLeft, barRight, firstBase, step, inset);
            for (NativeSheetMusic.Symbol symbol : measure.symbols) {
                float x = barLeft + inset + symbol.offset * content / measure.units;
                float base = bases[symbol.staff];
                float end = Math.min(barRight, x + symbol.duration * content / measure.units);
                boolean due = symbol.attack >= 0 && Math.abs(symbol.attack - attack) <= 3;
                Double onset = held.get(symbol.midi);
                ScoreNote note = null;
                if (symbol.attack >= 0 && symbol.midi >= 0 && (onset != null || !"off".equals(fingerMode))) {
                    note = sheetPracticeNote(notes, (symbol.attack - origin) / 100, symbol.midi,
                            !full && count == 2, symbol.staff == 1);
                }
                boolean gold = note != null && onset != null && Math.abs(onset - note.onset()) <= .030001
                        && now >= note.onset() * 100 && now < (note.onset() + note.duration()) * 100;
                drawSymbol(canvas, symbol, x, base, step, end, hints, due, gold);
                if (symbol.midi >= 0 && measure.marks != null && measure.marks.optBoolean("staccato")) {
                    glyph(canvas, 0xe4a2, x, base - (symbol.pitch + 2.7f) * step, step);
                }
                if (note == null || "off".equals(fingerMode)) continue;
                int finger = NativeFingering.visible(fingerMode, note.finger());
                if (finger == 0) continue;
                float labelOffset = symbol.pitch < 4 || hints ? -2.4f : 3.2f;
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(Math.max(dp(7), step * 1.8f));
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setColor(note.leftHand() ? 0xff8f3157 : 0xff51307d);
                canvas.drawText(String.valueOf(finger), x + step,
                        base + (labelOffset - symbol.pitch) * step, paint);
                paint.setTextAlign(Paint.Align.LEFT);
            }
            if (start + column == current) {
                double fraction = measure.fraction(now);
                float x = barLeft + inset + (float) fraction * content - step;
                line(canvas, x, firstBase - step * 10, x, lastBase + step * 3, CURSOR, dp(4));
            }
        }
        canvas.restoreToCount(save);
    }

    /**
     * Find the practice attack behind a written note using the notation's existing
     * three-centisecond quantization tolerance, with staff disambiguation.
     * @param notes onset-ordered practice track
     * @param time local score seconds
     * @param midi written pitch
     * @param both whether the layout has two distinct hand staves
     * @param left whether this symbol is on the left-hand staff
     * @return matching practice note with its hand and finger marker, or null
     */
    private ScoreNote sheetPracticeNote(List<ScoreNote> notes, double time, int midi, boolean both, boolean left) {
        double tolerance = .030001;
        double distance = tolerance;
        int low = 0;
        int high = notes.size();
        ScoreNote nearest = null;
        while (low < high) {
            int middle = (low + high) / 2;
            if (notes.get(middle).onset() < time - tolerance) low = middle + 1;
            else high = middle;
        }
        for (int index = low; index < notes.size(); index++) {
            ScoreNote note = notes.get(index);
            if (note.onset() > time + tolerance) break;
            double error = Math.abs(note.onset() - time);
            if (note.midi() != midi || (both && note.leftHand() != left) || error >= distance) continue;
            nearest = note;
            distance = error;
        }
        return nearest;
    }

    /**
     * Reserve vertical space for each staff's ledger lines and labels.
     * @param sheet notation layout
     * @param start first visible measure
     * @param columns maximum number of visible measures
     * @return lower and upper staff bounds in diatonic steps
     */
    private static int[][] staffBounds(NativeSheetMusic.Layout sheet, int start, int columns) {
        int[][] bounds = new int[sheet.bass.length][2];
        for (int[] range : bounds) {
            range[0] = -4;
            range[1] = 13;
        }
        int end = Math.min(start + columns, sheet.measures.size());
        for (int measure = start; measure < end; measure++) {
            for (NativeSheetMusic.Symbol symbol : sheet.measures.get(measure).symbols) {
                int[] range = bounds[symbol.staff];
                range[0] = Math.min(range[0], symbol.pitch - 4);
                range[1] = Math.max(range[1], symbol.pitch + 4);
            }
        }
        return bounds;
    }

    /**
     * Draw the staff with its clef, key signature and meter.
     * @param canvas drawing surface
     * @param left staff start
     * @param right staff end
     * @param base bottom line
     * @param step half the line spacing
     * @param bass whether this is a bass clef
     * @param signature first measure with a meter and signed key signature
     */
    private void drawStaff(Canvas canvas, float left, float right, float base, float step,
            boolean bass, NativeSheetMusic.Measure signature) {
        int count = Math.abs(signature.keySignature);
        boolean flat = signature.keySignature < 0;
        int[] positions = bass ? BASS_SHARPS : TREBLE_SHARPS;
        if (flat) positions = bass ? BASS_FLATS : TREBLE_FLATS;
        for (int index = 0; index < 5; index++) {
            float y = base - index * 2 * step;
            line(canvas, left, y, right, y, INK, 1);
        }
        glyph(canvas, bass ? 0xe062 : 0xe050, left + step, base - (bass ? 6 : 2) * step, step);
        for (int index = 0; index < count; index++) {
            glyph(canvas, flat ? 0xe260 : 0xe262, left + (5.5f + index * 2.6f) * step,
                    base - positions[index] * step, step);
        }
        float time = left + (6.3f + count * 2.6f) * step;
        meterNumber(canvas, signature.numerator, time, base - 6 * step, step);
        meterNumber(canvas, signature.denominator, time, base - 2 * step, step);
    }

    /**
     * Paint one or more SMuFL digits for a time signature.
     * @param canvas drawing surface
     * @param value meter numerator or denominator
     * @param x beginning of the number
     * @param y baseline
     * @param step half the staff spacing
     */
    private void meterNumber(Canvas canvas, int value, float x, float y, float step) {
        for (char digit : String.valueOf(value).toCharArray()) {
            glyph(canvas, 0xe080 + digit - '0', x, y, step);
            x += step * 2.3f;
        }
    }

    /**
     * Draw a standard note or rest with any required pitch and rhythm marks.
     * @param canvas drawing surface
     * @param symbol pre-engraved note or rest
     * @param x written onset
     * @param base bottom staff line
     * @param step half the staff spacing
     * @param end tie endpoint
     * @param hints whether to add pitch names
     * @param gold whether the user is holding an on-time note
     * @param due whether the current note should glow
     */
    private void drawSymbol(Canvas canvas, NativeSheetMusic.Symbol symbol, float x,
            float base, float step, float end, boolean hints, boolean due, boolean gold) {
        boolean dotted = symbol.duration % 3 == 0;
        int value = dotted ? symbol.duration * 2 / 3 : symbol.duration;
        float y = base - symbol.pitch * step;
        if (symbol.midi < 0) {
            int rest = 0xe4e3 + 5 - Integer.numberOfTrailingZeros(value);
            glyph(canvas, Math.min(0xe4e8, rest), x, base - 4 * step, step);
        } else {
            if (due || gold) drawNoteGlow(canvas, x + step * 1.2f, y, step, gold);
            drawPitchedSymbol(canvas, symbol, x, base, step, end, value, hints);
        }
        if (dotted) glyph(canvas, 0xe1e7, x + step * 3, y - step * .55f, step);
    }

    /**
     * Draw a pitched symbol, including its ledger lines, accidental, stem and tie.
     * @param canvas drawing surface
     * @param symbol projected pitched note
     * @param x written onset
     * @param base base staff line
     * @param step half the staff spacing
     * @param end tie endpoint
     * @param value undotted duration in eighths of a beat
     * @param hints whether to add a pitch name
     */
    private void drawPitchedSymbol(Canvas canvas, NativeSheetMusic.Symbol symbol, float x,
            float base, float step, float end, int value, boolean hints) {
        float y = base - symbol.pitch * step;
        for (int ledger = -2; ledger >= symbol.pitch; ledger -= 2) {
            line(canvas, x - step * .6f, base - ledger * step, x + step * 2.8f, base - ledger * step, INK, 1);
        }
        for (int ledger = 10; ledger <= symbol.pitch; ledger += 2) {
            line(canvas, x - step * .6f, base - ledger * step, x + step * 2.8f, base - ledger * step, INK, 1);
        }
        if (symbol.accidental != 0) {
            int sign = 0xe261;
            if (symbol.accidental == 1) sign = 0xe262;
            if (symbol.accidental == -1) sign = 0xe260;
            glyph(canvas, sign, x - step * 1.85f, y, step);
        }
        int head = 0xe0a4;
        if (value >= 32) head = 0xe0a2;
        else if (value >= 16) head = 0xe0a3;
        glyph(canvas, head, x, y, step);
        if (value < 32) {
            boolean up = symbol.pitch < 4;
            float stem = x + (up ? 2.15f : .15f) * step;
            float tip = y + (up ? -7 : 7) * step;
            line(canvas, stem, y, stem, tip, INK, 1);
            if (value < 8) {
                int power = 2 - Integer.numberOfTrailingZeros(value);
                glyph(canvas, 0xe240 + 2 * power + (up ? 0 : 1), stem, tip, step);
            }
        }
        if (symbol.tied && end > x + step * 2) {
            tie.reset();
            tie.moveTo(x + step, y + step);
            tie.quadTo((x + end) / 2, y + step * 3, end, y + step);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(INK);
            paint.setStrokeWidth(1);
            canvas.drawPath(tie, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        if (hints) text(canvas, ScoreNote.pitchLabel(symbol.midi), x + step, y + step * 3, Math.max(dp(7), step * 1.8f));
    }

    /**
     * Draw a gold practice or lilac preview halo fading into the paper around a notehead.
     * @param canvas drawing surface
     * @param x notehead center
     * @param y notehead center
     * @param step staff scale in pixels
     * @param gold whether the player is holding this note on time
     */
    private void drawNoteGlow(Canvas canvas, float x, float y, float step, boolean gold) {
        float radius = 3 * step;
        paint.setColor(0xffffffff);
        paint.setShader(new RadialGradient(x, y, radius, gold ? GOLD_COLORS : GLOW_COLORS, GLOW_STOPS, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    /**
     * Paint the requested glyph using the bundled Bravura face.
     * @param canvas drawing surface
     * @param code SMuFL character code
     * @param x glyph origin
     * @param y glyph baseline
     * @param step half staff spacing
     */
    private void glyph(Canvas canvas, int code, float x, float y, float step) {
        paint.setColor(INK);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(bravura);
        paint.setTextSize(step * 8);
        canvas.drawText(String.valueOf((char) code), x, y, paint);
    }

    /**
     * Paint a measure number or pitch hint in the regular interface face.
     * @param canvas drawing surface
     * @param value localized label
     * @param x baseline start
     * @param y text baseline
     * @param size size in pixels
     */
    private void text(Canvas canvas, String value, float x, float y, float size) {
        paint.setColor(0xff625b68);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(size);
        canvas.drawText(value, x, y, paint);
    }

    /**
     * Paint a staff line or cursor.
     * @param canvas drawing surface
     * @param x1 horizontal start
     * @param y1 vertical start
     * @param x2 horizontal end
     * @param y2 vertical end
     * @param color ARGB stroke color
     * @param width stroke width in pixels
     */
    private void line(Canvas canvas, float x1, float y1, float x2, float y2, int color, float width) {
        paint.setColor(color);
        paint.setStrokeWidth(width);
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    /**
     * Convert a density-independent dimension into view pixels.
     * @param amount value in dp
     * @return rounded pixel count
     */
    private int dp(int amount) { return LessonStyle.dp(context, amount); }
    /**
     * Draw authored repeat, ending and expressive marks above or below a beginner bar.
     * @param canvas score drawing surface
     * @param marks optional authored marks for this bar
     * @param left left barline in pixels
     * @param right right barline in pixels
     * @param base bottom staff line in pixels
     * @param step half the staff line spacing in pixels
     * @param inset note margin in pixels
     */
    private void drawMeasureMarks(Canvas canvas, org.json.JSONObject marks, float left, float right,
                                  float base, float step, float inset) {
        if (marks == null) return;
        if (marks.optBoolean("startRepeat")) glyph(canvas, 0xe040, left + step * .2f, base, step);
        if (marks.optBoolean("endRepeat")) glyph(canvas, 0xe041, right - step * 2.3f, base, step);
        int ending = marks.optInt("ending");
        if (ending > 0) {
            float top = base - 10 * step;
            float start = left + inset;
            line(canvas, start, top, right - step, top, INK, 1);
            line(canvas, start, top, start, top + step, INK, 1);
            text(canvas, ending + ".", start + step, top + 1.8f * step, dp(10));
        }
        String dynamic = marks.optString("dynamic");
        if (!dynamic.isEmpty()) glyph(canvas, "p".equals(dynamic) ? 0xe520 : 0xe522,
                left + inset, base + 3 * step, step);
        if (marks.optBoolean("legato")) {
            android.graphics.Path arc = new android.graphics.Path();
            arc.moveTo(left + inset, base - 7 * step);
            arc.quadTo((left + right) / 2, base - 11 * step, right - inset, base - 7 * step);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(INK);
            paint.setStrokeWidth(1.5f);
            canvas.drawPath(arc, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
