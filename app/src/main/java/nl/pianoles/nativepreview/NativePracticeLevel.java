package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nl.pianoles.Translations;

/** Infer one demonstrated level from all saved practice, independently of chart filters. */
final class NativePracticeLevel {
    private static final long DAY_MS = 86400000L;
    static final String RULES_ASSET = "practice-level-rules.json";

    /** Prevent construction of the history summarizer. */
    private NativePracticeLevel() {}

    /**
     * Rank catalog evidence with the same packaged thresholds as the web report.
     * Each piece counts once per difficulty and UTC dates are independent of device time zone.
     * @param attempts complete local history, including imported attempts
     * @param songs catalog metadata for interpreting piece identifiers
     * @param rules packaged evidence thresholds and ordered difficulty keys
     * @return localized rows for the global level card
     * @throws JSONException if the bundled thresholds cannot be read
     */
    static List<NativePracticeProgress.Row> rows(JSONArray attempts, List<NativeScoreLibrary.Song> songs, JSONObject rules)
            throws JSONException {
        Map<String, NativeScoreLibrary.Song> catalog = new HashMap<>();
        Map<String, Evidence> evidence = new HashMap<>();
        Limits developing = new Limits(rules.getJSONObject("developing"));
        Limits mastered = new Limits(rules.getJSONObject("mastered"));
        int minimumDays = rules.getInt("minimumDays");
        for (NativeScoreLibrary.Song song : songs) {
            if (!song.introExercise()) catalog.put(song.id, song);
        }
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject row = attempts.optJSONObject(index);
            if (row == null || !"completed".equals(row.optString("status"))) continue;
            NativeScoreLibrary.Song song = catalog.get(row.optString("pieceId"));
            long started = row.optLong("startedAt", -1);
            if (song == null || started < 0 || !qualifies(row, developing)) continue;
            Evidence group = evidence.computeIfAbsent(song.levelKey, ignored -> new Evidence());
            long day = started / DAY_MS;
            group.pieces.add(song.id);
            group.days.add(day);
            String input = row.optString("input");
            String hand = row.optString("handMode");
            boolean wholePerformance = "continuous".equals(row.optString("mode"))
                    && row.has("phraseIndex") && row.isNull("phraseIndex") && !row.optBoolean("adaptive");
            boolean pianoInput = "midi".equals(input) || "microphone".equals(input);
            boolean bothHands = song.twoHands && ("two".equals(hand) || "all".equals(hand));
            if (wholePerformance && pianoInput && bothHands && qualifies(row, mastered)) {
                group.strongPieces.add(song.id);
                group.strongDays.add(day);
            }
        }

        JSONArray levels = rules.getJSONArray("levels");
        String expert = levels.getString(levels.length() - 1);
        String first = null;
        String firstNonExpert = null;
        String practiced = null;
        String practicedNonExpert = null;
        String performed = null;
        int performedPieces = 0;
        for (int index = levels.length() - 1; index >= 0; index--) {
            String level = levels.getString(index);
            Evidence group = evidence.get(level);
            if (group == null) continue;
            if (group.strongPieces.size() >= mastered.pieces && group.strongDays.size() >= minimumDays) {
                performed = level;
                performedPieces = group.strongPieces.size();
                break;
            }
            boolean repeated = group.pieces.size() >= developing.pieces && group.days.size() >= minimumDays;
            if (repeated && practiced == null) practiced = level;
            if (first == null) first = level;
            if (!expert.equals(level)) {
                if (firstNonExpert == null) firstNonExpert = level;
                if (repeated && practicedNonExpert == null) practicedNonExpert = level;
            }
        }

        List<NativePracticeProgress.Row> result = new ArrayList<>();
        result.add(NativePracticeProgress.Row.cardHeading("practice_level_title"));
        String higher = null;
        if (performed != null) {
            result.add(NativePracticeProgress.Row.value(rank(performed)));
            result.add(NativePracticeProgress.Row.message("practice_level_performed", performedPieces));
            higher = practiced;
        } else if (practicedNonExpert != null) {
            result.add(NativePracticeProgress.Row.value(rank(practicedNonExpert)));
            result.add(NativePracticeProgress.Row.message("practice_level_practiced"));
            if (expert.equals(practiced)) higher = expert;
        } else if (expert.equals(practiced) && firstNonExpert != null) {
            addFirstEstimate(result, firstNonExpert);
            higher = expert;
        } else if (firstNonExpert == null) {
            result.add(NativePracticeProgress.Row.value(Translations.text("practice_level_insufficient")));
            String explanation = "practice_level_start";
            if (expert.equals(practiced)) explanation = "practice_level_expert_practice";
            else if (expert.equals(first)) explanation = "practice_level_first_expert";
            result.add(NativePracticeProgress.Row.message(explanation));
        } else {
            addFirstEstimate(result, firstNonExpert);
        }
        if (expert.equals(higher)) {
            result.add(NativePracticeProgress.Row.message("practice_level_expert_practice"));
        } else if (higher != null) {
            result.add(NativePracticeProgress.Row.message("practice_level_higher", Translations.text(higher)));
        }
        result.add(NativePracticeProgress.Row.disclosure(Translations.text("practice_level_help"),
                Translations.text("practice_level_help_text", mastered.pieces, minimumDays)));
        return result;
    }

    /**
     * Resolve the personal title corresponding to a catalog category.
     * @param level catalog translation key
     * @return localized player title
     */
    private static String rank(String level) {
        return Translations.text("practice_player_" + level);
    }

    /**
     * Add the initial title and advice for gathering evidence across pieces and days.
     * @param rows level card to append to
     * @param level catalog category of the initial estimate
     */
    private static void addFirstEstimate(List<NativePracticeProgress.Row> rows, String level) {
        rows.add(NativePracticeProgress.Row.value(Translations.text("practice_level_first", rank(level))));
        rows.add(NativePracticeProgress.Row.message("practice_level_repeat"));
    }

    /**
     * Check coverage, missed notes, timing and extra attacks in a completed run.
     * @param row stored attempt, which may lack assessment data
     * @param limits minimum coverage and tempo, with rates in whole percent
     * @return whether the run qualifies at that stage
     */
    private static boolean qualifies(JSONObject row, Limits limits) {
        double tempo = row.optDouble("tempo");
        JSONObject timing = row.optJSONObject("timing");
        if (!Double.isFinite(tempo) || tempo < limits.tempo || row.optLong("maximum") <= 0 || timing == null) return false;
        long assessed = timing.optLong("assessed", -1);
        long onTime = timing.optLong("onTime", -1);
        long early = timing.optLong("early", -1);
        long late = timing.optLong("late", -1);
        long missed = timing.optLong("missed", -1);
        long extra = timing.optLong("extra", -1);
        if (onTime < 0 || early < 0 || late < 0 || missed < 0 || extra < 0) return false;
        if (assessed < limits.assessed || assessed != (double) onTime + early + late + missed) return false;
        return (assessed - missed) * 100.0 >= assessed * (double) limits.accuracy
                && onTime * 100.0 >= assessed * (double) limits.onTime
                && extra * 100.0 <= assessed * (double) limits.extra;
    }

    /** Track breadth and repeatability for one catalog difficulty without counting duplicates. */
    private static final class Evidence {
        final Set<String> pieces = new HashSet<>();
        final Set<Long> days = new HashSet<>();
        final Set<String> strongPieces = new HashSet<>();
        final Set<Long> strongDays = new HashSet<>();
    }

    /** Store the packaged qualifying thresholds for one stage of each catalog difficulty. */
    private static final class Limits {
        final int pieces;
        final int assessed;
        final double tempo;
        final int accuracy;
        final int onTime;
        final int extra;

        /**
         * Read the shared limits without introducing platform-specific defaults.
         * @param data rules for one stage, with rates represented as whole percentages
         * @throws JSONException if a required rule is missing or invalid
         */
        Limits(JSONObject data) throws JSONException {
            pieces = data.getInt("pieces");
            assessed = data.getInt("assessed");
            tempo = data.getDouble("tempo");
            accuracy = data.getInt("accuracy");
            onTime = data.getInt("onTime");
            extra = data.getInt("extra");
        }
    }
}
