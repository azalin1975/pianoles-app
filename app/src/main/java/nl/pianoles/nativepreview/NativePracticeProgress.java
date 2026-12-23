package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import nl.pianoles.Translations;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Summarize locally recorded practice and render the report in a native PianoLes dialog. */
final class NativePracticeProgress {
    private static final long WEEK_MS = 7 * 86400000L;
    private static final Map<String, String> HANDS = handLabels();

    /** Keep this report independent of the currently loaded exercise. */
    private NativePracticeProgress() {}

    /** @return translation keys for the stored hand identifiers */
    private static Map<String, String> handLabels() {
        Map<String, String> labels = new HashMap<>();
        labels.put("one", "one_hand_only");
        labels.put("two", "2_hands");
        labels.put("all", "all_notes");
        labels.put("right", "right_hand_melody");
        labels.put("left", "left_hand_bass");
        labels.put("both", "both_hands");
        return labels;
    }

    /**
     * Calculate display rows without touching Android views so storage and analysis can run off the UI thread.
     * @param attempts persisted history records
     * @param records portable personal best entries
     * @param songs localized catalog titles
     * @param now report time in epoch milliseconds
     * @param review optional transition just retested by the learner
     * @param levelRules packaged practice level thresholds
     * @return ordered score series, practice activity and stored records
     * @throws JSONException if stored data cannot be read
     */
    static Report summarize(JSONArray attempts, JSONArray records, List<NativeScoreLibrary.Song> songs, long now,
                            NativeAdaptivePractice.Plan review, JSONObject levelRules)
            throws JSONException {
        Map<String, List<JSONObject>> groups = new HashMap<>();
        Map<String, String> titles = new HashMap<>();
        Set<String> catalogIds = new HashSet<>();
        long active = 0;
        int recent = 0;
        for (int i = 0; i < attempts.length(); i++) {
            JSONObject attempt = attempts.getJSONObject(i);
            long start = attempt.getLong("startedAt");
            if (!attempt.isNull("pieceId")) titles.put(attempt.getString("pieceId"), attempt.getString("title"));
            if (start > now - WEEK_MS && start <= now) {
                recent++;
                active += attempt.getLong("activeMs");
            }
            if (!"completed".equals(attempt.getString("status")) || attempt.getLong("maximum") <= 0) continue;
            String key = seriesKey(attempt);
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(attempt);
        }
        for (NativeScoreLibrary.Song song : songs) {
            String title = song.label;
            if (song.courseNumber > 0) {
                String number = Translations.text("intro_lesson_number", song.courseNumber);
                title = Translations.text("progress_lesson_title", number, title);
            }
            titles.put(song.id, title);
            if (!song.introExercise()) catalogIds.add(song.id);
        }
        List<Row> activity = new ArrayList<>();
        activity.add(Row.cardHeading("progress_activity"));
        activity.add(Row.message("progress_activity_totals", recent, active / 60000, active / 1000 % 60));
        List<Series> series = new ArrayList<>();
        for (Map.Entry<String, List<JSONObject>> group : groups.entrySet()) {
            series.add(buildSeries(group.getKey(), group.getValue(), titles, catalogIds, now, review));
        }
        // Keep the most recent variant first, with deterministic ordering for imported ties.
        series.sort(java.util.Comparator.comparingLong((Series entry) -> entry.latest).reversed()
                .thenComparing(entry -> entry.key));
        List<Row> recordRows = new ArrayList<>();
        addRecords(recordRows, records, titles);
        return new Report(series, activity, recordRows, NativePracticeLevel.rows(attempts, songs, levelRules));
    }

    /**
     * Identify equivalent practice settings, keeping anonymous exercises isolated.
     * @param attempt completed local attempt
     * @return stable serialization for use inside the report
     * @throws JSONException if required attempt settings are missing
     */
    private static String seriesKey(JSONObject attempt) throws JSONException {
        Object anonymous = JSONObject.NULL;
        if (attempt.isNull("pieceId")) anonymous = attempt.getString("id");
        return new JSONArray().put(attempt.get("pieceId")).put(anonymous)
                .put(attempt.getString("handMode")).put(attempt.get("phraseIndex")).put(attempt.getDouble("tempo"))
                .put(attempt.getString("mode")).put(attempt.getString("input")).put(attempt.getLong("maximum"))
                .put(attempt.getJSONArray("measures")).put(attempt.optBoolean("adaptive")).toString();
    }

    /**
     * Prepare chronological points and the matching timing report on the worker.
     * @param key serialization identifying this variant
     * @param attempts completed attempts in this variant
     * @param titles display labels by piece ID
     * @param catalogIds ids that can be loaded as adaptive exercises
     * @param now report time in epoch milliseconds
     * @param review optional historical transition selected for a retest
     * @return a series ready to display
     * @throws JSONException if recorded scores or timing cannot be read
     */
    private static Series buildSeries(String key, List<JSONObject> attempts, Map<String, String> titles, Set<String> catalogIds, long now,
                                      NativeAdaptivePractice.Plan review)
            throws JSONException {
        // Equal completion timestamps can occur after imports and require a stable order.
        attempts.sort(java.util.Comparator.comparingLong((JSONObject row) -> row.optLong("updatedAt"))
                .thenComparing(row -> row.optString("id")));
        JSONObject latest = attempts.get(attempts.size() - 1);
        String mode = "continuous".equals(latest.getString("mode")) ? "play_at_tempo" : "guided_practice";
        String source = latest.getString("input");
        String input = "screen".equals(source) ? "progress_screen" : source;
        String piece = new JSONArray().put(latest.get("pieceId"))
                .put(latest.isNull("pieceId") ? latest.getString("id") : JSONObject.NULL).toString();
        String title = titles.getOrDefault(latest.optString("pieceId"), latest.getString("title"));
        JSONArray measures = latest.getJSONArray("measures");
        String range = "";
        if (latest.optBoolean("adaptive") && measures.length() > 0) {
            range = NativePassage.label(measures.getJSONArray(0).getInt(0),
                    measures.getJSONArray(measures.length() - 1).getInt(0)) + " · ";
        }
        long maximum = latest.getLong("maximum");
        String settings = variant(latest.getString("handMode"), latest.optInt("phraseIndex", -1), latest.getDouble("tempo"))
                + " · " + Translations.text(mode) + " · " + Translations.text(input)
                + " · " + Translations.text("progress_score_scale", maximum);
        List<JSONObject> current = new ArrayList<>();
        List<JSONObject> previous = new ArrayList<>();
        List<Point> points = new ArrayList<>();
        int bestIndex = 0;
        long best = -1;
        for (JSONObject attempt : attempts) {
            long start = attempt.getLong("startedAt");
            if (start > now - WEEK_MS && start <= now) current.add(attempt);
            else if (start > now - 2 * WEEK_MS && start <= now - WEEK_MS) previous.add(attempt);
            long earned = attempt.getLong("points");
            if (earned > best) {
                best = earned;
                bestIndex = points.size();
            }
            points.add(new Point(earned, maximum, attempt.getLong("updatedAt")));
        }

        List<Row> rows = new ArrayList<>();
        rows.add(Row.heading("progress_comparison"));
        if (current.isEmpty()) rows.add(Row.message("progress_no_recent"));
        else addComparison(rows, current, previous);
        NativeAdaptivePractice.Plan plan = null;
        boolean reviewed = review != null && review.matches(latest);
        if (catalogIds.contains(latest.optString("pieceId"))) {
            plan = NativeAdaptivePractice.analyze(attempts, now, reviewed ? review : null);
        }
        return new Series(key, piece, title, range + settings, latest.getLong("updatedAt"), points, bestIndex, rows, plan, reviewed);
    }

    /** Append scores and timing over both weeks of the selected variant. */
    private static void addComparison(List<Row> rows, List<JSONObject> current, List<JSONObject> previous)
            throws JSONException {
        List<Row> periods = new ArrayList<>();
        periods.add(Row.heading("progress_period_recent", current.size()));
        int currentError = addMetrics(periods, current);
        if (previous.isEmpty()) {
            rows.add(Row.message("progress_no_comparison"));
        } else {
            periods.add(Row.heading("progress_period_earlier", previous.size()));
            int earlierError = addMetrics(periods, previous);
            if (currentError >= 0 && earlierError >= 0) {
                int difference = currentError - earlierError;
                String key = "progress_same_errors";
                if (difference < 0) key = "progress_fewer_errors";
                if (difference > 0) key = "progress_more_errors";
                rows.add(new Row(Translations.text(key, Math.abs(difference)), -1, false, true));
            }
        }
        rows.addAll(periods);
        addMeasures(rows, current);
    }

    /** Append weighted period totals and return the timing error percentage, or -1 without observations. */
    private static int addMetrics(List<Row> rows, List<JSONObject> attempts) throws JSONException {
        double points = 0, maximum = 0, assessed = 0, errors = 0;
        long extra = 0;
        for (JSONObject attempt : attempts) {
            JSONObject timing = attempt.getJSONObject("timing");
            points += attempt.getDouble("points");
            maximum += attempt.getDouble("maximum");
            assessed += timing.getDouble("assessed");
            errors += timing.getDouble("early") + timing.getDouble("late") + timing.getDouble("missed");
            extra += timing.getLong("extra");
        }
        int score = (int) Math.round(100 * points / maximum);
        int error = -1;
        rows.add(new Row(Translations.text("progress_score", score), score, false));
        if (assessed > 0) {
            error = (int) Math.round(100 * errors / assessed);
            rows.add(new Row(Translations.text("progress_error", error), error, false));
        }
        rows.add(Row.message("progress_extra", extra));
        return error;
    }

    /** Append up to three measures with an early, late or missed target in at least two attempts. */
    private static void addMeasures(List<Row> rows, List<JSONObject> attempts) throws JSONException {
        Map<Long, Integer> counts = new HashMap<>();
        for (JSONObject attempt : attempts) {
            JSONArray measures = attempt.getJSONArray("measures");
            JSONArray attacks = attempt.getJSONObject("timing").getJSONArray("attacks");
            Set<Long> affected = new HashSet<>();
            for (int i = 0; i < attacks.length(); i++) {
                JSONArray attack = attacks.getJSONArray(i);
                if (!attack.isNull(2) && Math.abs(attack.getDouble(2)) <= 100) continue;
                long position = attack.getLong(0);
                for (int j = 0; j < measures.length(); j++) {
                    JSONArray measure = measures.getJSONArray(j);
                    if (position >= measure.getLong(1) && position < measure.getLong(2)) {
                        affected.add(measure.getLong(0));
                        break;
                    }
                }
            }
            for (Long measure : affected) counts.merge(measure, 1, Integer::sum);
        }
        List<Long> measures = new ArrayList<>(counts.keySet());
        // Require independent repetitions and break ties in score order.
        measures.removeIf(measure -> counts.get(measure) < 2);
        measures.sort((a, b) -> {
            int difference = Integer.compare(counts.get(b), counts.get(a));
            return difference == 0 ? Long.compare(a, b) : difference;
        });
        if (!measures.isEmpty()) rows.add(Row.cardHeading("progress_measures"));
        for (int i = 0; i < Math.min(3, measures.size()); i++) {
            Long measure = measures.get(i);
            rows.add(Row.message("progress_measure_count", measure, counts.get(measure), attempts.size()));
        }
    }

    /** Append portable records that earned a medal, including records that predate attempt history. */
    private static void addRecords(List<Row> rows, JSONArray records, Map<String, String> titles) throws JSONException {
        int first = rows.size();
        for (int i = 0; i < records.length(); i++) {
            JSONArray entry = records.getJSONArray(i);
            JSONArray key = entry.getJSONArray(0);
            String arrangement = key.getString(1);
            String hand = "all";
            int phrase = -1;
            switch (arrangement) {
                case "1": hand = "one"; break;
                case "2": hand = "two"; break;
                case "phrase":
                    hand = key.getString(3);
                    phrase = key.getInt(2);
                    break;
                default: break;
            }
            int points = entry.getInt(1);
            int maximum = key.getInt(key.length() - 1);
            if (maximum <= 0 || 100L * points < NativeIntroResult.BRONZE_MIN_PERCENT * (long) maximum) continue;
            double tempo = key.getDouble(key.length() - 2);
            String label = titles.getOrDefault(key.getString(0), Translations.text("progress_local_piece"));
            rows.add(new Row(label + " · " + variant(hand, phrase, tempo) + "\n"
                    + NativeLessonPreview.scoreLabel(points, maximum), (int) (100L * points / maximum), false));
        }
        if (rows.size() == first) rows.add(Row.message("progress_no_medals"));
    }

    /** @return localized hand selection, optional section number and percentage of original tempo */
    private static String variant(String hand, int phrase, double tempo) {
        String settings = Translations.text(HANDS.getOrDefault(hand, "all_notes")) + " · " + Math.round(100 * tempo) + "%";
        if (phrase >= 0) return Translations.text("progress_phrase", (long) phrase + 1) + " · " + settings;
        return settings;
    }

    /** Replace the loading label with accessible labels and decorative proportional bars. */
    static void render(LinearLayout content, List<Row> rows) {
        Context context = content.getContext();
        content.removeAllViews();
        LinearLayout section = content;
        for (Row row : rows) {
            if (row.heading) section = content;
            if (row.card) {
                section = new LinearLayout(context);
                section.setOrientation(LinearLayout.VERTICAL);
                int padding = LessonStyle.dp(context, 12);
                section.setPadding(padding, padding, padding, padding);
                section.setBackground(LessonStyle.surface(context, LessonStyle.SELECTED, 0, 12));
                LinearLayout.LayoutParams cardSize = new LinearLayout.LayoutParams(-1, -2);
                if (content.getChildCount() != 0) cardSize.topMargin = LessonStyle.dp(context, 8);
                content.addView(section, cardSize);
            }
            if (row.disclosure != null) {
                renderDisclosure(section, row);
                continue;
            }
            TextView label = LessonStyle.label(context, row.label, row.heading || row.value ? 16f : 14.4f,
                    LessonStyle.TEXT, row.heading || row.trend || row.value);
            LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-1, -2);
            if (section.getChildCount() != 0) labelSize.topMargin = LessonStyle.dp(context, row.heading ? 20 : 8);
            if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(row.heading);
            if (row.trend) {
                label.setBackground(LessonStyle.surface(context, LessonStyle.SELECTED, 0, 8));
                int horizontal = LessonStyle.dp(context, 10);
                int vertical = LessonStyle.dp(context, 8);
                label.setPadding(horizontal, vertical, horizontal, vertical);
            }
            section.addView(label, labelSize);
            if (row.percent < 0) continue;
            ProgressBar bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(row.percent);
            bar.setProgressTintList(ColorStateList.valueOf(LessonStyle.PRIMARY));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(LessonStyle.LINE));
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams barSize = new LinearLayout.LayoutParams(-1, LessonStyle.dp(context, 6));
            barSize.topMargin = LessonStyle.dp(context, 4);
            section.addView(bar, barSize);
        }
    }

    /**
     * Add a button and toggle its explanation inside the current report card.
     * @param section card that owns the disclosure
     * @param row localized button label and hidden explanation
     */
    private static void renderDisclosure(LinearLayout section, Row row) {
        Context context = section.getContext();
        Button button = LessonStyle.button(context, row.label, false);
        TextView explanation = LessonStyle.label(context, row.disclosure, 14.4f, LessonStyle.TEXT, false);
        LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(-2, -2);
        LinearLayout.LayoutParams textSize = new LinearLayout.LayoutParams(-1, -2);
        buttonSize.topMargin = LessonStyle.dp(context, 8);
        textSize.topMargin = LessonStyle.dp(context, 8);
        explanation.setVisibility(View.GONE);
        setDisclosureState(button, false);
        button.setOnClickListener(view -> {
            boolean expanded = explanation.getVisibility() == View.GONE;
            explanation.setVisibility(expanded ? View.VISIBLE : View.GONE);
            setDisclosureState(button, expanded);
        });
        section.addView(button, buttonSize);
        section.addView(explanation, textSize);
    }

    /**
     * Report whether the explanation is visible to accessibility services.
     * @param button disclosure button
     * @param expanded whether the explanation is currently visible
     */
    private static void setDisclosureState(Button button, boolean expanded) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            String key = expanded ? "practice_level_help_expanded" : "practice_level_help_collapsed";
            button.setStateDescription(Translations.text(key));
        }
    }

    /** Group the shared rows and all exercise variants in a single storage snapshot. */
    static final class Report {
        final List<Series> series;
        final List<Row> activity;
        final List<Row> records;
        final List<Row> level;

        /**
         * Store the report, including the independent app-wide level card.
         * @param series comparable score variants
         * @param activity overall practice activity
         * @param records personal records
         * @param level estimated level and its evidence
         */
        Report(List<Series> series, List<Row> activity, List<Row> records, List<Row> level) {
            this.series = series;
            this.activity = activity;
            this.records = records;
            this.level = level;
        }
    }

    /** Carry the visible labels, points, record marker and corresponding timing analysis. */
    static final class Series {
        final String key;
        final String piece;
        final String title;
        final String settings;
        final long latest;
        final List<Point> points;
        final int bestIndex;
        final List<Row> comparison;
        final NativeAdaptivePractice.Plan plan;
        final boolean reviewed;

        /** Store the prepared variant in chart order, with the first best point marked. */
        Series(String key, String piece, String title, String settings, long latest, List<Point> points, int bestIndex,
               List<Row> comparison, NativeAdaptivePractice.Plan plan, boolean reviewed) {
            this.key = key;
            this.piece = piece;
            this.title = title;
            this.settings = settings;
            this.latest = latest;
            this.points = points;
            this.bestIndex = bestIndex;
            this.comparison = comparison;
            this.plan = plan;
            this.reviewed = reviewed;
        }
    }

    /** Store a plotted score and the exact values behind it. */
    static final class Point {
        final float fraction;
        final String score;
        final long date;

        /** Convert earned and available points to a graph fraction and display text. */
        Point(long earned, long maximum, long date) {
            this.fraction = (float) ((double) earned / maximum);
            this.score = earned + "/" + maximum + " (" + (int) (100.0 * earned / maximum) + "%)";
            this.date = date;
        }
    }

    /** Describe a text row, section heading or labeled percentage bar. */
    static final class Row {
        final String label;
        final int percent;
        final boolean heading;
        final boolean trend;
        final boolean card;
        final boolean value;
        final String disclosure;

        /** Store localized text and a percentage from 0 to 100, or -1 for text alone. */
        Row(String label, int percent, boolean heading) {
            this(label, percent, heading, false);
        }

        /** Store the label, optional percentage and its heading or highlighted styling. */
        Row(String label, int percent, boolean heading, boolean trend) {
            this(label, percent, heading, trend, false);
        }

        /** Store presentation flags for text, a bar, or the start of a highlighted section. */
        private Row(String label, int percent, boolean heading, boolean trend, boolean card) {
            this(label, percent, heading, trend, card, false, null);
        }

        /** Store the localized row, styling flags, and optional collapsible description. */
        private Row(String label, int percent, boolean heading, boolean trend, boolean card,
                    boolean value, String disclosure) {
            this.label = label;
            this.percent = percent;
            this.heading = heading;
            this.trend = trend;
            this.card = card;
            this.value = value;
            this.disclosure = disclosure;
        }

        /**
         * @param label prominent localized value
         * @return a bold value without a heading role
         */
        static Row value(String label) {
            return new Row(label, -1, false, false, false, true, null);
        }

        /**
         * @param label localized disclosure button name
         * @param description localized text shown when expanded
         * @return a row with an initially collapsed explanation
         */
        static Row disclosure(String label, String description) {
            return new Row(label, -1, false, false, false, false, description);
        }

        /** @return a localized plain text row */
        static Row message(String key, Object... values) {
            return new Row(Translations.text(key, values), -1, false);
        }

        /** @return a localized heading that starts a highlighted card */
        static Row cardHeading(String key) {
            return new Row(Translations.text(key), -1, true, false, true);
        }

        /** @return a localized section heading */
        static Row heading(String key, Object... values) {
            return new Row(Translations.text(key, values), -1, true);
        }
    }
}
