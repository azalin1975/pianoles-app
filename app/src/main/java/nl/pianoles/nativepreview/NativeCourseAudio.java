package nl.pianoles.nativepreview;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** Plays short examples from written notes, so a lesson needs no separate recording. */
final class NativeCourseAudio {
    private static final double CENTISECONDS = 100;
    private static final float NOTE_GAIN = .5f;
    private static final long BUFFER_MILLIS = 500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ScoreAudioTrack current;

    /**
     * Replace the current example with a new one.
     * @param rows onset and length in centiseconds, followed by the MIDI pitch
     */
    void play(JSONArray rows) {
        List<ScoreNote> notes = new ArrayList<>();
        for (int index = 0; index < rows.length(); index++) {
            JSONArray row = rows.optJSONArray(index);
            notes.add(note(row.optInt(0), row.optInt(1), row.optInt(2)));
        }
        play(notes);
    }

    /**
     * Create one note of an example.
     * @param start onset in centiseconds
     * @param length duration in centiseconds
     * @param midi MIDI pitch
     * @return the note in the time unit used by the score renderer
     */
    static ScoreNote note(int start, int length, int midi) {
        return new ScoreNote(start / CENTISECONDS, length / CENTISECONDS, midi);
    }

    /**
     * Render the notes with the same piano sound as the exercises and release the output afterwards.
     * @param notes example in any order
     */
    void play(List<ScoreNote> notes) {
        double end = 0;
        stop();
        for (ScoreNote note : notes) end = Math.max(end, note.onset() + note.duration());
        notes.sort(Comparator.comparingDouble(ScoreNote::onset));
        ScoreAudioTrack track = new ScoreAudioTrack(
                new ScoreMixer(notes, new HashSet<>(notes), Collections.emptyList(), 0, 1), 0, 1);
        current = track;
        track.configure(end, NOTE_GAIN, 0, 0);
        track.start();
        // Leave time for the last buffered samples to reach the speaker.
        main.postDelayed(track::close, (long) (end * 1000) + BUFFER_MILLIS);
    }

    /** Silence the current example before leaving a step or starting another one. */
    void stop() {
        if (current != null) current.close();
        current = null;
    }
}
