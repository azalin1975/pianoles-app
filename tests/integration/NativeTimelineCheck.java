package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/** Exercise the native practice clock without a device or Android dependencies. */
final class NativeTimelineCheck {
    /**
     * Check arrangement fallback, phrase slicing and the fresh-note gate.
     * @param args shared Dutch timing report template
     */
    public static void main(String[] args) {
        Translations.install(Locale.forLanguageTag("nl"), Map.of("timing_totals", args[0]), Map.of(), Map.of());
        checkArrangementFallback();
        checkTimedScore();
        checkHeldFeedback();
        ScoreNote first = new ScoreNote(0, 0.5, 60);
        ScoreNote repeated = new ScoreNote(0.5, 0.5, 60);
        PracticeTimeline timeline = new PracticeTimeline(Arrays.asList(first, repeated));

        require(!timeline.accept(first, Collections.singleton(60)), "Accepted a note before the onset");
        timeline.advance(3, true);
        require(timeline.position() == 0, "Did not wait at the first onset");
        require(!timeline.accept(first, Collections.singleton(62)), "Accepted a wrong pitch");
        require(timeline.accept(first, Collections.singleton(60)), "Correct pitch did not resume practice");
        timeline.advance(3, true);
        require(timeline.position() == 0.5, "Did not wait at the repeated pitch");
        require(!timeline.accept(first, Collections.singleton(60)), "Accepted a stale press for a repeated note");
        require(timeline.accept(repeated, Collections.singleton(60)), "Rejected a fresh press of the repeated note");
        timeline.advance(3, true);
        require(timeline.position() == timeline.end(), "Did not end after the final note");

        ScoreNote bass = new ScoreNote(0.02, 0.5, 55);
        PracticeTimeline chord = new PracticeTimeline(Arrays.asList(first, bass, repeated), 0, 0.03);
        chord.advance(3, true);
        require(!chord.accept(first, Collections.singleton(60)), "Accepted an incomplete chord");
        require(chord.accept(first, new HashSet<>(Arrays.asList(55, 60))), "Rejected a complete chord");
        require(chord.target() == repeated, "Did not advance past every grouped pitch");
        chord.advance(3, true);
        require(!chord.accept(first, Collections.singleton(60)), "Reused a prior chord attack");

        PracticePhrase phrase = new PracticePhrase("Phrase", "Goal", 0.5, 1.0);
        ScoreNote left = new ScoreNote(0.5, 0.75, 55, 80, true);
        ScoreNote right = new ScoreNote(0.75, 0.5, 60);
        ScoreNote outside = new ScoreNote(1.0, 0.5, 62);
        java.util.List<ScoreNote> notes = Arrays.asList(first, left, right, outside);
        java.util.List<ScoreNote> leftStep = phrase.slice(notes, PracticePhrase.Part.LEFT);
        require(leftStep.size() == 1, "Left step kept a note from another hand or phrase");
        require(leftStep.get(0).onset() == 0 && leftStep.get(0).duration() == 0.5, "Phrase did not rebase and clip its note");
        require(phrase.slice(notes, PracticePhrase.Part.BOTH).size() == 2, "Both step lost an in-range note");

        timeline.reset(false);
        timeline.advance(3, false);
        require(timeline.position() == timeline.end(), "Listening waited for a key press");
    }

    /** Verify that only on-time pitches remain lit across a guided gate or a continuous chord. */
    private static void checkHeldFeedback() {
        ScoreNote melody = new ScoreNote(0, .5, 60);
        ScoreNote bass = new ScoreNote(0, .8, 55);
        java.util.List<ScoreNote> notes = Arrays.asList(melody, bass);
        PracticeTimeline clock = new PracticeTimeline(notes);
        PerformanceAttempt timed = new PerformanceAttempt(notes, 1, null);
        clock.advance(PracticeTimeline.LEAD_SECONDS, true);
        clock.scoreAttack(60, .1, 1);
        clock.scoreAttack(55, .11, 1);
        clock.accept(melody, new HashSet<>(Arrays.asList(55, 60)));
        require(clock.heldOnsets.equals(Map.of(60, 0.0)), "Guided feedback differs from timing analysis");
        clock.reset(true);
        require(clock.heldOnsets.isEmpty(), "Restart left a pitch lit");
        require(!timed.hasAttacks(), "An untouched round reported a played note");
        timed.attack(60, .1);
        timed.attack(55, .11);
        require(timed.hasAttacks(), "A played round reported no notes");
        require(timed.heldOnsets.equals(Map.of(60, 0.0)), "Continuous feedback lit a late pitch");
        timed.attack(60, .3);
        require(timed.heldOnsets.isEmpty(), "A repeated extra attack relit the old note");
    }

    /** Verify real-time timing at different tempos and independent credit for each chord pitch. */
    private static void checkTimedScore() {
        for (double speed : new double[] {.25, 2.5}) {
            ScoreNote melody = new ScoreNote(0, .5, 60);
            ScoreNote bass = new ScoreNote(0, .5, 55);
            ScoreNote repeated = new ScoreNote(1, .5, 60);
            PracticeTimeline clock = new PracticeTimeline(Arrays.asList(melody, bass, repeated));
            require(clock.possiblePoints() == 3, "Incorrect maximum for a chord and a repeated pitch");
            clock.advance(1.8 - .16 * speed, true);
            clock.scoreAttack(55, 0, speed);
            clock.scoreAttack(60, .01, speed);
            clock.scoreAttack(60, .02, speed);
            clock.scoreAttack(62, .02, speed);
            clock.advance(.361 * speed, true);
            clock.scoreAttack(55, 0, speed);
            require(clock.accept(melody, new HashSet<>(Arrays.asList(55, 60))), "A late note must still unlock the chord");
            require(clock.points() == 1, "Only one distinct chord pitch arrived on time");
            require(clock.timingReport(false).contains("0 / 2 op tijd · 2 te vroeg · 0 te laat · 0 gemist · 1 extra"),
                    "The interim summary should show both assessed chord pitches and the extra attack");
            java.util.Map<String, Object> timing = clock.timingSnapshot();
            require(timing.get("assessed").equals(2) && timing.get("early").equals(2)
                    && timing.get("extra").equals(1), "Persisted timing counts do not match the report");
            java.util.List<?> attacks = (java.util.List<?>) timing.get("attacks");
            require(attacks.get(0).equals(Arrays.asList(0L, 55, -160L)), "Missing score location or offset");
            java.util.List<?> guidedAttacks = (java.util.List<?>) timing.get("guidedAttacks");
            require(guidedAttacks.size() == 4, "Repeated matching attacks must be recorded separately");
            require(guidedAttacks.get(1).equals(Arrays.asList(0L, 60, -150L))
                    && guidedAttacks.get(2).equals(Arrays.asList(0L, 60, -140L)),
                    "Repeated pitches lost their individual timing offsets");
            clock.advance(1 + .2 * speed, true);
            clock.scoreAttack(60, 0, speed);
            require(clock.accept(repeated, Collections.singleton(60)), "The repeated note did not unlock");
            require(clock.points() == 2, "A fresh repeated note should score at the late boundary");
            clock.reset(true);
            require(clock.points() == 0, "Restart retained the previous attempt's points");
            require(((java.util.List<?>) clock.timingSnapshot().get("guidedAttacks")).isEmpty(),
                    "Restart retained the previous attempt's matching attacks");
        }
    }

    /** Verify that resolving a score never loses the requested arrangement for the next score. */
    private static void checkArrangementFallback() {
        PracticeMode preferred = PracticeMode.TWO_HANDS;
        require(preferred.forScore(false) == PracticeMode.ONE_HAND, "Used two hands without a two-hand track");
        require(preferred.forScore(true) == PracticeMode.TWO_HANDS, "Did not restore two hands for a supported track");
        require(PracticeMode.ALL_NOTES.forScore(false) == PracticeMode.ALL_NOTES, "All notes wrongly required a two-hand track");
    }

    /**
     * Fail the regression test with a description of the unmet invariant.
     * @param condition expected invariant
     * @param message description printed on failure
     */
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
