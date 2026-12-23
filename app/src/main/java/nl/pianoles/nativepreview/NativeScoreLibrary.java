package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Load the catalog and one selected score from the same assets as the web app. */
final class NativeScoreLibrary {
    private static final double HAND_MATCH_SECONDS = 0.055;
    static final String CATALOG = "song-catalog.json";

    /**
     * Read the shared catalog in its existing difficulty order.
     * @param context context exposing the bundled assets
     * @return selectable catalog entries
     */
    static List<Song> catalog(Context context) throws IOException, JSONException {
        JSONArray groups = new JSONArray(readAsset(context, CATALOG));
        List<Song> catalog = new ArrayList<>();
        for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.getJSONObject(i);
            JSONArray songs = group.getJSONArray("songs");
            String levelKey = group.getString("level");
            for (int j = 0; j < songs.length(); j++) {
                JSONObject song = songs.getJSONObject(j);
                catalog.add(new Song(song.getString("id"), Translations.text(song.getString("title")), levelKey,
                        song.getInt("seconds"), Translations.text(song.getString("author")),
                        song.optBoolean("hasPhrases"), song.optBoolean("twoHands")));
            }
        }
        JSONArray lessons = new JSONArray(readAsset(context, NativeIntroLessons.CATALOG));
        for (int i = 0; i < lessons.length(); i++) {
            JSONObject lesson = lessons.getJSONObject(i);
            if (!lesson.has("seconds")) continue;
            catalog.add(new Song(lesson, lesson, i + 1));
            JSONArray checks = lesson.optJSONArray("checks");
            if (checks != null) {
                for (int check = 0; check < checks.length(); check++) catalog.add(new Song(lesson, checks.getJSONObject(check), i + 1));
            }
            JSONArray preparations = lesson.optJSONArray("preparations");
            if (preparations != null) {
                for (int part = 0; part < preparations.length(); part++) {
                    catalog.add(new Song(lesson, preparations.getJSONObject(part), i + 1));
                }
            }
        }
        return catalog;
    }

    /**
     * Read the one-hand targets and full listening track for a catalog entry.
     * @param context bundled asset context
     * @param song selected catalog entry
     * @return independent, onset-ordered practice and listening tracks
     */
    static Score load(Context context, Song song) throws IOException, JSONException {
        String directory = song.introExercise() ? "intro/" : "songs/";
        JSONObject score = new JSONObject(readAsset(context, directory + song.id + ".json"));
        JSONObject fingering = score.optJSONObject("fingering");
        boolean bass = "bass".equals(score.optString("soloClef"));
        String targetFingers = fingering == null ? "" : fingering.optString("targets");
        List<ScoreNote> targets = notes(score.getJSONArray("targets"), 3, bass, targetFingers);
        JSONArray playback = score.optJSONArray("playback");
        List<ScoreNote> listening = targets;
        if (playback != null && playback.length() > 0) listening = notes(playback, 4, false, "");
        List<ScoreNote> twoHands = handNotes(score.optJSONArray("handTargets"), listening, fingering);
        JSONObject notation = score.optJSONObject("sheetMusic");
        NativeSheetMusic sheet = null;
        if (notation != null) sheet = new NativeSheetMusic(notation);
        Double onTimeSeconds = null;
        if ("level_beginner".equals(song.levelKey) || "level_easy".equals(song.levelKey)) {
            onTimeSeconds = TimingSummary.BEGINNER_ON_TIME_SECONDS;
        }
        return new Score(targets, twoHands, listening, song.seconds,
                phrases(song.id, score.optJSONArray("practicePhrases")), sheet, score.optString("soloClef"), onTimeSeconds);
    }

    /**
     * Load the authored phrase bounds and learning goals from a local score.
     * @param songId catalog identifier used to locate translations for older scores
     * @param data optional phrase metadata
     * @return offered excerpts in score order
     */
    private static List<PracticePhrase> phrases(String songId, JSONArray data) throws JSONException {
        List<PracticePhrase> result = new ArrayList<>();
        if (data == null) return result;
        String prefix = "phrase_" + songId.replace('-', '_') + "_";
        for (int i = 0; i < data.length(); i++) {
            String key = prefix + (i + 1);
            JSONObject phrase = data.getJSONObject(i);
            double start = phrase.getInt("start") / 100.0;
            double end = phrase.getInt("end") / 100.0;
            if (start < 0 || end <= start) throw new JSONException("Invalid phrase bounds");
            result.add(new PracticePhrase(Translations.phraseText(phrase.getString("title"), key + "_title"),
                    Translations.phraseText(phrase.getString("goal"), key + "_goal"), start, end));
        }
        return result;
    }

    /**
     * Make a phrase lesson from the available arrangement. Scores without a
     * two-hand arrangement use the original practice line and listening track.
     * In a two-hand arrangement, a single-hand step demonstrates the selected
     * hand, while both hands use the performed excerpt when available.
     * @param score complete source score
     * @param phrase authored excerpt
     * @param part practice step
     * @return phrase lesson with a dedicated practice and listening track
     */
    static Score excerpt(Score score, PracticePhrase phrase, PracticePhrase.Part part) {
        if (score.twoHands.isEmpty()) {
            List<ScoreNote> targets = phrase.slice(score.targets, PracticePhrase.Part.BOTH);
            List<ScoreNote> listening = phrase.slice(score.listening, PracticePhrase.Part.BOTH);
            return new Score(targets, Collections.emptyList(), listening, phrase.end - phrase.start, Collections.emptyList(), null, score.soloClef, score.onTimeSeconds);
        }
        List<ScoreNote> targets = phrase.slice(score.twoHands, part);
        List<ScoreNote> listening = targets;
        if (part == PracticePhrase.Part.BOTH && score.listening != score.targets) {
            List<ScoreNote> performed = phrase.slice(score.listening, part);
            if (!performed.isEmpty()) listening = performed;
        }
        return new Score(targets, Collections.emptyList(), listening, phrase.end - phrase.start,
                Collections.emptyList(), null, "", score.onTimeSeconds);
    }

    /**
     * Clip all tracks to the selected measured range, preserving the original practice mode.
     * @param score original playable catalog score
     * @param plan inclusive/exclusive focus range in score milliseconds
     * @return a two-bar score with independent, rebased targets and accompaniment
     */
    static Score adaptiveExcerpt(Score score, NativeAdaptivePractice.Plan plan) {
        return rangeExcerpt(score, plan.start / 1000.0, plan.end / 1000.0);
    }

    /**
     * Cut a playable range out of a score while keeping every practice arrangement available.
     * @param score original playable catalog score
     * @param start inclusive first onset in score seconds
     * @param end exclusive last onset in score seconds
     * @return rebased score with independent practice and listening tracks
     */
    static Score rangeExcerpt(Score score, double start, double end) {
        PracticePhrase range = new PracticePhrase("", "", start, end);
        return new Score(range.slice(score.targets, PracticePhrase.Part.BOTH),
                range.slice(score.twoHands, PracticePhrase.Part.BOTH),
                range.slice(score.listening, PracticePhrase.Part.BOTH),
                range.end - range.start, Collections.emptyList(), null, score.soloClef, score.onTimeSeconds);
    }

    /**
     * Convert left and right arrangements into simultaneous practice notes.
     * @param events optional onset, left MIDI and right MIDI triples
     * @param listening performed notes used to recover written durations
     * @param fingering optional markers indexed by onset row and hand
     * @return ordered two-hand track, empty when no arrangement exists
     */
    private static List<ScoreNote> handNotes(JSONArray events, List<ScoreNote> listening, JSONObject fingering) throws JSONException {
        List<ScoreNote> result = new ArrayList<>();
        if (events == null) return result;
        if (events.length() % 3 != 0) throw new JSONException("Invalid hand arrangement");
        String leftFingers = fingering == null ? "" : fingering.optString("left");
        String rightFingers = fingering == null ? "" : fingering.optString("right");
        for (int i = 0; i < events.length(); i += 3) {
            double onset = events.getInt(i) / 100.0;
            int left = events.getInt(i + 1);
            int right = events.getInt(i + 2);
            if (left > 0) result.add(handNote(listening, onset, left, true, NativeFingering.marker(leftFingers, i / 3)));
            if (right > 0) result.add(handNote(listening, onset, right, false, NativeFingering.marker(rightFingers, i / 3)));
        }
        Collections.sort(result, Comparator.comparingDouble(ScoreNote::onset));
        return result;
    }

    /**
     * Match a hand target to the nearest performed event with the same pitch.
     * @param listening ordered listening notes
     * @param onset expected onset in seconds
     * @param midi expected MIDI pitch
     * @param leftHand whether the target belongs to the left hand
     * @param finger optional fingering marker for the attack
     * @return practice note with a performed or fallback duration
     */
    private static ScoreNote handNote(List<ScoreNote> listening, double onset, int midi, boolean leftHand, char finger) {
        double distance = HAND_MATCH_SECONDS;
        double duration = 0.45;
        for (ScoreNote note : listening) {
            if (note.onset() > onset + HAND_MATCH_SECONDS) break;
            if (note.midi() != midi) continue;
            double error = Math.abs(note.onset() - onset);
            if (error > distance) continue;
            distance = error;
            duration = note.duration();
        }
        return new ScoreNote(onset, duration, midi, 96, leftHand, finger);
    }

    /**
     * Convert packed centisecond events into sorted native notes.
     * @param events packed onset, duration, MIDI pitch and optional velocity
     * @param stride number of integers per event
     * @param leftHand whether this is a left-hand solo practice line
     * @param fingers optional fingering markers aligned to onset rows
     * @return events in onset order with times in seconds
     */
    private static List<ScoreNote> notes(JSONArray events, int stride, boolean leftHand, String fingers) throws JSONException {
        if (events.length() == 0 || events.length() % stride != 0) throw new JSONException("Invalid score track");
        List<ScoreNote> notes = new ArrayList<>();
        for (int i = 0; i < events.length(); i += stride) {
            int velocity = 96;
            if (stride == 4) velocity = events.getInt(i + 3);
            notes.add(new ScoreNote(events.getInt(i) / 100.0, events.getInt(i + 1) / 100.0, events.getInt(i + 2), velocity,
                    leftHand, NativeFingering.marker(fingers, i / stride)));
        }
        Collections.sort(notes, Comparator.comparingDouble(ScoreNote::onset));
        return notes;
    }

    /**
     * Read a packaged UTF-8 JSON asset.
     * @param context bundled asset context
     * @param name filename relative to the asset root
     * @return decoded JSON text
     */
    static String readAsset(Context context, String name) throws IOException {
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(name), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line);
        }
        return text.toString();
    }

    /** Hold the metadata needed to select and load one offline piece. */
    static final class Song {
        final String id;
        final String label;
        final String level;
        final String levelKey;
        final String subtitle;
        final String author;
        final boolean hasPhrases;
        final boolean twoHands;
        final int seconds;
        JSONObject course;
        int courseNumber;
        String assessment = "";
        boolean preparation;
        boolean allNotes;

        /**
         * Associate a bundled course score or a separate reading check with its lesson.
         * @param lesson the shared course metadata
         * @param track the lesson or reading check providing the asset ID and duration
         * @param courseNumber one-based position in the lesson overview
         * @throws JSONException if the shared catalog omits required metadata
         */
        Song(JSONObject lesson, JSONObject track, int courseNumber) throws JSONException {
            this(track.getString("id"), Translations.text(lesson.getString("title")), "level_beginner",
                    track.getInt("seconds"), "PianoLes", false,
                    track.optBoolean("twoHands", lesson.optBoolean("twoHands") && !track.has("label")));
            course = lesson;
            this.courseNumber = courseNumber;
            preparation = track.has("label");
            allNotes = track.optBoolean("allNotes", lesson.optBoolean("allNotes") && !preparation);
            if (!preparation && (!lesson.has("checks") || track != lesson)) assessment = lesson.optString("assessment");
        }

        /** @return whether the score belongs to the separate introduction course */
        boolean introExercise() { return id.startsWith("intro-"); }

        /**
         * Store a catalog identity and display label.
         * @param id stable asset identifier
         * @param title localized title
         * @param levelKey stable difficulty translation key
         * @param seconds catalog duration in seconds
         * @param author composer or arrangement attribution
         * @param hasPhrases whether the catalog advertises phrase exercises
         * @param twoHands whether this piece supports a two-hand arrangement
         */
        Song(String id, String title, String levelKey, int seconds, String author, boolean hasPhrases, boolean twoHands) {
            this.id = id;
            label = title;
            this.levelKey = levelKey;
            level = Translations.text(levelKey);
            this.author = author;
            subtitle = String.format(java.util.Locale.ROOT, "%d:%02d · %s", seconds / 60, seconds % 60, author);
            this.hasPhrases = hasPhrases;
            this.twoHands = twoHands;
            this.seconds = seconds;
        }
    }

    /** Hold the original-tempo tracks and catalog duration for one lesson. */
    static final class Score {
        final List<ScoreNote> targets;
        final List<ScoreNote> twoHands;
        final List<ScoreNote> listening;
        final double seconds;
        final List<PracticePhrase> phrases;
        final NativeSheetMusic sheetMusic;
        final String soloClef;
        final Double onTimeSeconds;

        /** Report whether this score offers finger suggestions for its practice arrangement. */
        boolean hasFingering() {
            for (ScoreNote note : targets) {
                if (NativeFingering.visible("all", note.finger()) > 0) return true;
            }
            return false;
        }

        /**
         * Store the selected score's two independently playable tracks.
         * @param targets one-hand practice melody
         * @param twoHands optional two-hand arrangement
         * @param listening complete performed notes when available
         * @param seconds duration in seconds
         * @param phrases authored excerpts available for the whole score
         */
        Score(List<ScoreNote> targets, List<ScoreNote> twoHands, List<ScoreNote> listening, double seconds, List<PracticePhrase> phrases) {
            this(targets, twoHands, listening, seconds, phrases, null);
        }

        /**
         * Store playback and optional notation for scores without an explicit solo clef.
         * @param targets one-hand practice melody
         * @param twoHands optional two-hand track
         * @param listening performed note track
         * @param seconds score length in seconds
         * @param phrases available excerpts
         * @param sheetMusic offline notation, or null for an unsupported piece
         */
        Score(List<ScoreNote> targets, List<ScoreNote> twoHands, List<ScoreNote> listening,
                double seconds, List<PracticePhrase> phrases, NativeSheetMusic sheetMusic) {
            this(targets, twoHands, listening, seconds, phrases, sheetMusic, "", null);
        }

        /**
         * Store playback, editable practice choices and optional engraved notation.
         * @param targets one-hand practice melody
         * @param twoHands optional two-hand track
         * @param listening performed note track
         * @param seconds score length in seconds
         * @param phrases available excerpts
         * @param sheetMusic offline notation, or null for an unsupported piece
         * @param soloClef treble for a right-hand solo, bass for a left-hand solo, or empty for a general score
         * @param onTimeSeconds symmetric timing tolerance in real seconds, or null for standard scoring
         */
        Score(List<ScoreNote> targets, List<ScoreNote> twoHands, List<ScoreNote> listening,
                double seconds, List<PracticePhrase> phrases, NativeSheetMusic sheetMusic, String soloClef, Double onTimeSeconds) {
            this.targets = targets;
            this.twoHands = twoHands;
            this.listening = listening;
            this.seconds = seconds;
            this.phrases = phrases;
            this.sheetMusic = sheetMusic;
            this.soloClef = soloClef;
            this.onTimeSeconds = onTimeSeconds;
        }
    }
}
