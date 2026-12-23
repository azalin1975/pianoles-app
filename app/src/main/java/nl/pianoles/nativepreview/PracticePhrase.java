package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.List;

/** Describe a selectable excerpt and rebase its notes to the phrase start. */
final class PracticePhrase {
    /** Identify the practice step within an excerpt. */
    enum Part { RIGHT, LEFT, BOTH }

    final String title;
    final String goal;
    final double start;
    final double end;

    /**
     * Store the authored phrase metadata.
     * @param title localized phrase name
     * @param goal localized musical learning goal
     * @param start inclusive onset in score seconds
     * @param end exclusive onset in score seconds
     */
    PracticePhrase(String title, String goal, double start, double end) {
        this.title = title;
        this.goal = goal;
        this.start = start;
        this.end = end;
    }

    /**
     * Select events that start inside the phrase and clip their tails.
     * A note already sounding before the phrase does not create a new attack.
     * @param notes source track in original score coordinates
     * @param part selected hand step, or both to retain the entire track
     * @return events relative to the phrase start
     */
    List<ScoreNote> slice(List<ScoreNote> notes, Part part) {
        List<ScoreNote> result = new ArrayList<>();
        for (ScoreNote note : notes) {
            if (note.onset() < start) continue;
            if (note.onset() >= end) break;
            if (part == Part.LEFT && !note.leftHand()) continue;
            if (part == Part.RIGHT && note.leftHand()) continue;
            double length = Math.min(note.duration(), end - note.onset());
            result.add(new ScoreNote(note.onset() - start, length, note.midi(), note.velocity(), note.leftHand(), note.finger()));
        }
        return result;
    }
}
