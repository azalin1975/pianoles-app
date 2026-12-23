package nl.pianoles.nativepreview;

import android.content.Context;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** Store versioned practice attempts as atomic, app-private records. */
final class NativePracticeHistory {
    private static final long CHECKPOINT_MS = 10_000;

    private final File directory;
    private final String sessionId = UUID.randomUUID().toString();
    private final Function<Boolean, Map<String, Object>> snapshot;
    private Map<String, Object> attempt;
    private long sessionStartedAt;
    private long activeSince = -1;
    private long activeMs;
    private long nextCheckpoint;

    /**
     * Bind history to the current lesson's numeric results.
     * @param context app context exposing private storage
     * @param snapshot provider of the current attempt's score and timing
     */
    NativePracticeHistory(Context context, Function<Boolean, Map<String, Object>> snapshot) {
        directory = directory(context);
        this.snapshot = snapshot;
    }

    /**
     * Start or resume an attempt after the input and countdown are ready.
     * @param lesson piece, arrangement and timing context captured on the first frame
     * @param tempo playback multiplier
     * @param continuous whether the lesson runs without waiting
     * @param input selected practice input
     */
    void resume(Map<String, Object> lesson, double tempo, boolean continuous, String input) {
        if (activeSince >= 0 || lesson == null) return;
        if (attempt == null) {
            long startedAt = System.currentTimeMillis();
            if (sessionStartedAt == 0) sessionStartedAt = startedAt;
            attempt = new LinkedHashMap<>(lesson);
            attempt.put("schema", 1);
            attempt.put("tempo", tempo);
            attempt.put("mode", continuous ? "continuous" : "guided");
            attempt.put("input", input);
            attempt.put("id", UUID.randomUUID().toString());
            attempt.put("sessionId", sessionId);
            attempt.put("startedAt", startedAt);
            attempt.put("sessionStartedAt", sessionStartedAt);
            activeMs = 0;
        }
        activeSince = SystemClock.uptimeMillis();
        save(false);
    }

    /** Persist the latest observations periodically while keeping the attempt active. */
    void checkpoint() {
        if (activeSince >= 0 && SystemClock.uptimeMillis() >= nextCheckpoint) save(false);
    }

    /** Freeze active time and persist a checkpoint while leaving the attempt resumable. */
    void pause() {
        if (activeSince < 0) return;
        activeMs += SystemClock.uptimeMillis() - activeSince;
        activeSince = -1;
        save(false);
    }

    /**
     * Persist the last state before discarding or replacing the active attempt.
     * @param completed whether the exercise reached its end
     * @return the finished attempt ID, or null if no attempt was active
     */
    String finish(boolean completed) {
        if (attempt == null) return null;
        String id = (String) attempt.get("id");
        save(completed);
        activeSince = -1;
        attempt = null;
        return id;
    }

    /**
     * Atomically replace the attempt's last known state, leaving other attempts intact.
     * An unfinished checkpoint remains an aborted attempt if the process exits.
     * @param completed whether this is the final result of a full attempt
     */
    private void save(boolean completed) {
        long now = SystemClock.uptimeMillis();
        long elapsed = activeSince < 0 ? 0 : now - activeSince;
        Map<String, Object> row = new LinkedHashMap<>(attempt);
        row.put("status", completed ? "completed" : "aborted");
        row.put("updatedAt", System.currentTimeMillis());
        row.put("activeMs", activeMs + elapsed);
        row.putAll(snapshot.apply(completed));
        nextCheckpoint = now + CHECKPOINT_MS;
        try {
            writeRecord(directory, new JSONObject(row), false);
        } catch (IOException | RuntimeException error) {
            Log.w("PianoLesHistory", "Could not save practice history", error);
        }
    }

    /**
     * Resolve the private directory shared by practice and backup operations.
     * @param context Android app context
     * @return history directory
     */
    static File directory(Context context) {
        return new File(context.getFilesDir(), "practice-history");
    }

    /**
     * Atomically save a record, serializing writes from playback and imports.
     * @param directory application-private history directory
     * @param row validated record containing a safe attempt identifier
     * @param onlyNew whether to preserve existing attempts
     * @return whether a record was written
     * @throws IOException if the record could not be persisted
     */
    static synchronized boolean writeRecord(File directory, JSONObject row, boolean onlyNew) throws IOException {
        FileOutputStream stream = null;
        File path = new File(directory, row.optString("id") + ".json");
        AtomicFile file = new AtomicFile(path);
        if (onlyNew && path.exists()) return false;
        try {
            if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
                throw new IOException("Could not create practice history directory");
            }
            stream = file.startWrite();
            stream.write(row.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
            return true;
        } catch (IOException | RuntimeException error) {
            if (stream != null) file.failWrite(stream);
            throw error;
        }
    }

    /**
     * Read one record without racing an atomic write of the same record.
     * @param path existing attempt file
     * @return UTF-8 JSON bytes
     * @throws IOException if the file cannot be read
     */
    static synchronized byte[] readRecord(File path) throws IOException {
        return new AtomicFile(path).readFully();
    }
}
