package nl.pianoles;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolve shared PianoLes messages independently of the operating system UI resources. */
public final class Translations {
    public static final List<String> SUPPORTED_LANGUAGES = Collections.unmodifiableList(
            Arrays.asList("nl", "en", "fr", "es", "de"));
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([1-9][0-9]*)\\}");
    private static final Pattern CREDIT_MESSAGE = Pattern.compile("\\{\\{([a-z0-9_]+)((?:\\|[^{}|]+)*)\\}\\}");
    private static Locale locale = Locale.ENGLISH;
    private static Map<String, String> messages = Collections.emptyMap();
    private static Map<String, String> fallback = Collections.emptyMap();
    private static Map<String, String> dutch = Collections.emptyMap();

    /** Prevent construction of this process-wide catalog. */
    private Translations() {}

    /**
     * Set the catalog before creating lesson views.
     * @param language selected interface language
     * @param localized messages for the interface language
     * @param english fallback messages from the English catalog
     * @param originalDutch messages used to recognise legacy bundled scores
     */
    public static void install(Locale language, Map<String, String> localized, Map<String, String> english,
                               Map<String, String> originalDutch) {
        locale = language;
        messages = localized;
        fallback = english;
        dutch = originalDutch;
    }

    /** @return locale used for language-sensitive date and list formatting */
    public static Locale locale() {
        return locale;
    }

    /**
     * Select an explicit supported language or match the primary device locale.
     * @param preference saved app preference, or system to follow the device
     * @param system primary device locale
     * @return supported language code, falling back to English
     */
    public static String resolve(String preference, Locale system) {
        if (SUPPORTED_LANGUAGES.contains(preference)) return preference;
        String systemCode = system.getLanguage();
        return SUPPORTED_LANGUAGES.contains(systemCode) ? systemCode : "en";
    }

    /**
     * Substitute values into a catalog message without interpreting the contents of values.
     * @param key shared translation identifier
     * @param values values for {1}, {2}, and later placeholders
     * @return localized message, falling back to English or the key if missing
     */
    public static String text(String key, Object... values) {
        String message = messages.getOrDefault(key, fallback.getOrDefault(key, key));
        if (values.length == 0) return message;
        Matcher matcher = PLACEHOLDER.matcher(message);
        StringBuilder result = new StringBuilder();
        int end = 0;
        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(1)) - 1;
            result.append(message, end, matcher.start());
            result.append(index < values.length ? values[index] : matcher.group());
            end = matcher.end();
        }
        return result.append(message, end, message.length()).toString();
    }

    /**
     * Translate a phrase field, accepting older literal text if it matches the Dutch catalog.
     * @param value raw field from the score
     * @param legacyKey translation key for this song, phrase and field
     * @return localized field or the original value if it is unrecognised
     */
    public static String phraseText(String value, String legacyKey) {
        return text(value.equals(dutch.get(legacyKey)) ? legacyKey : value);
    }

    /**
     * Render the bundled attribution while preserving its shared markup and links.
     * @param template trusted credits HTML with {{key|argument}} markers
     * @return the credits in the selected language
     */
    public static String translateCredits(String template) {
        Matcher matcher = CREDIT_MESSAGE.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String[] arguments = matcher.group(2).split("\\|");
            Object[] values = java.util.Arrays.copyOfRange(arguments, 1, arguments.length);
            matcher.appendReplacement(result, Matcher.quoteReplacement(text(matcher.group(1), values)));
        }
        return matcher.appendTail(result).toString();
    }
}
