package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Match fresh attacks to one written onset per pitch during uninterrupted play. */
final class PerformanceAttempt {
    static final double MATCH_SECONDS = .35;

    private final List<Onset> expected = new ArrayList<>();
    private final Map<Integer, List<Onset>> tracks = new HashMap<>();
    private final Map<Integer, Integer> cursors = new HashMap<>();
    private final double speed;
    final Map<Integer, Double> heldOnsets = new HashMap<>();
    private final double onTimeSeconds;
    private final double firstAttackTime;
    private final List<List<Number>> extra = new ArrayList<>();

    /**
     * Index ordered score notes by pitch, counting identical simultaneous notes once.
     * @param notes expected pitches and onsets at original tempo
     * @param speed score seconds per real second
     * @param onTimeSeconds symmetric tolerance in real seconds, or null for the standard window
     */
    PerformanceAttempt(List<ScoreNote> notes, double speed, Double onTimeSeconds) {
        this.speed = speed;
        this.onTimeSeconds = onTimeSeconds == null ? TimingSummary.ON_TIME_SECONDS : onTimeSeconds;
        firstAttackTime = onTimeSeconds == null ? 0 : -onTimeSeconds * speed;
        for (ScoreNote note : notes) {
            List<Onset> track = tracks.get(note.midi());
            if (track == null) {
                track = new ArrayList<>();
                tracks.put(note.midi(), track);
            }
            if (!track.isEmpty() && track.get(track.size() - 1).time == note.onset()) continue;
            Onset onset = new Onset(note.midi(), note.onset());
            track.add(onset);
            expected.add(onset);
        }
    }

    /**
     * Permit input near the first onset when the selected level allows it.
     * @param position score time in seconds at the original tempo
     * @return whether the clock has reached the leading edge of the timing window
     */
    boolean acceptsInputAt(double position) {
        return position >= firstAttackTime - TimingSummary.TIMING_EPSILON;
    }

    /**
     * Match the closest available onset inside the timing window, excluding the count-in.
     * @param midi fresh MIDI pitch
     * @param position current position in score seconds
     */
    void attack(int midi, double position) {
        heldOnsets.remove(midi);
        if (!acceptsInputAt(position)) return;
        List<Onset> track = tracks.get(midi);
        double window = MATCH_SECONDS * speed;
        if (track != null) {
            int first = cursors.getOrDefault(midi, 0);
            while (first < track.size() && track.get(first).time < position - window) first++;
            int nearest = -1;
            double distance = Double.POSITIVE_INFINITY;
            for (int i = first; i < track.size(); i++) {
                Onset onset = track.get(i);
                if (onset.time > position + window) break;
                double offset = Math.abs(position - onset.time);
                if (offset < distance) {
                    nearest = i;
                    distance = offset;
                }
            }
            if (nearest >= 0) {
                Onset onset = track.get(nearest);
                onset.offset = (position - onset.time) / speed;
                if (Math.abs(onset.offset) <= onTimeSeconds + TimingSummary.TIMING_EPSILON) heldOnsets.put(midi, onset.time);
                cursors.put(midi, nearest + 1);
                return;
            }
            cursors.put(midi, first);
        }
        if (position < 0) return;
        extra.add(Arrays.asList(Math.round(position * 1000), midi));
    }

    /** @return whether the learner played any note, including wrong or badly timed ones */
    boolean hasAttacks() {
        if (!extra.isEmpty()) return true;
        for (Onset onset : expected) {
            if (onset.offset != null) return true;
        }
        return false;
    }

    /** Return the number of written pitches played within the on-time window. */
    int points() {
        int points = 0;
        for (Onset onset : expected) {
            if (onset.offset != null && Math.abs(onset.offset) <= onTimeSeconds + TimingSummary.TIMING_EPSILON) points++;
        }
        return points;
    }

    /** Return the number of written pitches evaluated in the whole attempt. */
    int maximum() {
        return expected.size();
    }

    /**
     * Summarize the attempt and identify up to five issues by time and pitch.
     * @param microphone whether timing and pitch came from approximate audio recognition
     * @param position current score position, or infinity for a completed attempt
     * @return Dutch feedback for the played portion of the attempt
     */
    String report(boolean microphone, double position) {
        return timing(position).report(extra.size(), microphone, new TimingSummary());
    }

    /**
     * Return numeric timing observations for the played portion.
     * @param position score position in seconds, or infinity for a completed attempt
     * @return counts and timing rows
     */
    Map<String, Object> timingSnapshot(double position) {
        return timing(position).snapshot(extra, new TimingSummary());
    }

    /**
     * Classify the written pitches eligible for feedback at the given position.
     * @param position score position in seconds, or infinity for a completed attempt
     * @return timing summary for the played portion
     */
    private TimingSummary timing(double position) {
        TimingSummary summary = new TimingSummary(onTimeSeconds);
        for (Onset onset : expected) {
            if (onset.time > position) continue;
            if (onset.offset == null && onset.time + MATCH_SECONDS * speed >= position) continue;
            summary.add(onset.time, onset.pitch, onset.offset);
        }
        return summary;
    }

    /** Represent one written note and its measured timing error in real seconds. */
    private static final class Onset {
        final int pitch;
        final double time;
        Double offset;

        /**
         * Record an unmatched pitch and score position.
         * @param pitch MIDI pitch
         * @param time onset in original-tempo seconds
         */
        Onset(int pitch, double time) {
            this.pitch = pitch;
            this.time = time;
        }
    }
}
