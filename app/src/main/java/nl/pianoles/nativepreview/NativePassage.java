package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import java.util.ArrayList;
import java.util.List;

/** Hold the bars a learner chose from a catalog piece and whether to repeat them. */
final class NativePassage {
    final int first;
    final int last;
    final boolean repeat;

    /**
     * Store an ordered, inclusive range of bars.
     * @param first zero-based index of the first bar
     * @param last zero-based index of the last bar
     * @param repeat whether to start again automatically at the end
     */
    NativePassage(int first, int last, boolean repeat) {
        this.first = first;
        this.last = last;
        this.repeat = repeat;
    }

    /**
     * List the bars a learner can choose from. All whole-piece arrangements share the same bars.
     * @param score loaded score, with or without notation
     * @return printed bar numbers in score order, empty without notation
     */
    static List<Integer> bars(NativeScoreLibrary.Score score) {
        List<Integer> numbers = new ArrayList<>();
        NativeSheetMusic.Layout layout = score.sheetMusic == null ? null : score.sheetMusic.layout("one");
        if (layout == null) return numbers;
        for (NativeSheetMusic.Measure bar : layout.measures) numbers.add(bar.number);
        return numbers;
    }

    /**
     * Cut these bars out of a piece without changing its hand mode.
     * @param score complete catalog score with notation
     * @param mode active practice arrangement
     * @return playable bars, or null if this hand mode has no notes in them
     */
    Excerpt excerpt(NativeScoreLibrary.Score score, PracticeMode mode) {
        String key = "one";
        if (mode == PracticeMode.TWO_HANDS) key = "two";
        if (mode == PracticeMode.ALL_NOTES) key = "full";
        NativeSheetMusic.Layout notation = score.sheetMusic == null ? null : score.sheetMusic.layout(key);
        if (notation == null || last >= notation.measures.size()) return null;
        int start = score.sheetMusic.barOnset(first);
        int end = notation.measures.get(last).end;
        if (last + 1 < notation.measures.size()) end = score.sheetMusic.barOnset(last + 1);
        NativeScoreLibrary.Score playable = NativeScoreLibrary.rangeExcerpt(score, start / 100.0, end / 100.0);
        List<ScoreNote> targets = playable.targets;
        if (mode == PracticeMode.TWO_HANDS) targets = playable.twoHands;
        if (mode == PracticeMode.ALL_NOTES) targets = playable.listening;
        if (targets.isEmpty()) return null;
        List<NativeSheetMusic.Measure> measures = new ArrayList<>();
        for (NativeSheetMusic.Measure bar : notation.measures.subList(first, last + 1)) {
            measures.add(new NativeSheetMusic.Measure(bar, start));
        }
        return new Excerpt(playable, new NativeSheetMusic.Layout(notation.bass, measures));
    }

    /**
     * Name a range of bars, using the singular form for a single bar.
     * @param first printed number of the first bar
     * @param last printed number of the last bar
     * @return localized label
     */
    static String label(int first, int last) {
        if (first == last) return Translations.text("passage_bar", first);
        return Translations.text("adaptive_bars", first, last);
    }

    /** @return localized label with the printed bar numbers of this passage */
    String label(NativeScoreLibrary.Score score) {
        List<Integer> numbers = bars(score);
        return label(numbers.get(first), numbers.get(last));
    }

    /**
     * Compare this passage with a new choice in the phrase picker.
     * @param other active passage, or null when another part of the piece is open
     * @return whether both choices describe the same exercise
     */
    boolean matches(NativePassage other) {
        return other != null && first == other.first && last == other.last && repeat == other.repeat;
    }

    /** Pair the playable tracks of a passage with the notation of the same bars. */
    static final class Excerpt {
        final NativeScoreLibrary.Score score;
        final NativeSheetMusic.Layout notation;

        /**
         * Store one prepared passage.
         * @param score rebased tracks
         * @param notation rebased bars for the active hand mode
         */
        Excerpt(NativeScoreLibrary.Score score, NativeSheetMusic.Layout notation) {
            this.score = score;
            this.notation = notation;
        }
    }
}
