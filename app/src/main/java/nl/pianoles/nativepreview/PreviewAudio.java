package nl.pianoles.nativepreview;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Play polyphonic native key voices with separate attack and sustain samples. */
final class PreviewAudio {
    private static final int SAMPLE_RATE = 22050;
    private static final int OCTAVES = 11;
    private static final double CLICK_SECONDS = .024;
    private static final float KEY_GAIN = 0.8f;
    private static final double SUSTAIN_LEVEL = 0.13;

    private final SoundPool pool;
    private final int beatSample;
    private final int accentSample;
    private final int[] samples = new int[OCTAVES];
    private final int[] sustainSamples = new int[OCTAVES];
    private final android.util.SparseIntArray sustainByAttack = new android.util.SparseIntArray();
    private final android.util.SparseArray<File> loading = new android.util.SparseArray<>();
    private final android.util.SparseBooleanArray ready = new android.util.SparseBooleanArray();

    /**
     * Generate a decaying attack and a seamless sustain loop for each octave.
     * @param context context providing a private temporary cache directory
     */
    PreviewAudio(Context context) {
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        pool = new SoundPool.Builder().setAudioAttributes(attributes).setMaxStreams(64).build();
        pool.setOnLoadCompleteListener((soundPool, id, status) -> {
            File file = loading.get(id);
            if (file == null) return;
            loading.remove(id);
            file.delete();
            if (status == 0) ready.put(id, true);
        });
        beatSample = loadSample(context, createClick(1100));
        accentSample = loadSample(context, createClick(1600));
        for (int octave = 0; octave < OCTAVES; octave++) {
            int reference = octave * 12;
            samples[octave] = loadSample(context, createSample(reference, false));
            sustainSamples[octave] = loadSample(context, createSample(reference, true));
        }
    }

    /**
     * Write a private temporary WAV for SoundPool to load on its worker.
     * @param context context used for the cache directory
     * @param sample generated WAV file bytes
     * @return sample identifier or zero on failure
     */
    private int loadSample(Context context, byte[] sample) {
        File file = null;
        try {
            file = File.createTempFile("native-piano", ".wav", context.getCacheDir());
            try (FileOutputStream stream = new FileOutputStream(file)) {
                stream.write(sample);
            }
            int id = pool.load(file.getAbsolutePath(), 1);
            if (id == 0) file.delete();
            else loading.put(id, file);
            return id;
        } catch (IOException error) {
            if (file != null) file.delete();
            return 0;
        }
    }

    /**
     * Synthesize one voice layer. The sustain sample contains an integral
     * number of waveform periods so repeating it never adds another attack.
     * @param midi reference MIDI pitch
     * @param sustain whether to synthesize the repeating layer
     * @return complete little-endian WAV container
     */
    private static byte[] createSample(int midi, boolean sustain) {
        double frequency = 440 * Math.pow(2, (midi - 69) / 12.0);
        int cycles = Math.max(1, (int) Math.round(frequency * 0.5));
        int frames = SAMPLE_RATE;
        if (sustain) frames = (int) Math.round(cycles * SAMPLE_RATE / frequency);
        double phaseStep = 2 * Math.PI * frequency / SAMPLE_RATE;
        if (sustain) phaseStep = 2 * Math.PI * cycles / frames;
        ByteBuffer wav = waveBuffer(frames);
        for (int i = 0; i < frames; i++) {
            double time = i / (double) SAMPLE_RATE;
            double phase = phaseStep * i;
            double wave = Math.sin(phase) + 0.23 * Math.sin(2 * phase) + 0.08 * Math.sin(3 * phase);
            double envelope = SUSTAIN_LEVEL;
            if (!sustain) {
                envelope = (1 - SUSTAIN_LEVEL) * Math.min(1, time / 0.008) * Math.exp(-4.5 * time)
                        * Math.min(1, (1 - time) / 0.05);
            }
            wav.putShort((short) (17000 * envelope * wave));
        }
        return wav.array();
    }

    /**
     * Synthesize a short, decaying click that is distinct from a piano note.
     * @param frequency click frequency in hertz
     * @return complete mono WAV container
     */
    private static byte[] createClick(int frequency) {
        int frames = (int) Math.round(CLICK_SECONDS * SAMPLE_RATE);
        ByteBuffer wav = waveBuffer(frames);
        for (int frame = 0; frame < frames; frame++) {
            double phase = 2 * Math.PI * frequency * frame / SAMPLE_RATE;
            double amplitude = .45 * Math.pow(.001 / .45, frame / (double) frames);
            wav.putShort((short) (Short.MAX_VALUE * amplitude * Math.sin(phase)));
        }
        return wav.array();
    }

    /**
     * Write the shared PCM header and leave the buffer at the first audio frame.
     * @param frames number of mono samples
     * @return writable little-endian buffer for the complete WAV
     */
    private static ByteBuffer waveBuffer(int frames) {
        int byteCount = frames * 2;
        ByteBuffer wav = ByteBuffer.allocate(44 + byteCount).order(ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(36 + byteCount).putInt(0x45564157);
        wav.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        wav.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort((short) 16);
        wav.putInt(0x61746164).putInt(byteCount);
        return wav;
    }

    /**
     * Play a single beat click through its independent mixer volume.
     * @param accent whether this opens a bar
     * @param gain normalized metronome volume
     */
    void click(boolean accent, float gain) {
        int sample = accent ? accentSample : beatSample;
        if (ready.get(sample)) pool.play(sample, gain, gain, 1, 0, 1);
    }

    /**
     * Play a key at the fixed touch volume.
     * @param midi MIDI pitch
     * @return SoundPool stream identifier
     */
    int play(int midi) {
        return play(midi, KEY_GAIN);
    }

    /**
     * Play a score voice at its normalized velocity. Per-octave reference
     * samples keep the pitch ratio within SoundPool's supported range. The
     * steady layer runs until the caller releases the voice or the score ends it.
     * @param midi MIDI pitch
     * @param gain linear volume from zero to one
     * @return SoundPool stream identifier, or zero when unavailable
     */
    int play(int midi, float gain) {
        if (midi < 0 || midi > 127) return 0;
        int octave = midi / 12;
        int sample = samples[octave];
        if (!ready.get(sample)) return 0;
        float rate = (float) Math.pow(2, (midi % 12) / 12.0);
        int attack = pool.play(sample, gain, gain, 1, 0, rate);
        int sustain = sustainSamples[octave];
        if (attack != 0 && ready.get(sustain)) {
            int loop = pool.play(sustain, gain, gain, 1, -1, rate);
            if (loop != 0) sustainByAttack.put(attack, loop);
        }
        return attack;
    }

    /** Stop the attack and its associated sustain loop using the voice identifier. */
    void stop(int voice) {
        if (voice == 0) return;
        pool.stop(voice);
        int sustain = sustainByAttack.get(voice);
        if (sustain != 0) pool.stop(sustain);
        sustainByAttack.delete(voice);
    }

    /** Release all native audio resources when the activity is destroyed. */
    void close() {
        pool.release();
        sustainByAttack.clear();
        for (int i = 0; i < loading.size(); i++) loading.valueAt(i).delete();
        loading.clear();
    }
}
