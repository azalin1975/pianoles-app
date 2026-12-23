package nl.pianoles.nativepreview;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Verify native microphone pitch recognition using generated mono PCM. */
final class NativePitchCheck {
    private static final int RATE = 48000;

    /**
     * Verify stable melody, silence and the difference between a chord and a missing note.
     * @param args unused command-line arguments
     */
    public static void main(String[] args) {
        float[] a4 = tone(69, -1);
        require(NativePitch.melody(a4, a4.length, RATE) == 69, "A4 was not detected");
        float[] bass = tone(43, -1);
        require(NativePitch.melody(bass, bass.length, RATE) == 43, "Low G was not detected");
        require(NativePitch.melody(new float[8192], 8192, RATE) == -1, "Silence became a pitch");
        Set<Integer> expected = new HashSet<>(Arrays.asList(55, 64));
        require(NativePitch.chord(tone(55, 64), RATE, expected).keySet().equals(expected), "Complete chord not detected");
        require(!NativePitch.chord(tone(55, -1), RATE, expected).containsKey(64), "Missing chord tone detected");
    }

    /**
     * Generate a PCM fixture containing one or two independently sounding pitches.
     * @param first first MIDI pitch
     * @param second second MIDI pitch, or -1 for a single tone
     * @return normalized mono PCM
     */
    private static float[] tone(int first, int second) {
        float[] samples = new float[8192];
        double firstHz = 440 * Math.pow(2, (first - 69) / 12.0);
        double secondHz = 440 * Math.pow(2, (second - 69) / 12.0);
        for (int i = 0; i < samples.length; i++) {
            double time = i / (double) RATE;
            double sample = .2 * Math.sin(2 * Math.PI * firstHz * time);
            if (second >= 0) sample += .15 * Math.sin(2 * Math.PI * secondHz * time);
            samples[i] = (float) sample;
        }
        return samples;
    }

    /**
     * Stop the fixture when a recognition invariant fails.
     * @param condition expected invariant
     * @param message failure description
     */
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
