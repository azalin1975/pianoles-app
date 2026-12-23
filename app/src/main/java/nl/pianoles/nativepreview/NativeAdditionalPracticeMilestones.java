package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Evaluates repertoire, hand coordination, accuracy and ordered practice from portable evidence. */
final class NativeAdditionalPracticeMilestones {
    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    /** Keep evaluation local to the supplied evidence. */
    private NativeAdditionalPracticeMilestones() {}

    /**
     * Evaluate the additional practice badges in attempt order.
     * @param attempts completed and abandoned historical attempts
     * @param records portable personal records without timing or chronological evidence
     * @param catalog bundled tracks by stable ID
     * @param scales bundled scale exercise IDs to exclude from repertoire
     * @param rules shared badge definitions and thresholds
     * @return badges supported by the evidence
     */
    static Set<String> evaluate(JSONArray attempts, JSONArray records, Map<String, JSONObject> catalog,
            Set<String> scales, Map<String, JSONObject> rules) {
        Set<String> earned = new LinkedHashSet<>();
        Set<String> repertoire = new HashSet<>();
        Map<String, PieceProgress> progress = new HashMap<>();
        List<JSONObject> ordered = new ArrayList<>();
        JSONObject duo = rules.get("full-duet");
        JSONObject five = rules.get("five-pieces");
        JSONObject replay = rules.get("still-remembered");
        JSONObject linking = rules.get("link-phrases");
        JSONObject clean = rules.get("no-misses");
        if (duo == null || five == null || replay == null || linking == null || clean == null) return earned;

        for (int index = 0; index < records.length(); index++) {
            JSONArray record = records.optJSONArray(index);
            JSONArray key = record.optJSONArray(0);
            String id = key.optString(0);
            JSONObject song = catalog.get(id);
            if (key.length() != 4 || song == null || scales.contains(id)) continue;
            String hand = "2".equals(key.optString(1)) ? "two" : "";
            checkRepertoire(song, hand, record.optLong(1), key.optLong(3), duo, five, earned, repertoire);
        }
        for (int index = 0; index < attempts.length(); index++) ordered.add(attempts.optJSONObject(index));
        ordered.sort(Comparator.comparingLong((JSONObject row) -> row.optLong("startedAt"))
                .thenComparing(row -> row.optString("id")));
        for (JSONObject attempt : ordered) {
            long maximum = attempt.optLong("maximum");
            long points = attempt.optLong("points");
            boolean finished = "completed".equals(attempt.optString("status")) && maximum > 0;
            JSONObject timing = attempt.optJSONObject("timing");
            if (finished && "continuous".equals(attempt.optString("mode")) && maximum >= clean.optInt("minimumNotes")
                    && timing != null && timing.optLong("assessed", -1) == maximum
                    && timing.optLong("missed", -1) == 0 && timing.optLong("extra", -1) == 0) {
                earned.add(clean.optString("id"));
            }
            String id = attempt.optString("pieceId");
            JSONObject song = catalog.get(id);
            if (song == null || scales.contains(id)) continue;
            boolean whole = attempt.isNull("phraseIndex") && !attempt.optBoolean("adaptive");
            String hand = attempt.optString("handMode");
            if (finished && whole) checkRepertoire(song, hand, points, maximum, duo, five, earned, repertoire);
            if (!attempt.has("startedAt")) continue;
            PieceProgress piece = progress.computeIfAbsent(id, ignored -> new PieceProgress());
            long start = attempt.optLong("startedAt");
            long end = Math.max(start, attempt.optLong("updatedAt", start));
            if (piece.lastEnd >= 0 && start - piece.lastEnd >= replay.optInt("minimumDays") * DAY_MS) piece.returning = true;
            piece.lastEnd = Math.max(piece.lastEnd, end);
            if (!finished) continue;

            String replayKey = hand + "/" + attempt.optDouble("tempo");
            boolean silverReplay = whole && 100L * points >= replay.optInt("percent") * maximum;
            Long earlier = piece.remembered.get(replayKey);
            if (piece.returning && silverReplay && earlier != null && earlier <= start) earned.add(replay.optString("id"));
            // Unfinished attempts count as practice, but only the first completed return decides the award.
            piece.returning = false;
            if (silverReplay) piece.remembered.merge(replayKey, end, Math::min);
            if (attempt.optBoolean("adaptive") || 100L * points < linking.optInt("percent") * maximum) continue;
            checkLinkedPhrases(attempt, song, piece, whole, end, earned, linking.optString("id"));
        }
        if (repertoire.size() >= five.optInt("minimumPieces")) earned.add(five.optString("id"));
        return earned;
    }

    /**
     * Evaluate milestones supported by a score on a complete catalog piece.
     * @param song bundled catalog piece
     * @param hand recorded arrangement
     * @param points earned points
     * @param maximum possible points
     * @param duo shared duet badge definition
     * @param five shared repertoire badge definition
     * @param earned collected awards
     * @param repertoire distinct pieces with a qualifying score
     */
    private static void checkRepertoire(JSONObject song, String hand, long points, long maximum, JSONObject duo,
            JSONObject five, Set<String> earned, Set<String> repertoire) {
        if (maximum <= 0) return;
        if (100L * points >= five.optInt("percent") * maximum) repertoire.add(song.optString("id"));
        if (song.optBoolean("twoHands") && "two".equals(hand) && 100L * points >= duo.optInt("percent") * maximum) {
            earned.add(duo.optString("id"));
        }
    }

    /**
     * Check that the selected whole arrangement follows two qualifying adjacent authored phrases.
     * @param attempt completed attempt with at least the qualifying score
     * @param song catalog track with the supported hand arrangements
     * @param piece earlier phrase scores for this track
     * @param whole whether the attempt used the complete arrangement
     * @param end when the current attempt ended, in epoch milliseconds
     * @param earned collected awards
     * @param id phrase-linking badge identifier
     */
    private static void checkLinkedPhrases(JSONObject attempt, JSONObject song, PieceProgress piece, boolean whole,
            long end, Set<String> earned, String id) {
        JSONArray links = song.optJSONArray("phraseLinks");
        if (links == null || links.length() == 0) return;
        String hand = attempt.optString("handMode");
        if (song.optBoolean("twoHands")) {
            if ("both".equals(hand)) hand = "two";
            if ("right".equals(hand) && song.optBoolean("rightMatchesSolo")) hand = "one";
        } else if ("right".equals(hand) || "left".equals(hand) || "both".equals(hand)) {
            hand = "one";
        }
        String key = hand + "/" + attempt.optDouble("tempo");
        if (whole) {
            Map<Integer, Long> earlier = piece.phrases.get(key);
            if (earlier == null) return;
            long start = attempt.optLong("startedAt");
            for (int position = 0; position < links.length(); position++) {
                int index = links.optInt(position);
                Long first = earlier.get(index);
                Long next = earlier.get(index + 1);
                if (first != null && first <= start && next != null && next <= start) {
                    earned.add(id);
                    return;
                }
            }
        } else {
            int index = attempt.optInt("phraseIndex", -1);
            if (index >= 0) piece.phrases.computeIfAbsent(key, ignored -> new HashMap<>()).merge(index, end, Math::min);
        }
    }

    /** Hold the comparison evidence from earlier attempts on one catalog piece. */
    private static final class PieceProgress {
        private long lastEnd = -1;
        private boolean returning;
        private final Map<String, Long> remembered = new HashMap<>();
        private final Map<String, Map<Integer, Long>> phrases = new HashMap<>();

        /** Start without earlier scores, phrase completions or practice dates. */
        private PieceProgress() {}
    }
}
