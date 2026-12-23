package nl.pianoles.nativepreview;

import java.util.Arrays;
import java.util.List;

/** Verify the native input check without a microphone, MIDI service or view clock. */
final class NativeInputCheckProgressCheck {
    private static final double FRAME_SECONDS = 2048 / 48000d;

    /**
     * Verify attack counting and the advice for silent and unclear input.
     * @param args unused command-line arguments
     */
    public static void main(String[] args) {
        checkAttacks();
        checkAdvice();
    }

    /** Count stable pitches once and require a fresh attack for a repetition. */
    private static void checkAttacks() {
        NativeInputCheckProgress check = new NativeInputCheckProgress(false, 0);
        requireMessage(check, 0, "input_check_play_microphone");
        check.hearFrame(60, .1, .04);
        require(check.count() == 0, "One frame must not count as a note");
        check.hearFrame(60, .1, .08);
        check.hearFrame(60, .09, .12);
        require(check.count() == 1, "A held note must count once");
        check.hearFrame(60, .25, .16);
        check.hearFrame(60, .25, .20);
        require(check.count() == 2, "A fresh attack on the same key must count");
        requireMessage(check, .2, "input_check_more");
        check.hearFrame(-1, .001, .24);
        check.hearFrame(64, .1, .28);
        check.hearFrame(64, .1, .32);
        requireNotes(check.notes(), 60, 60, 64);
        requireMessage(check, 60, "input_check_ready_microphone");

        NativeInputCheckProgress midi = new NativeInputCheckProgress(true, 0);
        for (int pitch = 60; pitch < 70; pitch++) midi.addNote(pitch, 1);
        requireNotes(midi.notes(), 62, 63, 64, 65, 66, 67, 68, 69);
        requireMessage(midi, 1, "input_check_ready_midi");
    }

    /** Distinguish a silent input from audible sound without a pitch. */
    private static void checkAdvice() {
        requireMessage(new NativeInputCheckProgress(true, 0), 6, "input_check_silent_midi");
        requireMessage(new NativeInputCheckProgress(false, 0), 5.9, "input_check_play_microphone");
        requireMessage(new NativeInputCheckProgress(false, 0), 6, "input_check_silent_microphone");
        NativeInputCheckProgress noisy = new NativeInputCheckProgress(false, 0);
        for (int frame = 1; frame <= 40; frame++) noisy.hearFrame(-1, .05, frame * FRAME_SECONDS);
        requireMessage(noisy, 6, "input_check_unclear");
        NativeInputCheckProgress stalled = new NativeInputCheckProgress(false, 0);
        stalled.hearFrame(-1, .05, 6);
        requireMessage(stalled, 6, "input_check_silent_microphone");
    }

    /**
     * Compare the visible pitches with the expected sequence.
     * @param actual pitches retained by the check
     * @param expected MIDI pitches in playing order
     */
    private static void requireNotes(List<Integer> actual, Integer... expected) {
        require(actual.equals(Arrays.asList(expected)), "Unexpected notes: " + actual);
    }

    /**
     * Compare the current advice with its expected translation key.
     * @param check active input check
     * @param now time in seconds
     * @param expected shared translation key
     */
    private static void requireMessage(NativeInputCheckProgress check, double now, String expected) {
        require(check.messageKey(now).equals(expected), "Expected " + expected + " but got " + check.messageKey(now));
    }

    /**
     * Stop the fixture when an input check invariant fails.
     * @param condition expected invariant
     * @param message failure description
     */
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
