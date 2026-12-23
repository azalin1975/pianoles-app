package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;

/** Collect bounded timing feedback for the guided and continuous practice reports. */
final class TimingSummary {
    static final double ON_TIME_SECONDS = .1;
    static final double BEGINNER_ON_TIME_SECONDS = .15;
    static final double TIMING_EPSILON = 1e-9;
    private static final int MAX_EXAMPLES = 5;

    private final double onTimeSeconds;
    private int onTime;
    private int early;
    private int late;
    private int missed;
    private final List<String> examples = new ArrayList<>();
    private final List<List<Number>> attacks = new ArrayList<>();

    /** Create an empty report using the standard timing window. */
    TimingSummary() {
        this(null);
    }

    /**
     * Create an empty report using the selected tolerance.
     * @param onTimeSeconds symmetric allowance in real seconds, or null for the standard window
     */
    TimingSummary(Double onTimeSeconds) {
        this.onTimeSeconds = (onTimeSeconds == null ? ON_TIME_SECONDS : onTimeSeconds) + TIMING_EPSILON;
    }

    /**
     * Classify one written pitch against its detected timing.
     * @param time score onset in original-tempo seconds
     * @param pitch written MIDI pitch
     * @param offset attack offset in real seconds, or null if undetected
     */
    void add(double time, int pitch, Double offset) {
        Long offsetMs = null;
        if (offset != null) offsetMs = Math.round(offset * 1000);
        attacks.add(Arrays.asList(Math.round(time * 1000), pitch, offsetMs));
        String issue;
        if (offset == null) {
            missed++;
            issue = Translations.text("timing_missed");
        } else if (offset < -onTimeSeconds) {
            early++;
            issue = Translations.text("timing_early", Math.round(-offset * 1000));
        } else if (offset > onTimeSeconds) {
            late++;
            issue = Translations.text("timing_late", Math.round(offset * 1000));
        } else {
            onTime++;
            return;
        }
        if (examples.size() < MAX_EXAMPLES) {
            examples.add(String.format(Locale.ROOT, "%.1f s: %s %s", time, ScoreNote.pitchLabel(pitch), issue));
        }
    }

    /**
     * Capture numeric timing for local exercise history.
     * @param extraAttacks unmatched attacks as [score milliseconds, MIDI pitch]
     * @param pending observed pitches from an uncommitted target
     * @return counts and timing rows, whose offsets are real milliseconds
     */
    Map<String, Object> snapshot(List<List<Number>> extraAttacks, TimingSummary pending) {
        Map<String, Object> data = new LinkedHashMap<>();
        List<List<Number>> observed = new ArrayList<>(attacks);
        observed.addAll(pending.attacks);
        data.put("onTime", onTime + pending.onTime);
        data.put("early", early + pending.early);
        data.put("late", late + pending.late);
        data.put("missed", missed + pending.missed);
        data.put("assessed", observed.size());
        data.put("extra", extraAttacks.size());
        data.put("extraAttacks", extraAttacks);
        data.put("attacks", observed);
        return data;
    }

    /**
     * Format the common interim or final analysis.
     * @param extra detected attacks without a matching written pitch
     * @param microphone whether the attacks were estimated acoustically
     * @param pending optional snapshot of assessed pitches at the current target
     * @return localized counts and a short list of score locations
     */
    String report(int extra, boolean microphone, TimingSummary pending) {
        int totalOnTime = onTime + pending.onTime;
        int totalEarly = early + pending.early;
        int totalLate = late + pending.late;
        int totalMissed = missed + pending.missed;
        int assessed = totalOnTime + totalEarly + totalLate + totalMissed;
        List<String> details = new ArrayList<>(examples);
        details.addAll(pending.examples);
        String summary = Translations.text("timing_totals", totalOnTime, assessed, totalEarly, totalLate, totalMissed, extra);
        if (!details.isEmpty()) summary += "\n\n" + String.join("\n", details.subList(0, Math.min(MAX_EXAMPLES, details.size())));
        if (microphone) summary += "\n\n" + Translations.text("timing_microphone_note");
        return summary;
    }
}
