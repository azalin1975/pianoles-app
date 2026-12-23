package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import nl.pianoles.Translations;

/** Apply course milestones to the same scored timing observations used by the web course. */
final class NativeIntroResult {
    static final int BRONZE_MIN_PERCENT = 50;
    private static final int SECOND_ENTRY_MS = 4000;
    private static final int DUET_BEAT_WINDOW_MS = 200;
    private static final int DUET_HAND_GAP_MS = 200;

    /** The course assessment uses no mutable state. */
    private NativeIntroResult() {}

    /**
     * Decide whether the learner demonstrated the active exercise objective.
     * @param song bundled course score
     * @param points timing credit or guided points
     * @param maximum number of expected pitches
     * @param timing completed timing summary or null for a guided attempt
     * @param direct whether the attacks came from screen keys or MIDI
     * @return whether the lesson objective was met
     */
    static boolean passed(NativeScoreLibrary.Song song, int points, int maximum, Map<String, Object> timing, boolean direct) {
        if (maximum <= 0 || 100L * points < (long) BRONZE_MIN_PERCENT * maximum) return false;
        switch (song.assessment) {
            case "sight":
                // The unassisted reading score is the assessment; guided rehearsal has no timed result.
                return timing != null;
            case "duet":
                return direct && (together(timing, 0) || together(timing, SECOND_ENTRY_MS));
            default:
                return !song.course.has("checks");
        }
    }

    /**
     * Check both written attacks against the downbeat and each other.
     * @param timing completed timed attempt
     * @param onset score time of the joint attack in milliseconds
     * @return whether both notes arrived together and close to the beat
     */
    private static boolean together(Map<String, Object> timing, int onset) {
        List<Integer> pair = offsets(timing, onset);
        return pair.size() == 2 && Math.abs(pair.get(0)) <= DUET_BEAT_WINDOW_MS
                && Math.abs(pair.get(1)) <= DUET_BEAT_WINDOW_MS
                && Math.abs(pair.get(0) - pair.get(1)) <= DUET_HAND_GAP_MS;
    }

    /**
     * Read recorded timing offsets for a score event.
     * @param timing completed timed attempt or null
     * @param onset score time in milliseconds
     * @return offsets in real milliseconds, excluding missed notes
     */
    private static List<Integer> offsets(Map<String, Object> timing, int onset) {
        List<Integer> offsets = new ArrayList<>();
        if (timing == null) return offsets;
        for (Object value : (List<?>) timing.get("attacks")) {
            List<?> row = (List<?>) value;
            if (((Number) row.get(0)).intValue() == onset && row.get(2) instanceof Number) {
                offsets.add(((Number) row.get(2)).intValue());
            }
        }
        return offsets;
    }

    /**
     * Report both joint entries in score order or explain the input needed to verify them.
     * @param timing completed timed attempt observations
     * @param direct whether attacks came from screen keys or MIDI
     * @return localized assessment feedback for the result summary
     */
    static String duetSummary(Map<String, Object> timing, boolean direct) {
        if (!direct) return Translations.text("intro_duet_direct_input");
        boolean first = together(timing, 0);
        boolean second = together(timing, SECOND_ENTRY_MS);
        return Translations.text(first ? "intro_duet_entry_passed" : "intro_duet_entry_retry", 1) + "\n"
                + Translations.text(second ? "intro_duet_entry_passed" : "intro_duet_entry_retry", 2);
    }
}
