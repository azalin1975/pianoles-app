package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Share persisted lesson completion and reading position with portable app backups. */
final class NativeIntroProgress {
    private static final String STORAGE = "pianoles-intro-lessons";
    private static final String STEP_SUFFIX = ":step";
    private static final Pattern LESSON_ID = Pattern.compile("intro-[a-z0-9][a-z0-9-]{0,121}");

    /** Use static operations on the existing course preferences. */
    private NativeIntroProgress() {}

    /**
     * Open the existing store without moving progress or invitation settings.
     * @param context app context that owns course preferences
     * @return the local course preferences
     */
    static SharedPreferences storage(Context context) {
        return context.getSharedPreferences(STORAGE, Context.MODE_PRIVATE);
    }

    /**
     * Derive the existing reading-position key for a lesson.
     * @param id stable lesson identifier
     * @return preference key for the zero-based step
     */
    static String stepKey(String id) { return id + STEP_SUFFIX; }

    /**
     * Mark a lesson complete independently of its reading position.
     * @param context app context that owns course preferences
     * @param id stable lesson identifier
     */
    static synchronized void complete(Context context, String id) {
        storage(context).edit().putBoolean(id, true).apply();
    }

    /**
     * Save the instruction that the learner just opened.
     * @param store local course preferences
     * @param id stable lesson identifier
     * @param step zero-based step index
     */
    static synchronized void saveStep(SharedPreferences store, String id, int step) {
        store.edit().putInt(stepKey(id), step).apply();
    }

    /**
     * Collect course progress without exposing other course preferences.
     * @param context app context that owns course preferences
     * @return portable object keyed by lesson ID
     * @throws JSONException if the progress cannot be encoded
     */
    static JSONObject snapshot(Context context) throws JSONException {
        Map<String, ?> saved = storage(context).getAll();
        TreeSet<String> ids = new TreeSet<>();
        JSONObject result = new JSONObject();
        for (String key : saved.keySet()) {
            String id = key.endsWith(STEP_SUFFIX) ? key.substring(0, key.length() - STEP_SUFFIX.length()) : key;
            if (LESSON_ID.matcher(id).matches()) ids.add(id);
        }
        for (String id : ids) {
            JSONObject lesson = new JSONObject().put("done", Boolean.TRUE.equals(saved.get(id)));
            Object step = saved.get(stepKey(id));
            if (step instanceof Integer && (Integer) step >= 0) lesson.put("step", step);
            result.put(id, lesson);
        }
        return result;
    }

    /**
     * Check the portable object before a learner can confirm an import.
     * @param progress course data from the backup
     * @throws JSONException if a lesson ID, completion flag or step is invalid
     */
    static void validate(JSONObject progress) throws JSONException {
        Iterator<String> keys = progress.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            JSONObject lesson = progress.getJSONObject(id);
            if (!LESSON_ID.matcher(id).matches() || !(lesson.get("done") instanceof Boolean)) {
                throw new JSONException("Invalid lesson progress entry");
            }
            if (lesson.has("step")) {
                Object value = lesson.get("step");
                if (!(value instanceof Number)) throw new JSONException("Invalid lesson progress step");
                double step = ((Number) value).doubleValue();
                if (step < 0 || step > Integer.MAX_VALUE || step != Math.floor(step)) {
                    throw new JSONException("Invalid lesson progress step");
                }
            }
        }
    }

    /**
     * Merge completion and the furthest recorded step without regressing existing progress.
     * @param context app context that owns course preferences
     * @param progress validated data from the backup
     * @throws IOException if the merged progress cannot be saved
     * @throws JSONException if a validated entry cannot be read
     */
    static synchronized void merge(Context context, JSONObject progress) throws IOException, JSONException {
        if (progress.length() == 0) return;
        SharedPreferences store = storage(context);
        SharedPreferences.Editor editor = store.edit();
        Iterator<String> keys = progress.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            String stepKey = stepKey(id);
            JSONObject lesson = progress.getJSONObject(id);
            boolean done = store.getBoolean(id, false) || lesson.getBoolean("done");
            int step = Math.max(store.getInt(stepKey, -1), lesson.optInt("step", -1));
            editor.putBoolean(id, done);
            if (step >= 0) editor.putInt(stepKey, step);
        }
        if (!editor.commit()) throw new IOException("Could not save lesson progress");
    }
}
