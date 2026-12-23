package nl.pianoles.nativepreview;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;

/** Stream score blocks independently of view drawing and publish the audible score position. */
final class ScoreAudioTrack {
    private static final int BLOCK_BYTES = ScoreMixer.BLOCK * Float.BYTES;
    private final ScoreMixer mixer;
    private final double start;
    private final double speed;
    private volatile double boundary;
    private volatile float guide;
    private volatile float backing;
    private volatile float tick;
    private volatile boolean closed;
    private volatile boolean failed;
    private volatile double position;

    /** Prepare a worker for a mixer with the same score origin in seconds and tempo multiplier. */
    ScoreAudioTrack(ScoreMixer mixer, double start, double speed) {
        this.mixer = mixer;
        this.start = start;
        this.speed = speed;
        position = start;
    }

    /** Publish the next input boundary in score seconds and normalized channel volumes. */
    void configure(double end, float guide, float backing, float tick) {
        this.guide = guide;
        this.backing = backing;
        this.tick = tick;
        boundary = end;
    }

    /** Start after publishing the initial practice boundary and gains. */
    void start() {
        new Thread(this::stream, "PianoLes PCM").start();
    }

    /** Return the playback head in original score seconds, excluding held silence. */
    double position() {
        return position;
    }

    /** Report an unavailable or disconnected audio output so playback can fall back. */
    boolean failed() {
        return failed;
    }

    /** Request shutdown. Only the writer owns and releases the platform track. */
    void close() {
        closed = true;
    }

    /** Write bounded blocks, converting the platform playback head to score time. */
    private void stream() {
        AudioTrack track = null;
        float[] block = new float[ScoreMixer.BLOCK];
        long written = 0;
        long silence = 0;
        long held = 0;
        long played = 0;
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            int minimum = AudioTrack.getMinBufferSize(ScoreMixer.RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT);
            if (minimum <= 0) throw new IllegalStateException("PCM output unavailable");
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(ScoreMixer.RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                    .setBufferSizeInBytes(Math.max(minimum, 4 * BLOCK_BYTES))
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            track.play();
            while (!closed) {
                double end = boundary;
                long gate = mixer.frame(end);
                int count = mixer.render(block, gate, guide, backing, tick);
                int offset = 0;
                while (offset < block.length && !closed) {
                    int size = track.write(block, offset, block.length - offset, AudioTrack.WRITE_BLOCKING);
                    if (size <= 0) throw new IllegalStateException("PCM output interrupted");
                    offset += size;
                }
                if (count > 0) {
                    silence += held;
                    held = 0;
                }
                written += count;
                long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
                // Before a hold reaches the speaker, queued silence must not pull the
                // visible clock backwards. Once held, cap at the exact gate until the
                // first post-hold sample reaches the playback head.
                played = Math.max(played, Math.min(written, head - silence));
                held += block.length - count;
                // Snap to the unrounded target so a sub-sample difference cannot
                // leave the lesson waiting just before an input or end boundary.
                position = played >= gate ? end : start + played * speed / ScoreMixer.RATE;
            }
        } catch (RuntimeException error) {
            failed = true;
        } finally {
            if (track != null) {
                if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause();
                track.release();
            }
        }
    }
}
