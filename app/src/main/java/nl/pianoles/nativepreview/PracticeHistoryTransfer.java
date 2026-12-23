package nl.pianoles.nativepreview;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Share the versioned practice-history JSON format with the web app. */
final class PracticeHistoryTransfer {
    private static final String FORMAT = "pianoles-practice-history";
    private static final int VERSION = 1;
    private static final int FULL_VERSION = 2;
    private static final Pattern ID = Pattern.compile("(?:[a-f0-9]{32}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})");
    private static final String[] COUNTS = {"onTime", "early", "late", "missed", "assessed", "extra"};
    private static final String[] COUNTER_FIELDS = {"startedAt", "sessionStartedAt", "updatedAt", "activeMs", "points", "maximum"};

    /** Hold validated attempts and personal records from a single backup. */
    static final class Backup {
        final JSONArray attempts;
        final JSONArray bestScores;
        final JSONObject settings;
        final JSONArray music;
        final Set<String> badges;
        final JSONObject lessonProgress;

        /**
         * Pair the attempt history with portable score entries.
         * @param attempts exercise history rows
         * @param bestScores portable personal record entries
         * @param settings portable settings, or null for a version-one backup
         * @param music optional library, or null when the user omitted it
         * @param badges optional earned badges, or null for older backups
         * @param lessonProgress optional course progress, or null for older backups
         */
        Backup(JSONArray attempts, JSONArray bestScores, JSONObject settings, JSONArray music, Set<String> badges,
                JSONObject lessonProgress) {
            this.attempts = attempts;
            this.bestScores = bestScores;
            this.settings = settings;
            this.music = music;
            this.badges = badges;
            this.lessonProgress = lessonProgress;
        }
    }

    /** Use only static backup operations. */
    private PracticeHistoryTransfer() {}

    /**
     * Write local attempts and personal records to the selected JSON document.
     * @param context app context with access to private storage and the document provider
     * @param destination user-selected output document
     * @return exported attempts and personal records for the status message
     * @throws IOException if storage or the destination cannot be accessed
     * @throws JSONException if a saved record is malformed
     */
    static Backup exportTo(Context context, Uri destination) throws IOException, JSONException {
        return exportTo(context, destination, false, false);
    }

    /**
     * Write a full backup or the legacy history-only export used by existing callers.
     * @param context app storage owner
     * @param destination user-selected output document
     * @param full whether to include preferences and other app state
     * @param includeMusic whether to include imported originals in a full backup
     * @return exported sections for the status message
     */
    static Backup exportTo(Context context, Uri destination, boolean full, boolean includeMusic)
            throws IOException, JSONException {
        JSONArray attempts = readAttempts(context);
        JSONArray bestScores = new NativePreferences(context).exportBestScores(context);
        JSONObject settings = full ? FullAppBackup.settings(context) : null;
        JSONArray music = full && includeMusic ? FullAppBackup.music(context) : null;
        Set<String> badges = full ? NativeBadges.reconcile(context, attempts, bestScores) : null;
        JSONObject lessonProgress = full ? NativeIntroProgress.snapshot(context) : null;
        JSONObject backup = new JSONObject().put("format", FORMAT).put("version", full ? FULL_VERSION : VERSION)
                .put("attempts", attempts).put("bestScores", bestScores);
        if (settings != null) backup.put("settings", settings);
        if (music != null) backup.put("music", music);
        if (badges != null) backup.put("badges", new JSONArray(badges));
        if (lessonProgress != null) backup.put("lessonProgress", lessonProgress);
        byte[] bytes = backup.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > FullAppBackup.MAX_DOCUMENT_BYTES) throw new IOException("Backup is too large");
        try (OutputStream stream = context.getContentResolver().openOutputStream(destination, "wt")) {
            if (stream == null) throw new IOException("Could not open the export document");
            stream.write(bytes);
        }
        return new Backup(attempts, bestScores, settings, music, badges, lessonProgress);
    }

    /**
     * Read the committed attempt files for a backup or progress report.
     * @param context application storage owner
     * @return all saved attempts
     * @throws IOException if a saved file cannot be read
     * @throws JSONException if a saved record is malformed
     */
    static JSONArray readAttempts(Context context) throws IOException, JSONException {
        File directory = NativePracticeHistory.directory(context);
        JSONArray attempts = new JSONArray();
        if (directory.exists()) {
            File[] files = directory.listFiles((parent, name) -> name.endsWith(".json"));
            if (files == null) throw new IOException("Could not list saved history");
            for (File file : files) {
                attempts.put(new JSONObject(new String(NativePracticeHistory.readRecord(file), StandardCharsets.UTF_8)));
            }
        }
        return attempts;
    }

    /**
     * Read and validate all records before making any changes to history.
     * @param context app context with access to the document provider
     * @param source user-selected JSON document
     * @return validated attempts and personal records for the confirmation screen
     * @throws IOException if the source cannot be read
     * @throws JSONException if the backup is malformed or unsupported
     */
    static Backup read(Context context, Uri source) throws IOException, JSONException {
        JSONObject backup;
        try (InputStream stream = context.getContentResolver().openInputStream(source);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (stream == null) throw new IOException("Could not open the backup");
            byte[] chunk = new byte[8192];
            int count;
            while ((count = stream.read(chunk)) != -1) {
                if (bytes.size() > FullAppBackup.MAX_DOCUMENT_BYTES - count) throw new IOException("Backup is too large");
                bytes.write(chunk, 0, count);
            }
            backup = new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()));
        }
        boolean full = numberEquals(backup.opt("version"), FULL_VERSION);
        if (!FORMAT.equals(backup.opt("format")) || (!full && !numberEquals(backup.opt("version"), VERSION))) {
            throw new JSONException("Unsupported practice history backup");
        }
        JSONArray attempts = backup.getJSONArray("attempts");
        Set<String> ids = new HashSet<>();
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject row = attempts.getJSONObject(index);
            validate(row);
            if (!ids.add(row.getString("id"))) throw new JSONException("Duplicate practice attempt");
        }
        JSONArray bestScores = backup.has("bestScores") ? backup.getJSONArray("bestScores") : new JSONArray();
        Set<String> recordKeys = new HashSet<>();
        for (int index = 0; index < bestScores.length(); index++) {
            String key = PracticeBestScores.preferenceKey(bestScores.getJSONArray(index));
            if (!recordKeys.add(key)) throw new JSONException("Duplicate personal record");
        }
        JSONObject settings = full ? backup.getJSONObject("settings") : null;
        JSONArray music = full && backup.has("music") ? backup.getJSONArray("music") : null;
        Set<String> badges = full && backup.has("badges") ? NativeBadges.validate(backup.getJSONArray("badges")) : null;
        JSONObject lessonProgress = full && backup.has("lessonProgress") ? backup.getJSONObject("lessonProgress") : null;
        if (settings != null) FullAppBackup.validateSettings(settings);
        if (music != null) FullAppBackup.validateMusic(music);
        if (lessonProgress != null) NativeIntroProgress.validate(lessonProgress);
        return new Backup(attempts, bestScores, settings, music, badges, lessonProgress);
    }

    /**
     * Save imported records that are absent locally. Retrying preserves already imported rows.
     * @param context app context with private history storage
     * @param attempts fully validated records
     * @return number of newly saved attempts
     * @throws IOException if storage fails
     * @throws JSONException if a record cannot be read
     */
    static int merge(Context context, JSONArray attempts) throws IOException, JSONException {
        File directory = NativePracticeHistory.directory(context);
        int added = 0;
        for (int index = 0; index < attempts.length(); index++) {
            if (NativePracticeHistory.writeRecord(directory, attempts.getJSONObject(index), true)) added++;
        }
        return added;
    }

    /**
     * Check the required version, identity, selection and timing payload of one attempt.
     * @param row parsed attempt
     * @throws JSONException if the record cannot be restored safely
     */
    private static void validate(JSONObject row) throws JSONException {
        Object phrase = row.opt("phraseIndex");
        Object piece = row.opt("pieceId");
        Object tempo = row.opt("tempo");
        if (!numberEquals(row.opt("schema"), VERSION) || !validId(row.opt("id")) || !validId(row.opt("sessionId"))
                || !(row.opt("title") instanceof String) || (piece != JSONObject.NULL && !(piece instanceof String))
                || !oneOf(row.opt("handMode"), "one", "two", "all", "right", "left", "both")
                || (phrase != JSONObject.NULL && !nonnegativeInteger(phrase))
                || (row.has("adaptive") && !(row.opt("adaptive") instanceof Boolean))
                || !(tempo instanceof Number) || !Double.isFinite(((Number) tempo).doubleValue())
                || ((Number) tempo).doubleValue() <= 0
                || !oneOf(row.opt("input"), "screen", "microphone", "midi")
                || !oneOf(row.opt("mode"), "guided", "continuous")
                || !oneOf(row.opt("status"), "completed", "aborted")) {
            throw new JSONException("Invalid practice attempt");
        }
        validateCounters(row, COUNTER_FIELDS);
        if (row.getLong("points") > row.getLong("maximum")) throw new JSONException("Invalid practice score");
        validateRows(row.getJSONArray("measures"), 3, false);
        JSONObject timing = row.getJSONObject("timing");
        validateCounters(timing, COUNTS);
        validateRows(timing.getJSONArray("attacks"), 3, true);
        validateRows(timing.getJSONArray("extraAttacks"), 2, false);
        if (timing.has("guidedAttacks")) validateRows(timing.getJSONArray("guidedAttacks"), 3, false);
    }

    /**
     * Validate nonnegative integer values without accepting numeric strings.
     * @param row record with named numeric fields
     * @param keys required field names
     * @throws JSONException when any field is missing or invalid
     */
    private static void validateCounters(JSONObject row, String[] keys) throws JSONException {
        for (String key : keys) {
            if (!nonnegativeInteger(row.opt(key))) throw new JSONException("Invalid practice counter");
        }
    }

    /**
     * Verify the packed integer arrays used for timing and measure positions.
     * @param rows packed data
     * @param width number of entries in each row
     * @param nullableOffset allow a missing offset for a missed note
     * @throws JSONException when a row has an invalid value or shape
     */
    private static void validateRows(JSONArray rows, int width, boolean nullableOffset) throws JSONException {
        for (int index = 0; index < rows.length(); index++) {
            JSONArray row = rows.getJSONArray(index);
            if (row.length() != width) throw new JSONException("Invalid practice timing row");
            for (int column = 0; column < width; column++) {
                Object value = row.get(column);
                if (nullableOffset && column == width - 1 && value == JSONObject.NULL) continue;
                if (!integer(value)) throw new JSONException("Invalid practice timing value");
            }
        }
    }

    /** @return whether the value uses one of the two generated attempt ID formats */
    private static boolean validId(Object value) {
        return value instanceof String && ID.matcher((String) value).matches();
    }

    /** @return whether the value is one of the given supported labels */
    private static boolean oneOf(Object value, String... labels) {
        for (String label : labels) if (label.equals(value)) return true;
        return false;
    }

    /** @return whether the value exactly matches the expected numeric version */
    private static boolean numberEquals(Object value, int expected) {
        return value instanceof Number && ((Number) value).doubleValue() == expected;
    }

    /** @return whether the value is a portable, nonnegative integer */
    private static boolean nonnegativeInteger(Object value) {
        return integer(value) && ((Number) value).doubleValue() >= 0;
    }

    /** @return whether the value is an integer within the common JSON precision range */
    private static boolean integer(Object value) {
        if (!(value instanceof Number)) return false;
        double number = ((Number) value).doubleValue();
        return Math.abs(number) <= 9_007_199_254_740_991d && number == Math.rint(number);
    }
}
