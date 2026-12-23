package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.List;

/** Follow catalog beat timing across tempo changes, excerpts and guided pauses. */
final class NativeMetronome {
    private static final double HALF_CENTISECOND = .005000001;
    private static final int QUARTER_UNITS = 8;
    private static final double STALE_BEAT_SECONDS = .085;

    private final List<ScoreBeat> beats = new ArrayList<>();
    private int next;
    private double lastLeadInBeat;

    /**
     * Load the beats for the active arrangement. Measure times are already
     * relative to the selected excerpt, including any partially visible bars.
     * @param notation selected catalog layout or null when no beat timing exists
     */
    void load(NativeSheetMusic.Layout notation) {
        beats.clear();
        rewind();
        if (notation == null) return;
        for (int index = 0; index < notation.measures.size(); index++) {
            NativeSheetMusic.Measure bar = notation.measures.get(index);
            int numeratorUnits = QUARTER_UNITS * 4;
            if (bar.marks != null && bar.marks.optBoolean("silentTransition")) continue;
            if (bar.denominator <= 0 || numeratorUnits % bar.denominator != 0) continue;
            int stride = numeratorUnits / bar.denominator;
            boolean pickup = index == 0 && bar.number == 1 && bar.units < bar.numerator * stride;
            if (bar.denominator == 8 && bar.numerator >= 6 && bar.numerator % 3 == 0) stride *= 3;
            int first = pickup ? bar.units % stride : 0;
            int beatsInBar = (int) Math.ceil(bar.numerator * (double) numeratorUnits / bar.denominator / stride);
            int number = pickup ? beatsInBar - (int) Math.ceil((bar.units - first) / (double) stride) + 1 : 1;
            for (int unit = first; unit < bar.units; unit += stride) {
                double time = bar.timeAtUnit(unit) / 100;
                double end = bar.timeAtUnit(Math.min(unit + stride, bar.units)) / 100;
                if (time >= 0) beats.add(new ScoreBeat(time, end, number, beatsInBar, unit == 0 && !pickup));
                number++;
            }
        }
    }

    /**
     * Move a click onto a guided target rounded down by at most half a
     * centisecond. Holding the target must not defer that click until release.
     * @param notes ordered practice targets in score seconds
     */
    void alignGuidedTargets(List<ScoreNote> notes) {
        int index = 0;
        for (int i = 0; i < beats.size(); i++) {
            ScoreBeat beat = beats.get(i);
            while (index < notes.size() && notes.get(index).onset() < beat.time - HALF_CENTISECOND) index++;
            if (index == notes.size()) break;
            double target = notes.get(index).onset();
            if (target < beat.time) {
                beats.set(i, new ScoreBeat(target, beat.end, beat.number, beat.count, beat.accent));
            }
        }
    }

    /** Return the first measure's beat count, or zero when no timing exists. */
    int initialBeatCount() {
        return beats.isEmpty() ? 0 : beats.get(0).count;
    }

    /**
     * Find the current beat without changing which clicks have played.
     * @param position score seconds at original tempo
     * @return the active beat, or null outside the written score
     */
    ScoreBeat beatAt(double position) {
        int low = 0;
        int high = beats.size();
        while (low < high) {
            int index = (low + high) / 2;
            if (beats.get(index).time <= position) low = index + 1;
            else high = index;
        }
        if (low == 0) return null;
        ScoreBeat beat = beats.get(low - 1);
        return position < beat.end ? beat : null;
    }

    /**
     * Align the start of the countdown to the last downbeat providing enough preparation.
     * @param minimum minimum countdown duration in wall-clock seconds
     * @param position score position immediately after the countdown
     * @param speed playback tempo multiplier
     * @return countdown duration in wall-clock seconds
     */
    double pulseCountIn(double minimum, double position, double speed) {
        if (beats.isEmpty()) return minimum;
        ScoreBeat first = beats.get(0);
        double interval = first.end - first.time;
        if (interval <= 0) return minimum;
        double downbeat = first.time - (first.number - 1) * interval;
        double measure = first.count * interval;
        double measures = Math.ceil((downbeat - position + minimum * speed) / measure - 1e-9);
        return (position - downbeat + measures * measure) / speed;
    }

    /**
     * Start the roll lead-in on a downbeat while leaving the first note in phase.
     * @param minimum minimum lead-in in score seconds
     * @return initial score position before the first note
     */
    double leadInStart(double minimum) {
        return -pulseCountIn(minimum, 0, 1);
    }

    /**
     * Extend the opening beat grid backward through the countdown and lead-in.
     * The first written beat anchors the phase even when the score begins with a pickup.
     * @param position score seconds, including positions before the start of the piece
     * @return the written beat or a synthetic beat before the opening, when available
     */
    ScoreBeat pulseBeatAt(double position) {
        if (beats.isEmpty()) return null;
        ScoreBeat first = beats.get(0);
        if (position >= first.time) return beatAt(position);
        double interval = first.end - first.time;
        if (interval <= 0) return null;
        int steps = (int) Math.floor((position - first.time) / interval + 1e-9);
        double time = first.time + steps * interval;
        int index = Math.floorMod(first.number - 1 + steps, first.count);
        return new ScoreBeat(time, time + interval, index + 1, first.count, index == 0);
    }

    /**
     * Snapshot the written beats and prepend preparation clicks for the audio worker.
     * @param start first score second to render, possibly before the opening
     * @return independent ordered list safe across subsequent lesson changes
     */
    List<ScoreBeat> from(double start) {
        List<ScoreBeat> result = new ArrayList<>();
        if (beats.isEmpty()) return result;
        ScoreBeat first = beats.get(0);
        ScoreBeat lead = pulseBeatAt(start);
        while (lead != null && lead.time < first.time - 1e-9) {
            if (lead.time >= start - 1e-9) result.add(lead);
            if (lead.end <= lead.time || lead.end >= first.time - 1e-9) break;
            lead = pulseBeatAt(lead.end);
        }
        for (ScoreBeat beat : beats) {
            if (beat.time >= start - 1e-9) result.add(beat);
        }
        return result;
    }

    /** Rewind the click cursor when starting a new attempt or listening pass. */
    void rewind() {
        next = 0;
        lastLeadInBeat = Double.NEGATIVE_INFINITY;
    }

    /**
     * Play the newest reached countdown, lead-in or written beat, dropping expired clicks if a frame was late.
     * Advance the cursor while muted so unmuting never plays a skipped beat.
     * @param position score seconds at original tempo, including the lead-in
     * @param speed tempo multiplier
     * @param gain click volume from zero to one
     * @param audio lesson sound engine
     */
    void advance(double position, double speed, float gain, PreviewAudio audio) {
        ScoreBeat beat = null;
        if (!beats.isEmpty() && position < beats.get(0).time) {
            ScoreBeat leadIn = pulseBeatAt(position);
            if (leadIn != null && leadIn.time > lastLeadInBeat) {
                lastLeadInBeat = leadIn.time;
                beat = leadIn;
            }
        }
        while (next < beats.size() && beats.get(next).time <= position) {
            beat = beats.get(next);
            next++;
        }
        if (gain > 0 && beat != null && (position - beat.time) / speed <= STALE_BEAT_SECONDS) {
            audio.click(beat.accent, gain);
        }
    }
}
