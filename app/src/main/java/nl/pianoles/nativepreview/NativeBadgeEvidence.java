package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nl.pianoles.Translations;

/** Resolve practice award attribution against the available portable evidence. */
final class NativeBadgeEvidence {
    /** Prevent instantiation because evaluation uses only its supplied evidence. */
    private NativeBadgeEvidence() {}

    /**
     * Resolve an award's piece from unique evidence or the earliest dated qualification.
     * @param attempts portable practice history
     * @param records portable personal records
     * @param groups shared catalog groups
     * @param badges shared milestone rules
     * @return localized titles for awards with identifiable pieces
     */
    static Map<String, String> find(JSONArray attempts, JSONArray records, JSONArray groups, JSONArray badges) {
        Map<String, List<JSONObject>> practice = new HashMap<>();
        Map<String, JSONArray> scores = new HashMap<>();
        Map<String, String> titles = new HashMap<>();
        Map<String, String> evidence = new HashMap<>();
        Set<String> pieces = new HashSet<>();
        Map<String, List<String>> candidates = new HashMap<>();
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject attempt = attempts.optJSONObject(index);
            if (attempt == null || attempt.isNull("pieceId")) continue;
            String id = attempt.optString("pieceId");
            pieces.add(id);
            practice.computeIfAbsent(id, ignored -> new ArrayList<>()).add(attempt);
            if (!attempt.optString("title").isEmpty()) titles.putIfAbsent(id, attempt.optString("title"));
        }
        for (int index = 0; index < records.length(); index++) {
            JSONArray record = records.optJSONArray(index);
            String id = record.optJSONArray(0).optString(0);
            pieces.add(id);
            scores.computeIfAbsent(id, ignored -> new JSONArray()).put(record);
        }
        for (int index = 0; index < groups.length(); index++) {
            JSONArray songs = groups.optJSONObject(index).optJSONArray("songs");
            for (int songIndex = 0; songIndex < songs.length(); songIndex++) {
                JSONObject song = songs.optJSONObject(songIndex);
                titles.put(song.optString("id"), Translations.text(song.optString("title")));
            }
        }
        JSONArray empty = new JSONArray();
        for (String id : pieces) {
            List<JSONObject> attemptsForPiece = practice.getOrDefault(id, java.util.Collections.emptyList());
            List<JSONObject> dated = new ArrayList<>(attemptsForPiece);
            dated.sort(Comparator.comparingLong((JSONObject row) -> row.optLong("startedAt"))
                    .thenComparing(row -> row.optString("id")));
            practice.put(id, dated);
            Set<String> awards = NativePracticeMilestones.evaluate(new JSONArray(dated),
                    scores.getOrDefault(id, empty), groups, badges);
            for (String award : awards) candidates.computeIfAbsent(award, ignored -> new ArrayList<>()).add(id);
        }
        for (Map.Entry<String, List<String>> entry : candidates.entrySet()) {
            List<String> eligible = entry.getValue();
            String piece = eligible.get(0);
            if (eligible.size() > 1) piece = firstPiece(eligible, entry.getKey(), practice, groups, badges);
            if (piece != null) evidence.put(entry.getKey(), titles.get(piece));
        }
        return evidence;
    }

    /**
     * Compare competing pieces when each has dated attempt evidence.
     * @param pieces independently qualifying piece IDs
     * @param award badge to identify
     * @param practice chronologically ordered attempts by piece
     * @param groups shared catalog groups
     * @param badges shared award criteria
     * @return earliest uniquely qualifying piece or null if the order is unknown
     */
    private static String firstPiece(List<String> pieces, String award, Map<String, List<JSONObject>> practice,
                                     JSONArray groups, JSONArray badges) {
        String first = null;
        long earliest = Long.MAX_VALUE;
        for (String piece : pieces) {
            long time = firstQualifyingTime(practice.get(piece), award, groups, badges);
            if (time < 0) return null;
            if (time < earliest) {
                earliest = time;
                first = piece;
            } else if (time == earliest) {
                first = null;
            }
        }
        return first;
    }

    /**
     * Find the earliest prefix in which an award qualifies. Later attempts preserve
     * earlier evidence, so only logarithmically many prefixes need to be evaluated.
     * @param attempts chronological attempts for one piece
     * @param award badge to identify
     * @param groups shared catalog groups
     * @param badges shared award criteria
     * @return qualifying timestamp or minus one for missing or undated evidence
     */
    private static long firstQualifyingTime(List<JSONObject> attempts, String award, JSONArray groups,
                                            JSONArray badges) {
        JSONArray empty = new JSONArray();
        if (!NativePracticeMilestones.evaluate(new JSONArray(attempts), empty, groups, badges).contains(award)) return -1;
        int low = 0;
        int high = attempts.size() - 1;
        while (low < high) {
            int middle = (low + high) / 2;
            JSONArray prefix = new JSONArray(attempts.subList(0, middle + 1));
            if (NativePracticeMilestones.evaluate(prefix, empty, groups, badges).contains(award)) high = middle;
            else low = middle + 1;
        }
        return attempts.get(low).optLong("startedAt", -1);
    }
}
