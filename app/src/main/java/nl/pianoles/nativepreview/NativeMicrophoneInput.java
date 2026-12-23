package nl.pianoles.nativepreview;

import android.util.Base64;

import nl.pianoles.MicrophoneBridge;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Match fresh microphone attacks without relying on screen touches. */
final class NativeMicrophoneInput {
    private static final int CHECK_LEVEL_SAMPLES = 2048;
    private final MicrophoneBridge bridge;
    private final float[] history = new float[8192];
    private final Set<Integer> held = new HashSet<>();
    private Map<Integer, Double> previous = new HashMap<>();
    private int frames;
    private int lastMelody = -1;
    private ScoreNote target;

    /**
     * Share the activity's native permission and capture lifecycle.
     * @param bridge active Android microphone bridge
     */
    NativeMicrophoneInput(MicrophoneBridge bridge) {
        this.bridge = bridge;
    }

    /** Start capture with empty pitch history. */
    void start() {
        frames = 0;
        lastMelody = -1;
        target = null;
        held.clear();
        previous.clear();
        java.util.Arrays.fill(history, 0);
        bridge.start();
    }

    /** Stop capture and invalidate a pending permission request. */
    void stop() {
        bridge.stop();
    }

    /** Return the bridge status or the sample rate in hertz. */
    String status() {
        return bridge.status();
    }

    /**
     * Check the newest input against the current score event. Previously
     * accepted notes must be released or struck again before counting twice.
     * @param timeline current native score clock
     * @param speed score seconds per real second
     */
    void update(PracticeTimeline timeline, double speed) {
        ScoreNote next = timeline.target();
        int rate = readSamples();
        if (rate == 0) return;
        if (next == null) {
            // The final note can still be sounding after the last practice gate.
            Set<Integer> sounding = timeline.heldOnsets.keySet();
            if (!sounding.isEmpty()) sounding.retainAll(NativePitch.chord(history, rate, sounding).keySet());
            return;
        }
        Set<Integer> expected = timeline.targetPitches();
        Set<Integer> measured = new HashSet<>(expected);
        measured.addAll(held);
        Map<Integer, Double> levels = NativePitch.chord(history, rate, measured);
        if (expected.size() == 1) {
            int pitch = NativePitch.melody(history, history.length, rate);
            if (expected.contains(pitch)) levels.put(pitch, levels.getOrDefault(pitch, .02));
            else {
                for (int required : expected) levels.remove(required);
                if (pitch >= 21 && pitch <= 108 && pitch != lastMelody) timeline.scoreAttack(pitch, 0, speed);
            }
            lastMelody = pitch;
        } else {
            lastMelody = -1;
        }
        for (int pitch : measured) {
            Double level = levels.get(pitch);
            Double last = previous.get(pitch);
            boolean attack = level != null && (last == null || level > last * 1.9);
            if (level == null || attack) held.remove(pitch);
            if (attack && expected.contains(pitch)) timeline.scoreAttack(pitch, 0, speed);
        }
        timeline.heldOnsets.keySet().retainAll(levels.keySet());
        previous = levels;
        if (target != next) {
            target = next;
            frames = 0;
        }

        Set<Integer> fresh = new HashSet<>(levels.keySet());
        fresh.removeAll(held);
        if (!fresh.containsAll(expected)
                || next.onset() - timeline.position() > PracticeTimeline.EARLY_ATTACK_SECONDS * speed) {
            frames = 0;
            return;
        }
        frames++;
        if (frames >= 2 && timeline.accept(next, fresh)) held.addAll(expected);
    }

    /**
     * Record fresh pitches observed during continuous practice.
     * @param attempt active attempt receiving detected strikes
     * @param candidates nearby score pitches used for simultaneous note detection
     * @param position current score time in seconds
     */
    void updatePerformance(PerformanceAttempt attempt, Set<Integer> candidates, double position) {
        int rate = readSamples();
        if (rate == 0) return;
        candidates.addAll(previous.keySet());
        if (candidates.size() < 2) {
            int midi = NativePitch.melody(history, history.length, rate);
            if (midi >= 21 && midi <= 108) candidates.add(midi);
        }
        Map<Integer, Double> levels = NativePitch.chord(history, rate, candidates);
        for (Map.Entry<Integer, Double> entry : levels.entrySet()) {
            Double last = previous.get(entry.getKey());
            if (last == null || entry.getValue() > last * 1.9) attempt.attack(entry.getKey(), position);
        }
        attempt.heldOnsets.keySet().retainAll(levels.keySet());
        previous = levels;
    }

    /**
     * Feed the newest pitch and amplitude to an input check without a score.
     * @param check active check receiving the frame
     * @param now current time in seconds
     */
    void updateCheck(NativeInputCheckProgress check, double now) {
        int rate = readSamples();
        if (rate == 0) return;
        int pitch = NativePitch.melody(history, history.length, rate);
        if (pitch < 21 || pitch > 108) pitch = -1;
        double energy = 0;
        for (int i = history.length - CHECK_LEVEL_SAMPLES; i < history.length; i++) energy += history[i] * history[i];
        check.hearFrame(pitch, Math.sqrt(energy / CHECK_LEVEL_SAMPLES), now);
    }

    /**
     * Add the latest microphone samples to the rolling detection window.
     * @return sample rate in hertz, or zero when no usable frame is available
     */
    private int readSamples() {
        String rateText = bridge.status();
        String encoded = bridge.readFrame();
        if (encoded == null || rateText.isEmpty() || !Character.isDigit(rateText.charAt(0))) return 0;
        int rate = Integer.parseInt(rateText);
        byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
        int count = Math.min(bytes.length / 2, history.length);
        System.arraycopy(history, count, history, 0, history.length - count);
        for (int i = 0; i < count; i++) {
            int offset = bytes.length - 2 * (count - i);
            short sample = (short) ((bytes[offset] & 255) | (bytes[offset + 1] << 8));
            history[history.length - count + i] = sample / 32768f;
        }
        return rate;
    }
}
