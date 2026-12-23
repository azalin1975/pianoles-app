package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/** Translate personal records between Android preference keys and the portable web key format. */
final class PracticeBestScores {
    static final String PREFIX = "bestScore/";

    private static final Pattern PIECE = Pattern.compile("[a-z0-9][a-z0-9._:-]{0,127}");
    private static final Pattern LEGACY_WEB_PIECE = Pattern.compile("local:[0-9]+");
    private static final String[] PORTABLE_MODES = {"1", "2", "full"};
    private static final String[] NATIVE_MODES = {"ONE_HAND", "TWO_HANDS", "ALL_NOTES"};

    /** Keep the key codec stateless. */
    private PracticeBestScores() {}

    /**
     * Encode one pre-existing Android preference as a portable score entry.
     * @param preference full Android preference name
     * @param points saved value from preferences
     * @return portable key and points, or null for an unrelated or invalid preference
     * @throws JSONException if the entry cannot be encoded
     */
    static JSONArray encode(String preference, Object points) throws JSONException {
        if (!preference.startsWith(PREFIX) || !(points instanceof Integer)) return null;
        String[] parts = preference.substring(PREFIX.length()).split("/", -1);
        if (parts.length != 4 && parts.length != 6) return null;
        JSONArray key = new JSONArray().put(parts[0]);
        try {
            if (parts.length == 4) {
                int mode = Arrays.asList(NATIVE_MODES).indexOf(parts[1]);
                if (mode < 0) return null;
                key.put(PORTABLE_MODES[mode]);
            } else {
                key.put(parts[1]).put(Integer.parseInt(parts[2])).put(parts[3].toLowerCase(Locale.ROOT));
            }
            double tempo = Double.parseDouble(parts[parts.length - 2]);
            if (!supportedTempo(tempo)) return null;
            key.put(tempo).put(Integer.parseInt(parts[parts.length - 1]));
            JSONArray entry = new JSONArray().put(key).put(points);
            if (preference.equals(preferenceKey(entry))) return entry;
        } catch (NumberFormatException | JSONException invalid) {
            return null;
        }
        return null;
    }

    /**
     * Validate a complete portable score entry and construct its Android preference key.
     * @param entry two-element array containing a web key and the earned points
     * @return Android preference name for the corresponding score
     * @throws JSONException if the score or lesson identity is invalid
     */
    static String preferenceKey(JSONArray entry) throws JSONException {
        if (entry.length() != 2) throw new JSONException("Invalid personal record");
        JSONArray key = entry.getJSONArray(0);
        int length = key.length();
        if (length != 4 && length != 6) throw new JSONException("Invalid personal record key");
        Object piece = key.get(0);
        Object arrangement = key.get(1);
        Object tempo = key.get(length - 2);
        int maximum = counter(key.get(length - 1));
        int points = counter(entry.get(1));
        if (!(piece instanceof String) || !PIECE.matcher((String) piece).matches()
                || LEGACY_WEB_PIECE.matcher((String) piece).matches()
                || !(tempo instanceof Number) || !supportedTempo(((Number) tempo).doubleValue())
                || maximum < 1 || points > maximum) {
            throw new JSONException("Invalid personal record");
        }
        String nativeArrangement;
        if (length == 4) {
            int mode = Arrays.asList(PORTABLE_MODES).indexOf(arrangement);
            if (mode < 0) throw new JSONException("Invalid personal record arrangement");
            nativeArrangement = NATIVE_MODES[mode];
        } else {
            int phrase = counter(key.get(2));
            Object hand = key.get(3);
            if (!"phrase".equals(arrangement)
                    || !("right".equals(hand) || "left".equals(hand) || "both".equals(hand))) {
                throw new JSONException("Invalid personal record phrase");
            }
            nativeArrangement = "phrase/" + phrase + "/" + ((String) hand).toUpperCase(Locale.ROOT);
        }
        return PREFIX + piece + "/" + nativeArrangement + "/" + ((Number) tempo).doubleValue() + "/" + maximum;
    }

    /** @return whether the score tempo matches a selectable speed on both platforms */
    private static boolean supportedTempo(double tempo) {
        for (double speed : NativePreferences.SPEEDS) if (speed == tempo) return true;
        return false;
    }

    /**
     * Read an exact nonnegative integer without accepting numeric strings.
     * @param value parsed JSON value
     * @return integer fitting the native points or phrase field
     * @throws JSONException if the value is out of range or fractional
     */
    private static int counter(Object value) throws JSONException {
        if (!(value instanceof Number)) throw new JSONException("Invalid personal record counter");
        double number = ((Number) value).doubleValue();
        if (number < 0 || number > Integer.MAX_VALUE || number != Math.rint(number)) {
            throw new JSONException("Invalid personal record counter");
        }
        return (int) number;
    }
}
