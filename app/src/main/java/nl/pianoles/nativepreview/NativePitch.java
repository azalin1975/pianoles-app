package nl.pianoles.nativepreview;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Measure pitches locally from mono PCM frames. */
final class NativePitch {
    /** Prevent construction of the stateless detector. */
    private NativePitch() {}

    /**
     * Find one MIDI pitch using a normalized difference function.
     * @param pcm mono normalized samples at the given rate
     * @param length number of valid samples
     * @param rate sample rate in hertz
     * @return MIDI pitch or -1 for silence or an ambiguous signal
     */
    static int melody(float[] pcm, int length, int rate) {
        int stride = Math.max(1, rate / 10000);
        double sampleRate = rate / (double) stride;
        int minLag = Math.max(2, (int) (sampleRate / 2200));
        int maxLag = Math.min((int) (sampleRate / 36), length / stride / 2);
        int window = Math.min((int) (sampleRate * .024), length / stride - maxLag);
        if (maxLag <= minLag || window < 24) return -1;
        int start = length - (window + maxLag) * stride;
        double energy = 0;
        for (int i = 0; i < window; i++) {
            double sample = pcm[start + i * stride];
            energy += sample * sample;
        }
        if (energy / window < 0.000015) return -1;
        double[] differences = new double[maxLag + 1];
        double total = 0;
        for (int lag = 1; lag <= maxLag; lag++) {
            double sum = 0;
            for (int i = 0; i < window; i++) {
                int index = start + i * stride;
                double delta = pcm[index] - pcm[index + lag * stride];
                sum += delta * delta;
            }
            total += sum;
            differences[lag] = total == 0 ? 1 : sum * lag / total;
        }
        for (int lag = minLag; lag < maxLag; lag++) {
            if (differences[lag] >= .17) continue;
            while (lag + 1 < maxLag && differences[lag + 1] < differences[lag]) lag++;
            double before = differences[lag - 1];
            double current = differences[lag];
            double after = differences[lag + 1];
            double curve = before - 2 * current + after;
            double offset = curve == 0 ? 0 : .5 * (before - after) / curve;
            double hz = sampleRate / (lag + offset);
            return (int) Math.round(69 + 12 * Math.log(hz / 440) / Math.log(2));
        }
        return -1;
    }

    /**
     * Measure requested notes with a Hann window and compare neighboring semitones.
     * @param pcm recent normalized PCM history
     * @param rate sample rate in hertz
     * @param pitches expected or previously held MIDI pitches
     * @return pitches that clear the noise and neighboring-frequency thresholds
     */
    static Map<Integer, Double> chord(float[] pcm, int rate, Set<Integer> pitches) {
        Map<Integer, Double> levels = new HashMap<>();
        int step = Math.max(1, rate / 12000);
        int count = pcm.length / step;
        double[] signal = new double[count];
        double energy = 0;
        for (int i = 0; i < count; i++) {
            signal[i] = pcm[i * step] * .5 * (1 - Math.cos(2 * Math.PI * i / (count - 1)));
            energy += signal[i] * signal[i];
        }
        if (energy / count < .000001) return levels;
        double sampleRate = rate / (double) step;
        Map<Integer, Double> powers = new HashMap<>();
        for (int midi : pitches) {
            double power = power(signal, sampleRate, midi, powers);
            if (power < energy * count * .0025) continue;
            double neighbor = Math.max(power(signal, sampleRate, midi - 1, powers), power(signal, sampleRate, midi + 1, powers));
            if (power < neighbor * 1.02) continue;
            boolean harmonic = false;
            for (int interval : new int[] {12, 19, 24}) {
                if (power(signal, sampleRate, midi - interval, powers) > power * 2.5) {
                    harmonic = true;
                    break;
                }
            }
            if (!harmonic) levels.put(midi, Math.sqrt(power) / count);
        }
        return levels;
    }

    /**
     * Calculate and cache Goertzel power at a MIDI frequency.
     * @param signal windowed samples
     * @param rate analysis sample rate
     * @param midi MIDI frequency selector
     * @param powers cache for this frame
     * @return unnormalized spectral power
     */
    private static double power(double[] signal, double rate, int midi, Map<Integer, Double> powers) {
        Double cached = powers.get(midi);
        if (cached != null) return cached;
        double frequency = 440 * Math.pow(2, (midi - 69) / 12.0);
        double coefficient = 2 * Math.cos(2 * Math.PI * frequency / rate);
        double previous = 0;
        double before = 0;
        for (double sample : signal) {
            double next = sample + coefficient * previous - before;
            before = previous;
            previous = next;
        }
        double value = previous * previous + before * before - coefficient * previous * before;
        powers.put(midi, value);
        return value;
    }
}
