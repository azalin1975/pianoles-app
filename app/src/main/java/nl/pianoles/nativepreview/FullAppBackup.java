package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Pattern;

/** Translate native storage to and from the portable settings and optional music sections. */
final class FullAppBackup {
    static final int MAX_DOCUMENT_BYTES = 24 * 1024 * 1024;
    private static final int MAX_MUSIC_BYTES = 16 * 1024 * 1024;
    private static final Pattern HASH = Pattern.compile("local:sha256-[a-f0-9]{64}");
    private static final Pattern SONG = Pattern.compile("[a-z0-9][a-z0-9-]{0,127}");
    private static final String[] HANDS = {"1", "2", "full"};
    private static final String[] OPTIONAL_VISUAL_FLAGS = {"visualBeatPulse", "notePrediction", "noteHighlight"};
    private static final String[] FLAGS = {"countIn", "continuousPractice", "keyboardFocus",
            "noteLabels", "sheetMusicPreferred", "tourSeen"};

    /** Keep backup conversion independent of any activity or view. */
    private FullAppBackup() {}

    /**
     * Capture persisted choices in the same representation as web settings.
     * @param context owner of app-private preferences and originals
     * @return validated portable settings, with a content identifier for any selected original
     */
    static JSONObject settings(Context context) throws IOException, JSONException {
        NativePreferences preferences = new NativePreferences(context);
        String song = preferences.song();
        JSONObject settings = new JSONObject();
        if (song.startsWith("local:")) {
            String localId = song;
            song = null;
            for (NativeLocalMusic.Piece piece : NativeLocalMusic.list(context)) {
                if (piece.id().equals(localId)) {
                    song = piece.resolveRecordId();
                    break;
                }
            }
        }
        settings.put("song", song == null ? JSONObject.NULL : song);
        settings.put("language", nl.pianoles.AppLanguage.preference(context));
        settings.put("tourSeen", preferences.tourSeen());
        settings.put("hands", HANDS[preferences.mode().ordinal()]);
        settings.put("speed", preferences.speed());
        settings.put("practiceInput", preferences.input());
        settings.put("fingering", preferences.fingering());
        settings.put("countIn", preferences.countIn());
        settings.put("continuousPractice", preferences.continuous());
        settings.put("keyboardFocus", preferences.focus());
        settings.put("noteLabels", preferences.labels());
        settings.put("sheetMusicPreferred", preferences.sheetMusicPreferred());
        settings.put("visualBeatPulse", preferences.visualBeatPulse());
        settings.put("notePrediction", preferences.notePrediction());
        settings.put("noteHighlight", preferences.noteHighlight());
        for (NativePreferences.Channel channel : NativePreferences.Channel.values()) {
            settings.put(channel.key + "Volume", new JSONObject().put("volume", preferences.volume(channel))
                    .put("muted", preferences.muted(channel)));
        }
        validateSettings(settings);
        return settings;
    }

    /**
     * Validate the complete settings section before offering confirmation.
     * @param settings portable settings object from a backup
     * @throws JSONException if a field is invalid or missing
     */
    static void validateSettings(JSONObject settings) throws JSONException {
        Object song = settings.get("song");
        if (song != JSONObject.NULL && (!(song instanceof String)
                || (!SONG.matcher((String) song).matches() && !HASH.matcher((String) song).matches()))) {
            throw new JSONException("Invalid backup selection");
        }
        if (!oneOf(settings.get("language"), "system", "en", "nl", "de", "fr", "es")
                || !oneOf(settings.get("hands"), HANDS)
                || !oneOf(settings.get("practiceInput"), "microphone", "screen", "midi")
                || !oneOf(settings.get("fingering"), "off", "key", "all")
                || speedIndex(settings.get("speed")) < 0) throw new JSONException("Invalid backup settings");
        for (String flag : OPTIONAL_VISUAL_FLAGS) {
            if (settings.has(flag) && !(settings.get(flag) instanceof Boolean)) {
                throw new JSONException("Invalid optional backup setting flag");
            }
        }
        for (String flag : FLAGS) {
            if (!(settings.get(flag) instanceof Boolean)) throw new JSONException("Invalid backup flag");
        }
        for (NativePreferences.Channel channel : NativePreferences.Channel.values()) {
            JSONObject value = settings.getJSONObject(channel.key + "Volume");
            Object volume = value.get("volume");
            if (!(volume instanceof Number) || ((Number) volume).intValue() < 0 || ((Number) volume).intValue() > 100
                    || ((Number) volume).doubleValue() != ((Number) volume).intValue()
                    || !(value.get("muted") instanceof Boolean)) throw new JSONException("Invalid backup mixer setting");
        }
    }

    /** Return whether an imported JSON value is one of the exact supported string values. */
    private static boolean oneOf(Object value, String... values) {
        return Arrays.asList(values).contains(value);
    }

    /** Return the index of a supported numeric tempo multiplier, or minus one. */
    private static int speedIndex(Object value) {
        if (!(value instanceof Number)) return -1;
        double tempo = ((Number) value).doubleValue();
        for (int index = 0; index < NativePreferences.SPEEDS.length; index++) {
            if (tempo == NativePreferences.SPEEDS[index]) return index;
        }
        return -1;
    }

    /**
     * Save confirmed settings in a single preference transaction.
     * @param context app-private settings owner
     * @param settings previously validated settings
     * @param song destination selection, or null to keep the current piece
     */
    static void restoreSettings(Context context, JSONObject settings, String song) throws IOException, JSONException {
        SharedPreferences.Editor editor = context.getSharedPreferences("native_lesson", Context.MODE_PRIVATE).edit();
        if (song != null) editor.putString("song", song);
        editor.putString("language", settings.getString("language"));
        editor.putBoolean("tourSeen", settings.getBoolean("tourSeen"));
        int mode = Arrays.asList(HANDS).indexOf(settings.getString("hands"));
        editor.putString("mode", PracticeMode.values()[mode].name());
        editor.putInt("speed", speedIndex(settings.get("speed")));
        editor.putString("practiceInput", settings.getString("practiceInput"));
        editor.putString("fingering", settings.getString("fingering"));
        editor.putBoolean("countIn", settings.getBoolean("countIn"));
        editor.putBoolean("continuous", settings.getBoolean("continuousPractice"));
        editor.putBoolean("focus", settings.getBoolean("keyboardFocus"));
        editor.putBoolean("labels", settings.getBoolean("noteLabels"));
        editor.putBoolean("sheet_music_preferred", settings.getBoolean("sheetMusicPreferred"));
        editor.putBoolean("visualBeatPulse", settings.optBoolean("visualBeatPulse"));
        editor.putBoolean("notePrediction", settings.optBoolean("notePrediction", settings.getBoolean("noteLabels")));
        editor.putBoolean("noteHighlight", settings.optBoolean("noteHighlight", settings.getBoolean("noteLabels")));
        for (NativePreferences.Channel channel : NativePreferences.Channel.values()) {
            JSONObject value = settings.getJSONObject(channel.key + "Volume");
            editor.putInt(channel.key, value.getInt("volume"));
            editor.putBoolean(channel.key + "Muted", value.getBoolean("muted"));
        }
        if (!editor.commit()) throw new IOException("Could not save restored settings");
    }

    /**
     * Encode the private originals and metadata for a portable backup.
     * @param context app storage owner
     * @return originals with content-derived record identifiers and unwrapped base64 data
     */
    static JSONArray music(Context context) throws IOException, JSONException {
        JSONArray files = new JSONArray();
        long total = 0;
        for (NativeLocalMusic.Piece piece : NativeLocalMusic.list(context)) {
            total += piece.original().length();
            if (total > MAX_MUSIC_BYTES) throw new IOException("Music backup is too large");
            double seconds = piece.duration();
            Object duration = Double.isFinite(seconds) ? seconds : JSONObject.NULL;
            byte[] data = Files.readAllBytes(piece.original().toPath());
            files.put(new JSONObject().put("id", contentId(data)).put("title", piece.title)
                    .put("type", piece.type).put("seconds", duration)
                    .put("data", Base64.encodeToString(data, Base64.NO_WRAP)));
        }
        return files;
    }

    /**
     * Verify original metadata, aggregate size and checksums before any destination writes.
     * @param files optional originals section from a full backup
     */
    static void validateMusic(JSONArray files) throws IOException, JSONException {
        int total = 0;
        for (int index = 0; index < files.length(); index++) {
            JSONObject file = files.getJSONObject(index);
            Object title = file.get("title");
            Object seconds = file.get("seconds");
            if (!(title instanceof String) || ((String) title).trim().isEmpty()
                    || !oneOf(file.get("type"), "MP3", "WAV", "MIDI")
                    || (seconds != JSONObject.NULL && (!(seconds instanceof Number)
                        || !Double.isFinite(((Number) seconds).doubleValue()) || ((Number) seconds).doubleValue() <= 0))
                    || !(file.get("data") instanceof String)) throw new JSONException("Invalid backup music");
            byte[] data = decode(file);
            total += data.length;
            if (total > MAX_MUSIC_BYTES || ("MIDI".equals(file.get("type")) && data.length > NativeMidiFile.MAX_BYTES)
                    || !contentId(data).equals(file.get("id"))) {
                throw new JSONException("Invalid backup music size or checksum");
            }
        }
    }

    /**
     * Merge originals without replacing an existing entry and resolve the selected piece.
     * Retrying after a storage failure skips originals already committed.
     * @param context private music library owner
     * @param files validated originals, possibly empty
     * @param selected portable catalog ID or content identifier, or null
     * @return a local selection identifier or null when the original is unavailable
     */
    static String restoreMusic(Context context, JSONArray files, String selected) throws IOException, JSONException {
        boolean localSelection = selected != null && HASH.matcher(selected).matches();
        if (files.length() == 0 && !localSelection) return selected;
        Map<String, String> originals = new HashMap<>();
        Map<String, String> selections = new HashMap<>();
        for (NativeLocalMusic.Piece piece : NativeLocalMusic.list(context)) {
            String id = piece.resolveRecordId();
            originals.put(musicKey(id, piece.title, piece.type), piece.id());
            selections.put(id, piece.id());
        }
        for (int index = 0; index < files.length(); index++) {
            JSONObject file = files.getJSONObject(index);
            String id = file.getString("id");
            String title = file.getString("title");
            String type = file.getString("type");
            String key = musicKey(id, title, type);
            if (originals.containsKey(key)) continue;
            NativeLocalMusic.Piece piece = NativeLocalMusic.restore(context, title, type, decode(file),
                    file.optDouble("seconds", Double.NaN));
            originals.put(key, piece.id());
            selections.put(id, piece.id());
        }
        return localSelection ? selections.get(selected) : selected;
    }

    /** Distinguish differently named imports of the same original without ambiguous delimiters. */
    private static String musicKey(String id, String title, String type) {
        return new JSONArray().put(id).put(title).put(type).toString();
    }

    /** Decode canonical, unwrapped base64 data, rejecting empty and malformed inputs. */
    private static byte[] decode(JSONObject file) throws JSONException {
        String encoded = file.getString("data");
        try {
            byte[] data = Base64.decode(encoded, Base64.NO_WRAP);
            if (data.length == 0 || !Base64.encodeToString(data, Base64.NO_WRAP).equals(encoded)) {
                throw new JSONException("Invalid backup music encoding");
            }
            return data;
        } catch (IllegalArgumentException error) {
            throw new JSONException("Invalid backup music encoding");
        }
    }

    /** Calculate the portable record identifier for the exact bytes in a backup. */
    private static String contentId(byte[] data) throws IOException {
        try {
            byte[] checksum = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder id = new StringBuilder("local:sha256-");
            for (byte value : checksum) {
                id.append(Character.forDigit((value & 0xff) >>> 4, 16));
                id.append(Character.forDigit(value & 15, 16));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 is unavailable", error);
        }
    }
}
