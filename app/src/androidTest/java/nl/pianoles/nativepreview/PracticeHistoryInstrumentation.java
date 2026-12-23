package nl.pianoles.nativepreview;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Exercise native practice history against real Android storage in an isolated directory. */
public final class PracticeHistoryInstrumentation extends Instrumentation {
    /**
     * Start the test on the instrumentation worker rather than the app UI thread.
     * @param arguments arguments supplied by the Android test launcher
     */
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    /** Run the storage round trip and report its outcome to the Android test harness. */
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        result.putString("class", getClass().getName());
        result.putString("test", "practiceHistoryRoundTrip");
        result.putInt("numtests", 1);
        result.putInt("current", 1);
        sendStatus(1, result);
        try {
            runRoundTrip();
            result.putString("stream", "\nPractice history round trip passed.\n");
            sendStatus(0, result);
        } catch (Exception | AssertionError error) {
            result.putString("stack", android.util.Log.getStackTraceString(error));
            sendStatus(-2, result);
        }
        finish(Activity.RESULT_OK, new Bundle());
    }

    /**
     * Export real attempts and restore them to a fresh native history store.
     * @throws IOException if the test cannot read or write its temporary files
     * @throws JSONException if a persisted backup is malformed
     */
    private void runRoundTrip() throws IOException, JSONException {
        File root = Files.createTempDirectory(getTargetContext().getCacheDir().toPath(), "history-test").toFile();
        try {
            Context source = localContext(new File(root, "source"));
            Context target = localContext(new File(root, "restored"));
            File backupFile = new File(root, "export.json");
            Uri backup = Uri.fromFile(backupFile);
            check(PracticeHistoryTransfer.exportTo(target, backup).attempts.length() == 0, "Empty history should export successfully");
            check(PracticeHistoryTransfer.read(target, backup).attempts.length() == 0, "Empty backup was invalid");
            check(PracticeHistoryTransfer.merge(target, PracticeHistoryTransfer.read(target, backup).attempts) == 0,
                    "Empty backup imported unexpected records");

            recordAttempts(source, backup);
            check(PracticeHistoryTransfer.exportTo(source, backup).attempts.length() == 2, "Expected two saved attempts");
            JSONArray attempts = PracticeHistoryTransfer.read(target, backup).attempts;
            verifyPersonalRecords(source, target, backup);
            JSONObject completed = find(attempts, "completed");
            JSONObject aborted = find(attempts, "aborted");
            check(completed.getString("sessionId").equals(aborted.getString("sessionId")), "Session identity changed");
            check(completed.getLong("sessionStartedAt") == aborted.getLong("sessionStartedAt"), "Session start changed");
            check(completed.getInt("points") == 1 && completed.getInt("maximum") == 1, "Score was lost");
            check(completed.getDouble("tempo") == .5 && completed.getString("handMode").equals("right")
                    && completed.getInt("phraseIndex") == 2 && completed.getString("input").equals("screen")
                    && completed.getString("mode").equals("guided") && completed.getString("pieceId").equals("vader-jacob"),
                    "Guided settings or identity were lost");
            check(completed.getJSONArray("measures").getJSONArray(0).getInt(0) == 5, "Measure link was lost");
            JSONObject timing = completed.getJSONObject("timing");
            check(timing.getInt("onTime") == 1 && timing.getInt("extra") == 1, "Timing totals changed");
            JSONArray strikes = timing.getJSONArray("guidedAttacks");
            check(strikes.length() == 2 && strikes.getJSONArray(0).getInt(2) == 150
                    && strikes.getJSONArray(1).getInt(2) == 30, "Repeat timing was lost");
            check(aborted.getString("mode").equals("continuous") && aborted.getString("input").equals("microphone")
                    && aborted.getDouble("tempo") == 2.5 && aborted.isNull("phraseIndex"), "Continuous settings were lost");
            JSONObject partial = aborted.getJSONObject("timing");
            check(partial.getInt("assessed") == 2 && partial.getInt("missed") == 1,
                    "Aborted attempt counted future notes or lost a measured note");
            check(partial.getJSONArray("attacks").getJSONArray(1).isNull(2), "Missed timing offset must be null");

            check(PracticeHistoryTransfer.merge(target, attempts) == 2, "Fresh restore did not add both attempts");
            check(PracticeHistoryTransfer.merge(target, attempts) == 0, "Restoring twice duplicated attempts");
            completed.put("title", "Conflicting title");
            check(PracticeHistoryTransfer.merge(target, attempts) == 0, "Conflicting restore added a duplicate");
            Uri restored = Uri.fromFile(new File(root, "restored.json"));
            check(PracticeHistoryTransfer.exportTo(target, restored).attempts.length() == 2, "Restored export changed record count");
            JSONArray reexport = PracticeHistoryTransfer.read(target, restored).attempts;
            check(!find(reexport, "completed").getString("title").equals("Conflicting title"), "Import replaced local data");
            check(find(reexport, "aborted").toString().equals(aborted.toString()), "Partial record changed after restore");
            verifyRejectedBackups(target, root, attempts);
            verifyFullBackup(source, target, backup);
        } finally {
            getTargetContext().deleteSharedPreferences(root.getName() + "-source-native_lesson");
            getTargetContext().deleteSharedPreferences(root.getName() + "-restored-native_lesson");
            removeTree(root);
        }
    }

    /**
     * Record guided and continuous activity through the production history writer.
     * @param source context with isolated history storage
     * @param backup temporary document URI used for pause checks
     * @throws IOException on storage failure
     * @throws JSONException on invalid output
     */
    private void recordAttempts(Context source, Uri backup) throws IOException, JSONException {
        ScoreNote note = new ScoreNote(0, .2, 60);
        PracticeTimeline timeline = new PracticeTimeline(Collections.singletonList(note));
        PerformanceAttempt continuous = new PerformanceAttempt(Arrays.asList(note,
                new ScoreNote(1, .2, 62), new ScoreNote(5, .2, 64)), 2.5, null);
        Map<String, Object> lesson = new LinkedHashMap<>();
        lesson.put("pieceId", "vader-jacob");
        lesson.put("title", "Vader Jacob");
        lesson.put("handMode", "right");
        lesson.put("phraseIndex", 2);
        lesson.put("measures", Collections.singletonList(Arrays.asList(5, 0, 2000)));
        boolean[] timed = {false};
        NativePracticeHistory history = new NativePracticeHistory(source, completed -> {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("points", timed[0] ? continuous.points() : timeline.points());
            snapshot.put("maximum", timed[0] ? continuous.maximum() : timeline.possiblePoints());
            snapshot.put("timing", timed[0] ? continuous.timingSnapshot(2) : timeline.timingSnapshot());
            return snapshot;
        });
        history.resume(lesson, .5, false, "screen");
        timeline.advance(1.8, true);
        timeline.scoreAttack(62, .01, .5);
        timeline.scoreAttack(60, .15, .5);
        SystemClock.sleep(15);
        history.pause();
        PracticeHistoryTransfer.exportTo(source, backup);
        JSONObject paused = find(PracticeHistoryTransfer.read(source, backup).attempts, "aborted");
        long active = paused.getLong("activeMs");
        SystemClock.sleep(25);
        history.pause();
        PracticeHistoryTransfer.exportTo(source, backup);
        check(find(PracticeHistoryTransfer.read(source, backup).attempts, "aborted").getLong("activeMs") == active,
                "Pausing twice charged inactive time");
        history.resume(lesson, .5, false, "screen");
        timeline.scoreAttack(60, .03, .5);
        check(timeline.accept(note, Collections.singleton(60)), "Guided target was not accepted");
        history.finish(true);
        PracticeHistoryTransfer.exportTo(source, backup);
        JSONObject finished = find(PracticeHistoryTransfer.read(source, backup).attempts, "completed");
        check(finished.getString("id").equals(paused.getString("id")) && finished.getLong("activeMs") >= active,
                "Resuming replaced the attempt or lost active time");

        timed[0] = true;
        lesson.put("handMode", "one");
        lesson.put("phraseIndex", JSONObject.NULL);
        history.resume(lesson, 2.5, true, "microphone");
        continuous.attack(60, 0);
        history.finish(false);
    }

    /**
     * Validate bad files before allowing any history writes.
     * @param target restored history context
     * @param root isolated temporary directory
     * @param attempts valid attempts used to construct mixed input
     * @throws IOException on a test file error
     * @throws JSONException when constructing a fixture fails
     */
    private void verifyRejectedBackups(Context target, File root, JSONArray attempts) throws IOException, JSONException {
        JSONObject first = attempts.getJSONObject(0);
        JSONArray duplicate = new JSONArray().put(first).put(first);
        JSONArray unsafe = new JSONArray().put(first).put(new JSONObject(first.toString()).put("id", "../escape"));
        JSONArray badTiming = new JSONArray().put(new JSONObject(first.toString()).put("timing", new JSONObject()));
        for (JSONArray records : Arrays.asList(duplicate, unsafe, badTiming)) {
            JSONObject fixture = new JSONObject().put("format", "pianoles-practice-history")
                    .put("version", 1).put("attempts", records);
            File path = new File(root, "invalid.json");
            Files.write(path.toPath(), fixture.toString().getBytes(StandardCharsets.UTF_8));
            try {
                PracticeHistoryTransfer.read(target, Uri.fromFile(path));
                throw new AssertionError("Invalid backup was accepted");
            } catch (JSONException expected) {
                // Reading rejected the document before the merge step.
            }
        }
    }

    /**
     * Find the attempt by lifecycle status independent of file order.
     * @param attempts exported records
     * @param status desired status
     * @return matching record
     * @throws JSONException if the record is missing
     */
    private static JSONObject find(JSONArray attempts, String status) throws JSONException {
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject row = attempts.getJSONObject(index);
            if (status.equals(row.getString("status"))) return row;
        }
        throw new JSONException("Missing " + status + " attempt");
    }

    /**
     * Round-trip existing records and merge them without lowering a newer score.
     * @param source isolated original history and preferences
     * @param target isolated recovery destination
     * @param backup document used for export and import
     * @throws IOException if a test document or preference write fails
     * @throws JSONException if the portable export is invalid
     */
    private void verifyPersonalRecords(Context source, Context target, Uri backup) throws IOException, JSONException {
        String phrase = "vader-jacob/phrase/2/RIGHT/0.5";
        String piece = "vader-jacob/ONE_HAND/1.0";
        NativePreferences original = new NativePreferences(source);
        NativePreferences restored = new NativePreferences(target);

        original.saveBestScore(phrase, 1, 1);
        original.saveBestScore(piece, 3, 10);
        restored.saveBestScore(piece, 7, 10);
        PracticeHistoryTransfer.exportTo(source, backup);
        JSONArray scores = PracticeHistoryTransfer.read(target, backup).bestScores;
        check(scores.length() == 2, "Export omitted an existing personal record");
        check(restored.mergeBestScores(scores) == 1, "Import did not distinguish new and stronger local scores");
        check(restored.bestScore(phrase, 1) == 1, "Import lost the phrase's gold score");
        check(restored.bestScore(piece, 10) == 7, "Import lowered the existing record");
        check(restored.mergeBestScores(scores) == 0, "Repeated import changed the records");
    }

    /**
     * Round-trip settings and an original while preserving destination history and deduplicating retries.
     * @param source isolated source installation
     * @param target isolated destination installation
     * @param document temporary backup URI
     */
    private void verifyFullBackup(Context source, Context target, Uri document) throws IOException, JSONException {
        byte[] midi = {77, 84, 104, 100, 0, 0, 0, 6, 0, 0, 0, 1, 0, 96,
                77, 84, 114, 107, 0, 0, 0, 12, 0, (byte) 144, 60, 100, 96, (byte) 128, 60, 0, 0, (byte) 255, 47, 0};
        NativeLocalMusic.Piece original = NativeLocalMusic.restore(source, "My exercise", "MIDI", midi, .5);
        NativePreferences preferences = new NativePreferences(source);
        preferences.song(original.id());
        preferences.input("screen");
        preferences.speedIndex(4);
        preferences.fingering("key");
        preferences.muted(NativePreferences.Channel.GUIDE, true);
        preferences.volume(NativePreferences.Channel.GUIDE, 35);
        preferences.markTourSeen();
        source.getSharedPreferences("native_lesson", Context.MODE_PRIVATE).edit().putString("language", "fr").apply();

        PracticeHistoryTransfer.exportTo(source, document, true, false);
        PracticeHistoryTransfer.Backup settingsOnly = PracticeHistoryTransfer.read(target, document);
        check(settingsOnly.settings != null && settingsOnly.music == null, "Settings-only backup included music");
        check(FullAppBackup.restoreMusic(target, new JSONArray(), settingsOnly.settings.getString("song")) == null,
                "Missing local original was selected");

        PracticeHistoryTransfer.exportTo(source, document, true, true);
        PracticeHistoryTransfer.Backup full = PracticeHistoryTransfer.read(target, document);
        check(full.music.length() == 1 && full.attempts.length() == 2, "Full backup omitted music or history");
        String selection = FullAppBackup.restoreMusic(target, full.music, full.settings.getString("song"));
        FullAppBackup.restoreSettings(target, full.settings, selection);
        NativePreferences restored = new NativePreferences(target);
        check(selection.equals(restored.song()) && restored.speed() == 2 && restored.input().equals("screen")
                && restored.fingering().equals("key") && restored.tourSeen()
                && restored.muted(NativePreferences.Channel.GUIDE)
                && restored.volume(NativePreferences.Channel.GUIDE) == 35
                && "fr".equals(nl.pianoles.AppLanguage.preference(target)), "Settings did not survive restore");
        check(selection.equals(FullAppBackup.restoreMusic(target, full.music, full.settings.getString("song"))),
                "Repeated restore changed the restored music selection");
        java.util.List<NativeLocalMusic.Piece> library = NativeLocalMusic.list(target);
        check(library.size() == 1 && Arrays.equals(midi, Files.readAllBytes(library.get(0).original().toPath())),
                "Original music was changed or duplicated");
    }

    /**
     * Isolate the private files and preferences while using the real Android document resolver.
     * @param directory isolated files root
     * @return test context
     */
    private Context localContext(File directory) {
        return new ContextWrapper(getTargetContext()) {
            /** Return the temporary files root for this test context. */
            @Override
            public File getFilesDir() { return directory; }

            /**
             * Scope preferences to this temporary source or destination.
             * @param name original app preference name
             * @param mode Android file access mode
             * @return isolated preferences backed by Android storage
             */
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences(directory.getParentFile().getName() + "-" + directory.getName()
                        + "-" + name, mode);
            }
        };
    }

    /**
     * Remove only the files created under the temporary test root.
     * @param path exclusive test directory or file
     * @throws IOException if cleanup fails
     */
    private static void removeTree(File path) throws IOException {
        File[] entries = path.listFiles();
        if (entries != null) for (File entry : entries) removeTree(entry);
        Files.deleteIfExists(path.toPath());
    }

    /**
     * Fail the instrumentation with a concrete invariant when a condition is false.
     * @param condition tested invariant
     * @param message diagnostic if it fails
     */
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
