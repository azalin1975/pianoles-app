package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Own the persisted settings of the native Android interface. */
final class NativePreferences {
    static final double[] SPEEDS = {.25, .5, 1, 1.5, 2, 2.5};
    static final String[] SPEED_LABELS = {"0.25x", "0.5x", "1x", "1.5x", "2x", "2.5x"};

    static final String[] SPEED_PERCENT_LABELS = Arrays.stream(SPEEDS)
            .mapToObj(/** Express a tempo multiplier as a percentage of the original speed. */ speed -> Math.round(speed * 100) + "%")
            .toArray(String[]::new);

    private static final Object BEST_SCORE_LOCK = new Object();
    private static final String TOUR_SEEN = "tourSeen";

    private final SharedPreferences store;

    /**
     * Open app-private preferences for native lessons.
     * @param context Android application or activity context
     */
    NativePreferences(Context context) {
        store = context.getSharedPreferences("native_lesson", Context.MODE_PRIVATE);
    }

    /** @return whether the user explicitly skipped or completed the tour */
    boolean tourSeen() { return store.getBoolean(TOUR_SEEN, false); }

    /** Save that the user explicitly skipped or completed the tour. */
    void markTourSeen() { store.edit().putBoolean(TOUR_SEEN, true).apply(); }

    /** Read the saved catalog ID. */
    String song() { return store.getString("song", "vader-jacob"); }

    /** Save a successful catalog selection. */
    void song(String id) { store.edit().putString("song", id).apply(); }

    /** Return a safe index into the fixed speed options. */
    int speedIndex() { return Math.max(0, Math.min(SPEEDS.length - 1, store.getInt("speed", 2))); }

    /** Save the selected speed option. */
    void speedIndex(int index) { store.edit().putInt("speed", index).apply(); }

    /** Return the playback multiplier relative to score time. */
    double speed() { return SPEEDS[speedIndex()]; }

    /** Read the saved practice arrangement, falling back to one hand. */
    PracticeMode mode() {
        String value = store.getString("mode", PracticeMode.ONE_HAND.name());
        for (PracticeMode mode : PracticeMode.values()) {
            if (mode.name().equals(value)) return mode;
        }
        return PracticeMode.ONE_HAND;
    }

    /** Save a whole-score practice arrangement. */
    void mode(PracticeMode mode) { store.edit().putString("mode", mode.name()).apply(); }

    /** Return the chosen amount of fingering assistance. */
    String fingering() { return store.getString("fingering", "off"); }

    /** Persist the visibility level across practice sessions. */
    void fingering(String mode) { store.edit().putString("fingering", mode).apply(); }

    /** Read whether pitch labels are visible. */
    boolean labels() { return store.getBoolean("labels", true); }

    /** Save whether pitch labels are visible. */
    void labels(boolean enabled) {
        store.edit().putBoolean("notePrediction", notePrediction()).putBoolean("noteHighlight", noteHighlight())
                .putBoolean("labels", enabled).apply();
    }

    /** Preserve the legacy prediction setting for backup compatibility only. */
    boolean notePrediction() { return store.getBoolean("notePrediction", labels()); }

    /** Read whether note strikes and sustains are highlighted. */
    boolean noteHighlight() { return store.getBoolean("noteHighlight", labels()); }

    /** Save whether note strikes and sustains are highlighted. */
    void noteHighlight(boolean enabled) { store.edit().putBoolean("noteHighlight", enabled).apply(); }

    /** Apply one value to all display aids and choose the matching fingering level. */
    void allVisualAids(boolean enabled) {
        store.edit().putBoolean("countIn", enabled).putBoolean("labels", enabled)
                .putBoolean("noteHighlight", enabled).putBoolean("focus", enabled)
                .putBoolean("visualBeatPulse", enabled).putString("fingering", enabled ? "all" : "off").apply();
    }

    /** Read the preferred lesson display, defaulting to the falling-note roll. */
    boolean sheetMusicPreferred() { return store.getBoolean("sheet_music_preferred", false); }

    /**
     * Save the explicit display choice independently of the current piece.
     * @param preferred whether to show notation whenever the piece supports it
     */
    void sheetMusicPreferred(boolean preferred) {
        store.edit().putBoolean("sheet_music_preferred", preferred).apply();
    }

    /** Return whether to show the silent beat dial for catalog scores. */
    boolean visualBeatPulse() { return store.getBoolean("visualBeatPulse", false); }

    /**
     * Persist the optional visual beat dial.
     * @param enabled whether the dial should be visible when score timing exists
     */
    void visualBeatPulse(boolean enabled) { store.edit().putBoolean("visualBeatPulse", enabled).apply(); }

    /** Read whether the keyboard follows the practice track. */
    boolean focus() { return store.getBoolean("focus", false); }

    /** Save whether the keyboard follows the practice track. */
    void focus(boolean enabled) { store.edit().putBoolean("focus", enabled).apply(); }

    /** Return whether guided practice should start the microphone. */
    boolean microphone() { return "microphone".equals(input()); }

    /** Read the selected input, falling back to the legacy microphone toggle. */
    String input() {
        String fallback = store.getBoolean("microphone", true) ? "microphone" : "screen";
        return store.getString("practiceInput", fallback);
    }

    /** Save the selected microphone, screen or MIDI input. */
    void input(String value) { store.edit().putString("practiceInput", value).apply(); }

    /** Return whether practice uses a USB MIDI instrument. */
    boolean midi() { return "midi".equals(input()); }

    /** Return whether a fresh practice attempt starts with a count-in. */
    boolean countIn() { return store.getBoolean("countIn", true); }

    /** Save the count-in preference for the next attempt. */
    void countIn(boolean enabled) { store.edit().putBoolean("countIn", enabled).apply(); }

    /** Read whether practice continues at tempo when a note is missed. */
    boolean continuous() { return store.getBoolean("continuous", false); }

    /** Persist whether practice continues at tempo. */
    void continuous(boolean enabled) { store.edit().putBoolean("continuous", enabled).apply(); }

    /** Audio mixer channels and their stable keys in local preferences. */
    enum Channel {
        BACKING("backing", "mute_accompaniment", 100, false),
        GUIDE("guide", "mute_your_part", 100, false),
        METRONOME("metronome", "mute_metronome", 50, true);

        final String key;
        final String muteLabel;
        final int defaultVolume;
        final boolean defaultMuted;

        /**
         * Set the persisted key, localized mute label and defaults for a channel.
         * @param key preference key for the volume percentage
         * @param muteLabel translation key for the mute button
         * @param defaultVolume initial volume percentage
         * @param defaultMuted initial mute state
         */
        Channel(String key, String muteLabel, int defaultVolume, boolean defaultMuted) {
            this.key = key;
            this.muteLabel = muteLabel;
            this.defaultVolume = defaultVolume;
            this.defaultMuted = defaultMuted;
        }
    }

    /** Return the slider percentage for the requested channel. */
    int volume(Channel channel) { return store.getInt(channel.key, channel.defaultVolume); }

    /** Save a channel slider percentage without changing its mute state. */
    void volume(Channel channel, int percent) { store.edit().putInt(channel.key, percent).apply(); }

    /** Return whether the requested channel is muted. */
    boolean muted(Channel channel) { return store.getBoolean(channel.key + "Muted", channel.defaultMuted); }

    /** Save the channel mute state without moving the slider. */
    void muted(Channel channel, boolean muted) { store.edit().putBoolean(channel.key + "Muted", muted).apply(); }

    /** Return effective linear gain, including mute, for the chosen channel. */
    float gain(Channel channel) { return muted(channel) ? 0 : volume(channel) / 100f; }

    /** Return effective gain for practice audio or its accompaniment. */
    float gain(boolean backing) { return gain(backing ? Channel.BACKING : Channel.GUIDE); }

    /**
     * Look up the highest score for one song, arrangement and tempo.
     * @param attemptKey stable identifier for the scored lesson configuration
     * @param maximum number of possible points for the current arrangement
     * @return highest score, or -1 if no comparable attempt is saved
     */
    int bestScore(String attemptKey, int maximum) {
        String key = PracticeBestScores.PREFIX + attemptKey + "/" + maximum;
        return store.getInt(key, -1);
    }

    /**
     * Remember a completed attempt when it improves on the previous score.
     * @param attemptKey stable identifier for the scored lesson configuration
     * @param points earned points
     * @param maximum possible points in the attempt
     * @return whether this attempt set a record
     */
    boolean saveBestScore(String attemptKey, int points, int maximum) {
        String key = PracticeBestScores.PREFIX + attemptKey + "/" + maximum;
        synchronized (BEST_SCORE_LOCK) {
            if (points <= bestScore(attemptKey, maximum)) return false;
            store.edit().putInt(key, points).apply();
        }
        return true;
    }

    /**
     * Snapshot personal records for a portable backup, including records without attempts.
     * @param context app context with access to original local files
     * @return validated portable score entries
     * @throws JSONException if the snapshot cannot be encoded
     * @throws IOException if original music needed for a legacy record cannot be read
     */
    JSONArray exportBestScores(Context context) throws JSONException, IOException {
        return exportBestScores(context, snapshotBestScores());
    }

    /** @return an independent snapshot of preferences before a result updates its record */
    Map<String, ?> snapshotBestScores() {
        return store.getAll();
    }

    /**
     * Convert a saved snapshot to portable records on a worker thread.
     * @param context app context with access to local music
     * @param snapshot preferences captured before a result may have changed them
     * @return validated portable score entries
     * @throws JSONException if the records cannot be encoded
     * @throws IOException if a legacy record's original file cannot be read
     */
    JSONArray exportBestScores(Context context, Map<String, ?> snapshot) throws JSONException, IOException {
        Map<String, JSONArray> scores = new LinkedHashMap<>();
        Map<String, NativeLocalMusic.Piece> pieces = new HashMap<>();
        boolean indexedLocalMusic = false;
        for (Map.Entry<String, ?> preference : snapshot.entrySet()) {
            JSONArray entry = PracticeBestScores.encode(preference.getKey(), preference.getValue());
            if (entry == null) continue;
            JSONArray key = entry.getJSONArray(0);
            String pieceId = key.getString(0);
            if (pieceId.startsWith("local:") && !pieceId.startsWith("local:sha256-")) {
                if (!indexedLocalMusic) {
                    for (NativeLocalMusic.Piece piece : NativeLocalMusic.list(context)) pieces.put(piece.id(), piece);
                    indexedLocalMusic = true;
                }
                NativeLocalMusic.Piece piece = pieces.get(pieceId);
                if (piece != null) key.put(0, piece.resolveRecordId());
            }
            String id = PracticeBestScores.preferenceKey(entry);
            JSONArray current = scores.get(id);
            if (current == null || current.getInt(1) < entry.getInt(1)) scores.put(id, entry);
        }
        JSONArray records = new JSONArray();
        for (JSONArray entry : scores.values()) records.put(entry);
        return records;
    }

    /**
     * Merge the higher of local and imported points for each validated record.
     * The lock covers the comparison and update so a newly played record cannot be overwritten by an import.
     * @param records validated portable entries
     * @return number of new or improved records
     * @throws JSONException if an entry is malformed
     * @throws IOException if the preference write fails
     */
    int mergeBestScores(JSONArray records) throws JSONException, IOException {
        if (records.length() == 0) return 0;
        synchronized (BEST_SCORE_LOCK) {
            SharedPreferences.Editor editor = store.edit();
            int improved = 0;
            for (int index = 0; index < records.length(); index++) {
                JSONArray entry = records.getJSONArray(index);
                String key = PracticeBestScores.preferenceKey(entry);
                int points = entry.getInt(1);
                if (points <= store.getInt(key, -1)) continue;
                editor.putInt(key, points);
                improved++;
            }
            if (!editor.commit()) throw new IOException("Could not save personal records");
            return improved;
        }
    }
}
