package nl.pianoles.nativepreview;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Mix catalog voices and metronome clicks on one absolute PCM frame grid. */
final class ScoreMixer {
    static final int RATE = 44100;
    static final int BLOCK = 441;
    private static final int PERIOD = 4096;
    private static final float[] WAVE = new float[PERIOD];
    private static final float[] ENVELOPE = new float[RATE];
    private static final float[] TICK = click(1100);
    private static final float[] ACCENT = click(1600);
    private static final double[] STEP = new double[128];

    static {
        for (int i = 0; i < PERIOD; i++) {
            double phase = i * 2 * Math.PI / PERIOD;
            WAVE[i] = (float) (Math.sin(phase) + .23 * Math.sin(2 * phase) + .08 * Math.sin(3 * phase));
        }
        for (int i = 0; i < RATE; i++) {
            double time = i / (double) RATE;
            ENVELOPE[i] = (float) (.13 + .87 * Math.min(1, time / .008) * Math.exp(-4.5 * time)
                    * Math.min(1, (1 - time) / .05));
        }
        for (int i = 0; i < STEP.length; i++) STEP[i] = PERIOD * 440.0 * Math.pow(2, (i - 69) / 12.0) / RATE;
    }

    private final List<ScoreNote> notes;
    private final Set<ScoreNote> guides;
    private final List<ScoreBeat> beats;
    private final double start;
    private final double speed;
    private int firstNote;
    private int nextBeat;
    private float[] tail;
    private int offset;
    private long cursor;

    /**
     * Retain immutable score data for one uninterrupted transport run.
     * @param notes sorted piano events, empty for silent practice
     * @param guides events routed to the guide volume
     * @param beats ordered preparation and written beats
     * @param start score seconds at the first audio frame
     * @param speed tempo multiplier
     */
    ScoreMixer(List<ScoreNote> notes, Set<ScoreNote> guides, List<ScoreBeat> beats,
               double start, double speed) {
        this.notes = notes;
        this.guides = guides;
        this.beats = beats;
        this.start = start;
        this.speed = speed;
    }

    /** Return a 24 ms decaying sinusoid at the given frequency in Hz. */
    private static float[] click(int frequency) {
        float[] samples = new float[(int) Math.round(.024 * RATE)];
        for (int i = 0; i < samples.length; i++) {
            double amplitude = .45 * Math.pow(.001 / .45, i / (double) samples.length);
            samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * frequency * i / RATE));
        }
        return samples;
    }

    /** Convert an absolute score second to a frame without rounding individual intervals. */
    long frame(double time) {
        return Math.round((time - start) * RATE / speed);
    }

    /** Return the next click's absolute frame or a sentinel beyond the end of the score. */
    private long nextClickFrame() {
        if (nextBeat >= beats.size()) return Long.MAX_VALUE;
        return frame(beats.get(nextBeat).time);
    }

    /**
     * Render one block. The held target itself may click exactly once. Its decay
     * continues in real time during a wait, while all piano events stay frozen.
     * @param output reusable mono PCM block
     * @param limit first score frame at which to wait for input
     * @param guide guide amplitude, zero during practice
     * @param backing backing amplitude
     * @param tick metronome amplitude
     * @return number of score frames advanced, excluding held silence
     */
    int render(float[] output, long limit, float guide, float backing, float tick) {
        int count = (int) Math.max(0, Math.min(output.length, limit - cursor));
        Arrays.fill(output, 0);
        while (firstNote < notes.size()) {
            ScoreNote note = notes.get(firstNote);
            if (frame(note.onset() + note.duration()) > cursor) break;
            firstNote++;
        }
        for (int i = firstNote; i < notes.size() && count > 0; i++) {
            ScoreNote note = notes.get(i);
            long onset = frame(note.onset());
            if (onset >= cursor + count) break;
            int end = (int) Math.min(count, frame(note.onset() + note.duration()) - cursor);
            float gain = guides.contains(note) ? guide : backing;
            if (gain == 0 || note.midi() < 0 || note.midi() >= STEP.length) continue;
            gain *= .5f * Math.min(1, note.velocity() / 127f);
            for (int j = (int) Math.max(0, onset - cursor); j < end; j++) {
                int age = (int) (cursor + j - onset);
                int phase = (int) (age * STEP[note.midi()]) & (PERIOD - 1);
                output[j] += gain * WAVE[phase] * ENVELOPE[Math.min(age, RATE - 1)];
            }
        }
        long nextClick = nextClickFrame();
        for (int j = 0; j < output.length; j++) {
            if (j <= count && nextClick <= cursor + j) {
                tail = beats.get(nextBeat++).accent ? ACCENT : TICK;
                offset = 0;
                nextClick = nextClickFrame();
            }
            if (tail != null && offset < tail.length) output[j] += tick * tail[offset++];
            output[j] = Math.max(-1, Math.min(1, output[j]));
        }
        cursor += count;
        return count;
    }
}
