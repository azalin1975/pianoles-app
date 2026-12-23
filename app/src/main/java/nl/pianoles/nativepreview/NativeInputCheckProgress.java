package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Track what one input check recognizes and decide which advice fits.
 * Times are seconds on any monotonic clock. input-check-progress.js applies the
 * same limits, so change both classes together.
 */
final class NativeInputCheckProgress {
    private static final int NOTES_TO_CONFIRM = 3;
    private static final int VISIBLE_NOTES = 8;
    private static final int STABLE_FRAMES = 2;
    private static final int NO_PITCH = -1;
    private static final double HINT_DELAY_SECONDS = 6;
    private static final double UNCLEAR_SECONDS = 1;
    private static final double MAXIMUM_FRAME_SECONDS = .1;
    private static final double AUDIBLE_RMS = .01;
    private static final double ATTACK_RATIO = 2;

    private final boolean midiInput;
    private final List<Integer> notes = new ArrayList<>();
    private int count;
    private int stablePitch = NO_PITCH;
    private int stableFrames;
    private double previousRms;
    private double lastActivity;
    private double lastFrame;
    private double unclearSeconds;

    /**
     * Begin a check once the input is ready to deliver notes.
     * @param midiInput whether notes arrive through MIDI instead of the microphone
     * @param now current time in seconds
     */
    NativeInputCheckProgress(boolean midiInput, double now) {
        this.midiInput = midiInput;
        lastActivity = now;
        lastFrame = now;
    }

    /**
     * Record one recognized attack and restart the wait for advice.
     * @param pitch recognized MIDI pitch
     * @param now current time in seconds
     */
    void addNote(int pitch, double now) {
        notes.add(pitch);
        if (notes.size() > VISIBLE_NOTES) notes.remove(0);
        count++;
        lastActivity = now;
        unclearSeconds = 0;
    }

    /**
     * Turn microphone frames into attacks. A pitch counts after two matching
     * frames. A held pitch counts again only after a sharp rise in amplitude.
     * @param pitch detected MIDI pitch, or -1 when the frame has no clear pitch
     * @param rms frame amplitude from 0 to 1
     * @param now current time in seconds
     */
    void hearFrame(int pitch, double rms, double now) {
        double elapsed = Math.min(MAXIMUM_FRAME_SECONDS, now - lastFrame);
        boolean attack = previousRms > 0 && rms > previousRms * ATTACK_RATIO;
        lastFrame = now;
        previousRms = rms;
        if (pitch == NO_PITCH && rms >= AUDIBLE_RMS) unclearSeconds += elapsed;
        if (pitch != stablePitch || attack) {
            stablePitch = pitch;
            stableFrames = 0;
        }
        stableFrames++;
        if (stableFrames == STABLE_FRAMES && pitch != NO_PITCH) addNote(pitch, now);
    }

    /** @return number of attacks recognized since the check began */
    int count() {
        return count;
    }

    /** @return the most recent recognized pitches, oldest first */
    List<Integer> notes() {
        return Collections.unmodifiableList(notes);
    }

    /**
     * Choose the translation key for the current instruction or advice.
     * @param now current time in seconds
     * @return shared translation key
     */
    String messageKey(double now) {
        String input = midiInput ? "midi" : "microphone";
        if (count >= NOTES_TO_CONFIRM) return "input_check_ready_" + input;
        if (now - lastActivity >= HINT_DELAY_SECONDS) {
            if (midiInput) return "input_check_silent_midi";
            if (unclearSeconds >= UNCLEAR_SECONDS) return "input_check_unclear";
            return "input_check_silent_microphone";
        }
        if (count > 0) return "input_check_more";
        return "input_check_play_" + input;
    }
}
