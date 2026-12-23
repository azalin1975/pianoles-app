package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Identify score voices that belong to the guide versus the accompaniment. */
final class Accompaniment {
    private static final double MATCH_SECONDS = .055;

    /** Prevent construction of this track classifier. */
    private Accompaniment() {}

    /**
     * Match each performed note to the nearest available target of its pitch.
     * @param performed listening events in onset order
     * @param targets notes assigned to the learner
     * @return identity set of performed notes belonging to the guide
     */
    static Set<ScoreNote> guide(List<ScoreNote> performed, List<ScoreNote> targets) {
        Set<ScoreNote> guides = Collections.newSetFromMap(new IdentityHashMap<>());
        List<List<ScoreNote>> byPitch = new ArrayList<>();
        for (int pitch = 0; pitch < 128; pitch++) byPitch.add(new ArrayList<>());
        for (ScoreNote note : performed) byPitch.get(note.midi()).add(note);
        for (ScoreNote target : targets) {
            List<ScoreNote> pitches = byPitch.get(target.midi());
            int low = 0;
            int high = pitches.size();
            while (low < high) {
                int middle = (low + high) / 2;
                if (pitches.get(middle).onset() < target.onset() - MATCH_SECONDS) low = middle + 1;
                else high = middle;
            }
            ScoreNote best = null;
            double distance = MATCH_SECONDS;
            for (int i = low; i < pitches.size(); i++) {
                ScoreNote candidate = pitches.get(i);
                if (candidate.onset() > target.onset() + MATCH_SECONDS) break;
                double error = Math.abs(candidate.onset() - target.onset());
                if (error > distance || guides.contains(candidate)) continue;
                distance = error;
                best = candidate;
            }
            if (best != null) guides.add(best);
        }
        return guides;
    }
}
