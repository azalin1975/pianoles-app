package nl.pianoles;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.util.Base64;
import android.util.Log;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Own a single Android recording worker and publish the most recent complete PCM frame.
 * Older unread frames may be replaced so the web detector can follow live input.
 */
final class Microphone {
    private static final int FRAME_SIZE = 2048;

    private final AtomicReference<String> frame = new AtomicReference<>();
    private volatile boolean running = true;
    private volatile int sampleRate;
    private volatile boolean failed;

    /**
     * Start capture on a dedicated thread so blocking audio reads never run on the UI thread.
     * @param onReleased worker-thread callback invoked after the recorder is released
     */
    void start(Runnable onReleased) {
        new Thread(() -> {
            try {
                capture();
            } finally {
                onReleased.run();
            }
        }, "PianoLes microphone").start();
    }

    /**
     * Signal the capture worker to exit after its current read and clear the published frame.
     */
    void stop() {
        running = false;
        frame.set(null);
    }

    /**
     * Return unavailable, waiting, or the recorder sample rate in hertz.
     */
    String status() {
        if (failed) return "unavailable";
        return sampleRate == 0 ? "waiting" : Integer.toString(sampleRate);
    }

    /**
     * Atomically consume the latest Base64-encoded little-endian PCM frame.
     */
    String readFrame() {
        return frame.getAndSet(null);
    }

    /**
     * Open and start a mono 16-bit recorder. The caller must already have permission.
     * @param rate requested sample rate in hertz
     * @return running recorder, or null when this format cannot start
     */
    @SuppressLint("MissingPermission")
    private AudioRecord open(int rate) {
        int size = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (size <= 0) return null;
        AudioRecord record = null;
        try {
            record = new AudioRecord(MediaRecorder.AudioSource.MIC, rate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(size, FRAME_SIZE * 4));
            if (record.getState() == AudioRecord.STATE_INITIALIZED) {
                record.startRecording();
                if (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) return record;
            }
        } catch (RuntimeException error) {
            Log.w("PianoLes", "AudioRecord start failed at " + rate + " Hz", error);
        }
        if (record != null) record.release();
        return null;
    }

    /**
     * Try supported sample rates, accumulate partial reads and publish complete PCM frames.
     * Release the recorder on stop, interruption or error.
     */
    private void capture() {
        AudioRecord record = null;
        try {
            for (int rate : new int[] { 48000, 44100, 16000 }) {
                if (!running) return;
                record = open(rate);
                if (record != null) break;
            }
            if (record == null) {
                failed = true;
                return;
            }

            short[] samples = new short[FRAME_SIZE];
            byte[] bytes = new byte[FRAME_SIZE * 2];
            int filled = 0;
            while (running) {
                int count = record.read(samples, filled, samples.length - filled, AudioRecord.READ_BLOCKING);
                if (count <= 0) {
                    failed = true;
                    return;
                }
                filled += count;
                if (filled != samples.length || !running) continue;

                if (Build.VERSION.SDK_INT >= 29) {
                    AudioRecordingConfiguration configuration = record.getActiveRecordingConfiguration();
                    if (configuration != null && configuration.isClientSilenced()) {
                        failed = true;
                        return;
                    }
                }
                for (int index = 0; index < samples.length; index++) {
                    bytes[index * 2] = (byte) samples[index];
                    bytes[index * 2 + 1] = (byte) (samples[index] >> 8);
                }
                frame.set(Base64.encodeToString(bytes, Base64.NO_WRAP));
                sampleRate = record.getSampleRate();
                filled = 0;
            }
        } catch (RuntimeException error) {
            Log.w("PianoLes", "AudioRecord capture failed", error);
            failed = true;
        } finally {
            if (record != null) record.release();
        }
    }
}
