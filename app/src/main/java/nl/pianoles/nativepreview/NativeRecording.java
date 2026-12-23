package nl.pianoles.nativepreview;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;

import java.io.IOException;

/** Own playback of the original imported audio with independent tempo and pitch. */
final class NativeRecording {
    private final MediaPlayer player = new MediaPlayer();
    private boolean ready;
    private boolean failed;
    private boolean ended;

    /**
     * Open the selected document without blocking the UI on preparation.
     * @param context context with access to the selected document
     * @param uri imported audio document
     * @throws IOException if the source cannot be opened
     */
    NativeRecording(Context context, Uri uri) throws IOException {
        try {
            player.setDataSource(context, uri);
            player.setOnPreparedListener(ignored -> ready = true);
            player.setOnCompletionListener(ignored -> ended = true);
            player.setOnErrorListener((ignored, what, extra) -> {
                failed = true;
                return true;
            });
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {
            player.release();
            throw error;
        }
    }

    /**
     * Start or resume original audio at the given score position.
     * @param seconds original-tempo position
     * @param speed playback multiplier
     * @param gain guide-channel gain
     * @return whether playback was started
     */
    boolean start(double seconds, float speed, float gain) {
        if (!ready || failed) return false;
        ended = false;
        player.seekTo(Math.round(seconds * 1000), MediaPlayer.SEEK_CLOSEST);
        player.setVolume(gain, gain);
        player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speed).setPitch(1));
        player.start();
        return true;
    }

    /** Return whether opening or playing the document failed. */
    boolean failed() { return failed; }

    /** Return whether the player reached the end of the recording. */
    boolean ended() { return ended; }

    /** Return the decoder's source position in seconds. */
    double position() { return player.getCurrentPosition() / 1000.0; }

    /** Pause the recording if it is playing. */
    void pause() {
        if (ready && !failed && player.isPlaying()) player.pause();
    }

    /** Release the decoder after changing or closing the lesson. */
    void close() {
        player.release();
    }
}
