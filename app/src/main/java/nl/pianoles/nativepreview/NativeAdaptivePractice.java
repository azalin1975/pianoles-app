package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Derive a focused transition from comparable local performances. */
final class NativeAdaptivePractice {
    private static final long LOOKBACK_MS = 21 * 86400000L;
    private static final int SAMPLE_SIZE = 3;
    private static final int ON_TIME_MS = 100;

    /** Keep the analysis stateless. */
    private NativeAdaptivePractice() {}

    /**
     * Find a repeated error during the first two attacks of a supported measure entrance.
     * @param rows chronological comparable attempts of a catalog piece
     * @param now current epoch time in milliseconds
     * @param review previously selected transition to retain after a retest, or null
     * @return the strongest observed transition, or null until there is repeated evidence
     * @throws JSONException if committed data cannot be read
     */
    static Plan analyze(List<JSONObject> rows, long now, Plan review) throws JSONException {
        JSONObject source = rows.get(rows.size() - 1);
        int originalSpeed = speedIndex(source.getDouble("tempo"));
        String hands = source.getString("handMode");
        if (source.optBoolean("adaptive") || !source.isNull("phraseIndex") || originalSpeed < 0
                || !("one".equals(hands) || "two".equals(hands) || "all".equals(hands))) return null;
        List<JSONArray> sample = new ArrayList<>();
        for (int i = rows.size() - 1; i >= 0 && sample.size() < 2 * SAMPLE_SIZE; i--) {
            JSONObject row = rows.get(i);
            long timestamp = row.getLong("updatedAt");
            if (timestamp <= now - LOOKBACK_MS || timestamp > now) continue;
            JSONArray attacks = row.getJSONObject("timing").getJSONArray("attacks");
            if (attacks.length() > 0) sample.add(0, attacks);
        }
        if (sample.size() < 2) return null;
        int split = sample.size() < 4 ? 0 : sample.size() / 2;
        JSONArray measures = source.getJSONArray("measures");
        Plan best = null;
        for (int i = 1; i < measures.length(); i++) {
            JSONArray lead = measures.getJSONArray(i - 1);
            JSONArray target = measures.getJSONArray(i);
            if (review != null && target.getLong(0) != review.target) continue;
            long start = target.getLong(1);
            long end = target.getLong(2);
            if (lead.getLong(2) != start || lead.getLong(0) + 1 != target.getLong(0)
                    || lead.getLong(1) >= lead.getLong(2) || start >= end) continue;
            Counts before = summarize(sample.subList(0, split), start, end);
            Counts current = summarize(sample.subList(split, sample.size()), start, end);
            int repeated = Math.max(before.affected, current.affected);
            if ((review == null && repeated < 2) || current.attempts == 0 || !better(before, current, best)) continue;
            Counts last = summarize(sample.subList(sample.size() - 1, sample.size()), start, end);
            best = new Plan(source, lead, target, originalSpeed, before, current, last);
        }
        return best;
    }

    /** Prefer a current repeated problem, then more affected runs, then more errors. */
    private static boolean better(Counts before, Counts current, Plan best) {
        if (best == null) return true;
        boolean recurring = current.affected >= 2;
        boolean bestRecurring = best.current.affected >= 2;
        if (recurring != bestRecurring) return recurring;
        int repeated = Math.max(before.affected, current.affected);
        int bestRepeated = Math.max(best.before.affected, best.current.affected);
        if (repeated != bestRepeated) return repeated > bestRepeated;
        return before.errors + current.errors > best.before.errors + best.current.errors;
    }

    /**
     * Count assessed attacks on the two earliest distinct written onsets in a bar.
     * @param rows recorded timing events for each run
     * @param start inclusive measure start in score milliseconds
     * @param end exclusive measure end in score milliseconds
     * @return aggregated note counts and affected runs
     * @throws JSONException if an attack is malformed
     */
    private static Counts summarize(List<JSONArray> rows, long start, long end) throws JSONException {
        Counts counts = new Counts();
        for (JSONArray attacks : rows) {
            long first = Long.MAX_VALUE;
            long second = Long.MAX_VALUE;
            // Imported rows need not arrive in onset order. Find the two distinct minima first.
            for (int i = 0; i < attacks.length(); i++) {
                long time = attacks.getJSONArray(i).getLong(0);
                if (time < start || time >= end || time == first) continue;
                if (time < first) {
                    second = first;
                    first = time;
                } else if (time < second) second = time;
            }
            if (first == Long.MAX_VALUE) continue;
            int errors = 0;
            for (int i = 0; i < attacks.length(); i++) {
                JSONArray attack = attacks.getJSONArray(i);
                long time = attack.getLong(0);
                if (time != first && time != second) continue;
                counts.assessed++;
                if (attack.isNull(2) || Math.abs(attack.getDouble(2)) > ON_TIME_MS) errors++;
            }
            counts.attempts++;
            if (errors > 0) counts.affected++;
            counts.errors += errors;
        }
        return counts;
    }

    /** @return an index into the built-in speed controls, or -1 for an unsupported value */
    private static int speedIndex(double speed) {
        for (int i = 0; i < NativePreferences.SPEEDS.length; i++) {
            if (NativePreferences.SPEEDS[i] == speed) return i;
        }
        return -1;
    }

    /** Totals for one time window of comparable entries to a measure. */
    static final class Counts {
        int attempts;
        int affected;
        int assessed;
        int errors;
    }

    /** Carry the recommendation, original arrangement and matching timing samples to the UI. */
    static final class Plan {
        final String piece;
        final PracticeMode mode;
        final String input;
        final boolean continuous;
        final int lead;
        final int target;
        final long start;
        final long end;
        final int speedIndex;
        final JSONArray measures;
        final long maximum;
        final Counts before;
        final Counts current;
        final Counts last;

        /**
         * Prepare the two-bar range and the source settings to restore for a retest.
         * @param source original comparable completed attempt
         * @param lead previous measure's number and timing
         * @param target destination measure's number and timing
         * @param speedIndex original built-in tempo index
         * @param before earlier observed attempts
         * @param current latest observed attempts
         * @param last latest individual attempt
         * @throws JSONException if the source cannot be read
         */
        Plan(JSONObject source, JSONArray lead, JSONArray target, int speedIndex,
             Counts before, Counts current, Counts last) throws JSONException {
            this.piece = source.getString("pieceId");
            String hands = source.getString("handMode");
            PracticeMode arrangement = PracticeMode.ONE_HAND;
            if ("two".equals(hands)) arrangement = PracticeMode.TWO_HANDS;
            if ("all".equals(hands)) arrangement = PracticeMode.ALL_NOTES;
            this.mode = arrangement;
            this.input = source.getString("input");
            this.continuous = "continuous".equals(source.getString("mode"));
            this.lead = lead.getInt(0);
            this.target = target.getInt(0);
            this.start = lead.getLong(1);
            this.end = target.getLong(2);
            this.measures = source.getJSONArray("measures");
            this.maximum = source.getLong("maximum");
            this.speedIndex = speedIndex;
            this.before = before;
            this.current = current;
            this.last = last;
        }

        /**
         * Validate that a score series is the original variant selected for retesting.
         * @param row representative completed attempt
         * @return true if score identity, settings and measure geometry all agree
         */
        boolean matches(JSONObject row) {
            String hands = "one";
            if (mode == PracticeMode.TWO_HANDS) hands = "two";
            if (mode == PracticeMode.ALL_NOTES) hands = "all";
            JSONArray layout = row.optJSONArray("measures");
            return piece.equals(row.optString("pieceId")) && hands.equals(row.optString("handMode"))
                    && row.isNull("phraseIndex") && !row.optBoolean("adaptive")
                    && NativePreferences.SPEEDS[speedIndex] == row.optDouble("tempo")
                    && input.equals(row.optString("input"))
                    && (continuous ? "continuous" : "guided").equals(row.optString("mode"))
                    && maximum == row.optLong("maximum") && layout != null
                    && measures.toString().equals(layout.toString());
        }

        /** @return localized original-tempo label */
        String originalTempo() {
            return NativePreferences.SPEED_PERCENT_LABELS[speedIndex];
        }
    }

    /** Dispatch a confirmed adaptive lesson selection from either report platform control. */
    interface Launcher {
        /**
         * Open the original practice settings with an optional focused range.
         * @param plan original variant and selected transition
         * @param speedIndex tempo option to use for this attempt
         * @param focus whether to open the two bars or the entire piece
         * @return whether the lesson could be prepared
         */
        boolean open(Plan plan, int speedIndex, boolean focus);
    }
}
