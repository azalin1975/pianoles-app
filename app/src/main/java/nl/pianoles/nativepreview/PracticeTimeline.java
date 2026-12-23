package nl.pianoles.nativepreview;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Own score time and the next required attack in the native prototype. */
final class PracticeTimeline {
    static final double LEAD_SECONDS = 1.8;
    static final double EARLY_ATTACK_SECONDS = .150;
    private static final double LATE_ATTACK_SECONDS = .200;

    private final List<ScoreNote> notes;
    private final double end;
    private final double chordWindow;
    final Map<Integer, Double> heldOnsets = new HashMap<>();
    private final Double onTimeSeconds;
    private double position = -LEAD_SECONDS;
    private int index;
    private double waitSeconds;
    private final Set<Integer> onTimePitches = new HashSet<>();
    private int points;
    private TimingSummary timing;
    private final Map<Integer, Double> offsets = new HashMap<>();
    private final List<List<Number>> guidedAttacks = new ArrayList<>();
    private final List<List<Number>> extra = new ArrayList<>();
    private final int possiblePoints;

    /**
     * Create a timeline for ordered onset events at the original tempo.
     * @param notes nonempty, time-ordered melody
     */
    PracticeTimeline(List<ScoreNote> notes) {
        this(notes, 0, 0, null);
    }

    /**
     * Create a timeline for the standard timing rules and a configured chord window.
     * @param notes nonempty, time-ordered events
     * @param duration catalog duration in seconds
     * @param chordWindow maximum onset separation within one chord, in score seconds
     */
    PracticeTimeline(List<ScoreNote> notes, double duration, double chordWindow) {
        this(notes, duration, chordWindow, null);
    }

    /**
     * Create a timeline that includes its recorded duration and any sustained tail.
     * @param notes nonempty, time-ordered events
     * @param duration catalog duration in seconds
     * @param chordWindow maximum onset separation within one chord, in score seconds
     * @param onTimeSeconds symmetric tolerance in real seconds, or null for standard scoring
     */
    PracticeTimeline(List<ScoreNote> notes, double duration, double chordWindow, Double onTimeSeconds) {
        this.notes = notes;
        this.chordWindow = chordWindow;
        this.onTimeSeconds = onTimeSeconds;
        timing = new TimingSummary(onTimeSeconds);
        double scoreEnd = duration;
        for (ScoreNote note : notes) scoreEnd = Math.max(scoreEnd, note.onset() + note.duration());
        end = scoreEnd;
        Set<Integer> chordPitches = new HashSet<>();
        int maximum = 0;
        int first = 0;
        while (first < notes.size()) {
            int limit = chordEnd(first);
            for (int i = first; i < limit; i++) {
                chordPitches.add(notes.get(i).midi());
            }
            maximum += chordPitches.size();
            chordPitches.clear();
            first = limit;
        }
        possiblePoints = maximum;
    }

    /** Return the number of written targets already accepted in guided practice. */
    int completedNotes() { return index; }

    /** Count note onsets up to the original recording's current position. */
    int listeningCount() {
        int low = 0;
        int high = notes.size();
        while (low < high) {
            int middle = (low + high) / 2;
            if (notes.get(middle).onset() <= position) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    /** Return the original-tempo position, including the initial negative lead-in. */
    double position() {
        return position;
    }

    /** Return the event awaiting a fresh attack, or null after the final attack. */
    ScoreNote target() {
        if (index >= notes.size()) return null;
        return notes.get(index);
    }

    /**
     * Advance elapsed time, clamping to the next onset during practice.
     * @param seconds elapsed time in seconds
     * @param practice whether to wait for physical key input
     */
    void advance(double seconds, boolean practice) {
        ScoreNote target = target();
        if (practice && target != null) {
            waitSeconds += Math.max(0, position + seconds - target.onset());
        }
        position = Math.min(end(), position + seconds);
        if (practice && target != null) position = Math.min(position, target.onset());
    }

    /**
     * Advance to the next written onset without requiring accepted notes.
     * @param seconds elapsed score seconds
     * @param nearby distance to either side of the clock for microphone matching
     * @return pitches near the current position at the original tempo
     */
    Set<Integer> advancePerformance(double seconds, double nearby) {
        advance(seconds, false);
        while (index < notes.size() && notes.get(index).onset() <= position) index++;
        Set<Integer> pitches = new HashSet<>();
        int first = index;
        while (first > 0 && notes.get(first - 1).onset() >= position - nearby) first--;
        for (int i = first; i < notes.size() && notes.get(i).onset() <= position + nearby; i++) {
            pitches.add(notes.get(i).midi());
        }
        return pitches;
    }

    /**
     * Place the roll before the first playable onset.
     * @param start score position in seconds, zero or negative
     */
    void startPracticeClock(double start) {
        position = start;
    }

    /**
     * Credit a fresh matching attack once per pitch in the current chord.
     * @param midi attacked pitch
     * @param sinceFrame elapsed real seconds since the last clock update
     * @param speed score seconds per real second
     */
    void scoreAttack(int midi, double sinceFrame, double speed) {
        heldOnsets.remove(midi);
        ScoreNote target = target();
        if (target == null) return;
        if (!targetPitches().contains(midi)) {
            extra.add(Arrays.asList(Math.round((position + sinceFrame * speed) * 1000), midi));
            return;
        }
        double offset = (position + waitSeconds - target.onset()) / speed + sinceFrame;
        double tolerance = onTimeSeconds == null ? TimingSummary.ON_TIME_SECONDS : onTimeSeconds;
        if (Math.abs(offset) <= tolerance + TimingSummary.TIMING_EPSILON) heldOnsets.put(midi, target.onset());
        guidedAttacks.add(Arrays.asList(Math.round(target.onset() * 1000), midi, Math.round(offset * 1000)));
        Double previous = offsets.get(midi);
        if (previous == null || Math.abs(offset) < Math.abs(previous)) offsets.put(midi, offset);
        double early = EARLY_ATTACK_SECONDS;
        double late = LATE_ATTACK_SECONDS;
        if (onTimeSeconds != null) {
            early = onTimeSeconds;
            late = onTimeSeconds;
        }
        if (offset >= -early - TimingSummary.TIMING_EPSILON && offset <= late + TimingSummary.TIMING_EPSILON) {
            onTimePitches.add(midi);
        }
    }

    /** Return the points credited for accepted targets. */
    int points() { return points; }

    /** Return the maximum points for the attempt, counting each chord pitch once. */
    int possiblePoints() { return possiblePoints; }

    /**
     * Read the distinct pitches required at the current onset in ascending order.
     * @return required MIDI pitches, empty after the last event
     */
    Set<Integer> targetPitches() {
        Set<Integer> pitches = new TreeSet<>();
        int limit = chordEnd(index);
        for (int i = index; i < limit; i++) pitches.add(notes.get(i).midi());
        return pitches;
    }

    /** Return the current attack group, including its written finger markers. */
    List<ScoreNote> targetNotes() {
        return notes.subList(index, chordEnd(index));
    }

    /**
     * Advance when every required pitch is held for this specific target.
     * @param attacked first event of the chord observed at key-down
     * @param pitches currently held pitches for that event
     * @return whether practice advanced
     */
    boolean accept(ScoreNote attacked, Set<Integer> pitches) {
        ScoreNote target = target();
        if (target == null || target != attacked || position < target.onset()) return false;
        Set<Integer> expected = targetPitches();
        if (!pitches.containsAll(expected)) return false;
        points += onTimePitches.size();
        for (int pitch : expected) timing.add(target.onset(), pitch, offsets.get(pitch));
        offsets.clear();
        onTimePitches.clear();
        waitSeconds = 0;
        index = chordEnd(index);
        return true;
    }

    /**
     * Summarize assessed notes without counting targets still ahead of the score clock.
     * @param microphone whether the timing depends on acoustic recognition
     * @return formatted timing analysis shared with continuous practice
     */
    String timingReport(boolean microphone) {
        return timing.report(extra.size(), microphone, pendingTiming());
    }

    /**
     * Return timing counts and pitch observations for the played portion,
     * including each matching attack as [target milliseconds, MIDI pitch, offset milliseconds].
     * @return counts and observations in detection order
     */
    Map<String, Object> timingSnapshot() {
        Map<String, Object> snapshot = timing.snapshot(extra, pendingTiming());
        snapshot.put("guidedAttacks", new ArrayList<>(guidedAttacks));
        return snapshot;
    }

    /** Assess observed pitches at the current gate without counting unplayed pitches. */
    private TimingSummary pendingTiming() {
        TimingSummary pending = new TimingSummary(onTimeSeconds);
        ScoreNote current = target();
        if (current != null && current.onset() <= position) {
            for (int pitch : targetPitches()) {
                Double offset = offsets.get(pitch);
                if (offset != null) pending.add(current.onset(), pitch, offset);
            }
        }
        return pending;
    }

    /**
     * Find the exclusive index of the chord anchored at the first pending note.
     * @param first index of the chord's first written note
     * @return exclusive end of the current target's grouped events
     */
    private int chordEnd(int first) {
        if (first >= notes.size()) return first;
        ScoreNote target = notes.get(first);
        int limit = first + 1;
        while (limit < notes.size() && notes.get(limit).onset() - target.onset() <= chordWindow + 1e-9) limit++;
        return limit;
    }

    /**
     * Rewind for guided practice or immediate listening.
     * @param practice whether to show the lead-in
     */
    void reset(boolean practice) {
        position = practice ? -LEAD_SECONDS : 0;
        index = 0;
        waitSeconds = 0;
        onTimePitches.clear();
        points = 0;
        timing = new TimingSummary(onTimeSeconds);
        offsets.clear();
        heldOnsets.clear();
        guidedAttacks.clear();
        extra.clear();
    }

    /**
     * Synchronize uninterrupted listening to an external source clock.
     * @param seconds position in original recording seconds
     */
    void seek(double seconds) {
        position = Math.max(0, Math.min(end, seconds));
    }

    /** Return the end of the final written note in score seconds. */
    double end() {
        return end;
    }
}
