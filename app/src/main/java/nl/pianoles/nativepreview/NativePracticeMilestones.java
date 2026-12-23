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

/** Evaluates practice milestones from the same portable evidence used by the web app. */
final class NativePracticeMilestones {
    /** Use the bundled rules whenever the current practice history is reconciled. */
    private NativePracticeMilestones() {}

    /**
     * Evaluate the practice awards without mutating attempts or saved records.
     * @param attempts completed and aborted local practice attempts
     * @param records portable score keys with points, including older stored records
     * @param groups bundled catalog groups
     * @param badges badge definitions and thresholds shared with the web app
     * @return identifiers justified by the available evidence
     */
    static Set<String> evaluate(JSONArray attempts, JSONArray records, JSONArray groups, JSONArray badges) {
        Set<String> earned = new LinkedHashSet<>();
        Map<String, JSONObject> pieces = new HashMap<>();
        Set<String> scalePieces = new HashSet<>();
        Set<String> scaleScores = new HashSet<>();
        Map<String, JSONObject> rules = new HashMap<>();
        Map<String, List<JSONObject>> passages = new HashMap<>();
        for (int index = 0; index < badges.length(); index++) {
            JSONObject badge = badges.optJSONObject(index);
            rules.put(badge.optString("id"), badge);
        }
        JSONObject first = rules.get("first-piece");
        JSONObject beat = rules.get("steady-beat");
        JSONObject scales = rules.get("three-scales");
        JSONObject passage = rules.get("tricky-passage");
        JSONObject original = rules.get("original-tempo");
        if (first == null || beat == null || scales == null || passage == null || original == null) return earned;
        JSONArray requiredScales = scales.optJSONArray("pieces");
        for (int index = 0; index < requiredScales.length(); index++) {
            scalePieces.add(requiredScales.optString(index));
        }
        for (int index = 0; index < groups.length(); index++) {
            JSONArray songs = groups.optJSONObject(index).optJSONArray("songs");
            for (int indexInGroup = 0; indexInGroup < songs.length(); indexInGroup++) {
                JSONObject song = songs.optJSONObject(indexInGroup);
                pieces.put(song.optString("id"), song);
            }
        }
        for (int index = 0; index < records.length(); index++) {
            JSONArray record = records.optJSONArray(index);
            JSONArray key = record.optJSONArray(0);
            if (key.length() != 4) continue;
            checkCompleteScore(key.optString(0), record.optLong(1), key.optLong(3),
                    pieces, scalePieces, first, scales, scaleScores, earned);
        }
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject row = attempts.optJSONObject(index);
            long maximum = row.optLong("maximum");
            if (!"completed".equals(row.optString("status")) || maximum <= 0) continue;
            String id = row.optString("pieceId");
            long points = row.optLong("points");
            boolean completeTrack = row.isNull("phraseIndex") && !row.optBoolean("adaptive");
            JSONObject timing = row.optJSONObject("timing");
            if (completeTrack) {
                checkCompleteScore(id, points, maximum, pieces, scalePieces, first, scales, scaleScores, earned);
            }
            if ("continuous".equals(row.optString("mode"))) {
                if (timing != null && maximum >= beat.optInt("minimumNotes")
                        && 100L * timing.optLong("onTime") >= beat.optInt("percent") * maximum) {
                    earned.add(beat.optString("id"));
                }
                if (completeTrack && row.optDouble("tempo") == original.optDouble("tempo") && pieces.containsKey(id)
                        && !scalePieces.contains(id) && 100L * points >= original.optInt("percent") * maximum) {
                    earned.add(original.optString("id"));
                }
            }
            String key = passageKey(row, timing);
            if (key != null) passages.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        if (scaleScores.size() == scalePieces.size()) earned.add(scales.optString("id"));
        for (List<JSONObject> attemptsAtPassage : passages.values()) {
            if (improved(attemptsAtPassage, passage.optInt("window"), passage.optInt("reductionPercent"))) {
                earned.add(passage.optString("id"));
                break;
            }
        }
        earned.addAll(NativeAdditionalPracticeMilestones.evaluate(attempts, records, pieces, scalePieces, rules));
        return earned;
    }

    /**
     * Check awards that need only a score from a complete catalog track.
     * @param id stable catalog track identifier
     * @param points points awarded
     * @param maximum possible points
     * @param pieces valid catalog tracks
     * @param scalePieces identifiers of the six scale arrangements
     * @param first rules for the first-piece award
     * @param scales rules for the scale award
     * @param scaleScores scale arrangements that already met the threshold
     * @param earned earned practice awards being collected
     */
    private static void checkCompleteScore(String id, long points, long maximum, Map<String, JSONObject> pieces,
            Set<String> scalePieces, JSONObject first, JSONObject scales, Set<String> scaleScores, Set<String> earned) {
        if (!pieces.containsKey(id) || maximum <= 0) return;
        if (scalePieces.contains(id)) {
            if (100L * points >= scales.optInt("percent") * maximum) scaleScores.add(id);
        } else if (100L * points >= first.optInt("percent") * maximum) {
            earned.add(first.optString("id"));
        }
    }

    /**
     * Group only attempts with the same fragment, settings and number of possible attacks.
     * Adaptive excerpts need measure positions because they have no catalog phrase index.
     * @param row completed practice attempt
     * @param timing timing evidence, or null when unavailable
     * @return stable group key, or null if fragment or miss count cannot be verified
     */
    private static String passageKey(JSONObject row, JSONObject timing) {
        if (row.isNull("pieceId") || timing == null || !timing.has("missed")) return null;
        long missed = timing.optLong("missed", -1);
        if (missed < 0 || missed > row.optLong("maximum")) return null;
        boolean adaptive = row.optBoolean("adaptive");
        JSONArray measures = row.optJSONArray("measures");
        if (adaptive && (measures == null || measures.length() == 0)) return null;
        if (row.isNull("phraseIndex") && !adaptive) return null;
        return new JSONArray().put(row.opt("pieceId")).put(row.opt("phraseIndex"))
                .put(row.optString("handMode")).put(row.opt("tempo")).put(row.optString("mode"))
                .put(row.optString("input")).put(row.optLong("maximum"))
                .put(adaptive ? measures : JSONObject.NULL).toString();
    }

    /**
     * Compare consecutive groups in practice order, with stable attempt IDs breaking timestamp ties.
     * @param rows mutable list of comparable attempts
     * @param window attempts in each group
     * @param reduction required percentage reduction relative to the earlier group
     * @return whether the learner reduced missed attacks in any pair of consecutive groups
     */
    private static boolean improved(List<JSONObject> rows, int window, int reduction) {
        if (window <= 0 || rows.size() < 2 * window) return false;
        rows.sort(Comparator.comparingLong((JSONObject row) -> row.optLong("startedAt"))
                .thenComparing(row -> row.optString("id")));
        long earlier = 0;
        long later = 0;
        for (int index = 0; index < window; index++) {
            earlier += missed(rows.get(index));
            later += missed(rows.get(index + window));
        }
        int last = rows.size() - 2 * window;
        for (int start = 0; start <= last; start++) {
            if (earlier > 0 && 100L * later <= (100L - reduction) * earlier) return true;
            if (start == last) break;
            long middle = missed(rows.get(start + window));
            earlier += middle - missed(rows.get(start));
            later += missed(rows.get(start + 2 * window)) - middle;
        }
        return false;
    }

    /**
     * Read comparable misses from an attempt already validated by the grouping step.
     * @param row attempt with timing evidence
     * @return number of missed target attacks
     */
    private static long missed(JSONObject row) {
        return row.optJSONObject("timing").optLong("missed");
    }
}
