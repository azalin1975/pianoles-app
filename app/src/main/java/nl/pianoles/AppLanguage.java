package nl.pianoles;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.json.JSONException;
import org.json.JSONObject;

/** Load the shared catalogs from Android assets and persist the language setting. */
public final class AppLanguage {
    private static final String STORE = "native_lesson";
    private static final String KEY = "language";
    private static final String SYSTEM = "system";

    /** Prevent construction of the Android language setting and asset loader. */
    private AppLanguage() {}

    /** @return the persisted language choice or the system default */
    public static String preference(Context context) {
        return context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(KEY, SYSTEM);
    }

    /**
     * Load the selected catalog before creating or recreating lesson views.
     * @param context Android context with access to the bundled language assets
     */
    static void load(Context context) {
        Locale system = Resources.getSystem().getConfiguration().getLocales().get(0);
        String language = Translations.resolve(preference(context), system);
        try {
            Map<String, String> english = read(context, "en");
            Map<String, String> dutch = read(context, "nl");
            Map<String, String> messages;
            switch (language) {
                case "en": messages = english; break;
                case "nl": messages = dutch; break;
                default: messages = read(context, language);
            }
            Translations.install(Locale.forLanguageTag(language), messages, english, dutch);
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("Could not load bundled PianoLes translations", error);
        }
    }

    /**
     * Save the selected language and recreate the view if the resolved locale changed.
     * @param activity host of the lesson activity
     * @param language supported language code or system
     */
    public static void select(Activity activity, String language) {
        SharedPreferences store = activity.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        store.edit().putString(KEY, language).apply();
        Locale system = Resources.getSystem().getConfiguration().getLocales().get(0);
        if (!Translations.resolve(language, system).equals(Translations.locale().getLanguage())) activity.recreate();
    }

    /**
     * Parse an offline message catalog from assets.
     * @param context context used to open the asset
     * @param language supported catalog filename without extension
     * @return messages indexed by shared catalog keys
     * @throws IOException if the bundled catalog cannot be read
     * @throws JSONException if the catalog is invalid
     */
    private static Map<String, String> read(Context context, String language) throws IOException, JSONException {
        StringBuilder content = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("languages/" + language + ".json"), StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int length;
            while ((length = reader.read(buffer)) != -1) content.append(buffer, 0, length);
        }
        Map<String, String> result = new HashMap<>();
        JSONObject catalog = new JSONObject(content.toString());
        catalog.keys().forEachRemaining(key -> result.put(key, catalog.optString(key)));
        return result;
    }
}
