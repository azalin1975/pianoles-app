package nl.pianoles.nativepreview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Read the shared, pre-engraved practice arrangements for a catalog score. */
final class NativeSheetMusic {
    private static final String[] WHOLE_PIECE_LAYOUTS = {"one", "two", "full"};

    private final JSONObject layouts;

    /**
     * Store the notation from the bundled score.
     * @param source sheetMusic field from the score asset
     */
    NativeSheetMusic(JSONObject source) throws JSONException {
        layouts = source.getJSONObject("layouts");
    }

    /**
     * Decode the notation for the active practice arrangement.
     * @param key one, two, full, or the phrase index and hand step
     * @return view data, or null for a missing or invalid layout
     */
    Layout layout(String key) {
        JSONObject selected = layouts.optJSONObject(key);
        if (selected == null) return null;
        try {
            JSONArray staves = selected.getJSONArray("staves");
            JSONArray bars = selected.getJSONArray("measures");
            boolean[] bass = new boolean[staves.length()];
            List<Measure> measures = new ArrayList<>();
            for (int index = 0; index < bass.length; index++) bass[index] = "bass".equals(staves.getString(index));
            for (int index = 0; index < bars.length(); index++) measures.add(new Measure(bars.getJSONArray(index)));
            if (bass.length == 0 || measures.isEmpty()) return null;
            return new Layout(bass, measures);
        } catch (JSONException error) {
            return null;
        }
    }

    /** Resolved layout for one exact practice arrangement. */
    static final class Layout {
        final boolean[] bass;
        final List<Measure> measures;

        /**
         * Group a prepared sequence of measures and its clefs.
         * @param bass clef selection per staff
         * @param measures ordered score systems' measure data
         */
        Layout(boolean[] bass, List<Measure> measures) {
            this.bass = bass;
            this.measures = measures;
        }
    }

    /**
     * Check that the selected exercise was measured against the current notation, then rebase its two bars.
     * @param original resolved arrangement of the bundled score
     * @param plan saved historical layout and selected excerpt
     * @return the rebased notation
     * @throws JSONException if the score layout differs or the selected bars are unavailable
     */
    static Layout adaptiveLayout(Layout original, NativeAdaptivePractice.Plan plan) throws JSONException {
        if (original == null || original.measures.size() != plan.measures.length()) {
            throw new JSONException("Score geometry changed");
        }
        List<Measure> result = new ArrayList<>();
        for (int i = 0; i < original.measures.size(); i++) {
            Measure measure = original.measures.get(i);
            JSONArray expected = plan.measures.getJSONArray(i);
            if (measure.number != expected.getLong(0) || measure.start * 10L != expected.getLong(1)
                    || measure.end * 10L != expected.getLong(2)) throw new JSONException("Score geometry changed");
            if (measure.start * 10L >= plan.start && measure.end * 10L <= plan.end) {
                result.add(new Measure(measure, (int) (plan.start / 10)));
            }
        }
        if (result.size() != 2) throw new JSONException("Missing transition bars");
        return new Layout(original.bass, result);
    }

    /**
     * Find where the notes of a bar begin. Some performed attacks are rounded or
     * played up to a tenth of a second before their written barline. Cutting at the
     * barline would drop such a downbeat and add the downbeat of the bar that follows
     * the passage. Every arrangement is checked, so the melody, the accompaniment and
     * all hand modes are cut at the same moment.
     * @param index zero-based bar index
     * @return first onset or barline in score centiseconds, never before the piece starts
     */
    int barOnset(int index) {
        int onset = Integer.MAX_VALUE;
        for (String key : WHOLE_PIECE_LAYOUTS) {
            Layout layout = layout(key);
            if (layout == null || index >= layout.measures.size()) continue;
            Measure bar = layout.measures.get(index);
            onset = Math.min(onset, bar.start);
            for (Symbol symbol : bar.symbols) {
                if (symbol.attack >= 0) onset = Math.min(onset, symbol.attack);
            }
        }
        return Math.max(0, onset);
    }

    /** One measure, with centisecond timing relative to the loaded lesson. */
    static final class Measure {
        final int number;
        final int start;
        final int end;
        final int numerator;
        final int denominator;
        final int keySignature;
        final int units;
        private final double[] clock;
        final JSONObject marks;
        final List<Symbol> symbols = new ArrayList<>();

        /**
         * Unpack one measured interval and its ordered written notes and rests.
         * @param row measure number, timing, symbols, signature, duration and optional tempo map
         */
        Measure(JSONArray row) throws JSONException {
            number = row.getInt(0);
            start = row.getInt(1);
            end = row.getInt(2);
            numerator = row.getInt(4);
            denominator = row.getInt(5);
            keySignature = row.getInt(6);
            units = row.getInt(7);
            marks = row.optJSONObject(9);
            JSONArray tempo = row.getJSONArray(8);
            clock = new double[tempo.length()];
            for (int index = 0; index < clock.length; index++) clock[index] = tempo.getDouble(index);
            JSONArray entries = row.getJSONArray(3);
            for (int index = 0; index < entries.length(); index++) symbols.add(new Symbol(entries.getJSONArray(index)));
        }

        /**
         * Rebase a written measure and its clock to the focused lesson origin.
         * @param source original measured bar
         * @param origin excerpt start in score centiseconds
         */
        Measure(Measure source, int origin) {
            number = source.number;
            start = source.start - origin;
            end = source.end - origin;
            numerator = source.numerator;
            denominator = source.denominator;
            keySignature = source.keySignature;
            units = source.units;
            marks = source.marks;
            clock = source.clock.clone();
            for (int i = 0; i < clock.length; i++) clock[i] -= origin;
            for (Symbol symbol : source.symbols) symbols.add(new Symbol(symbol, origin));
        }

        /**
         * Check whether this bar can share a system signature with another bar.
         * @param other adjacent measure
         * @return true if key signature and meter are identical
         */
        boolean sameSignature(Measure other) {
            return numerator == other.numerator && denominator == other.denominator
                    && keySignature == other.keySignature;
        }

        /**
         * Resolve a written subdivision through the source tempo map.
         * @param unit zero-based subdivision in this measure
         * @return score-relative time in centiseconds
         */
        double timeAtUnit(int unit) {
            if (unit < clock.length) return clock[unit];
            return start + (end - start) * unit / (double) units;
        }

        /**
         * Convert clock time to horizontal position, respecting tempo changes in the bar.
         * @param now elapsed score centiseconds
         * @return fractional position, extrapolated before the bar at its opening tempo
         */
        double fraction(double now) {
            if (now < start) {
                double openingDuration = end - start;
                if (clock.length >= 2 && clock[1] > clock[0]) {
                    openingDuration = (clock[1] - clock[0]) * units;
                }
                return (now - start) / openingDuration;
            }
            if (now >= end) return 1;
            if (clock.length == 0) return (now - start) / (end - start);
            for (int index = 1; index < clock.length; index++) {
                if (now >= clock[index]) continue;
                double previous = clock[index - 1];
                return (index - 1 + Math.max(0, now - previous) / (clock[index] - previous)) / units;
            }
            return 1;
        }
    }

    /** A written note or rest, expressed in staff steps and eighths of a beat. */
    static final class Symbol {
        final int staff;
        final float offset;
        final int pitch;
        final int accidental;
        final int duration;
        final int midi;
        final boolean tied;
        final int attack;

        /**
         * Unpack a notation symbol for rendering.
         * @param row staff, offset, pitch, accidental, duration, MIDI pitch, tie, attack and optional respaced offset
         */
        Symbol(JSONArray row) throws JSONException {
            staff = row.getInt(0);
            offset = (float) row.optDouble(8, row.getInt(1));
            pitch = row.getInt(2);
            accidental = row.getInt(3);
            duration = row.getInt(4);
            midi = row.getInt(5);
            tied = row.getInt(6) != 0;
            attack = row.getInt(7);
        }

        /**
         * Retain the written symbol while converting its highlight time to excerpt time.
         * @param source existing symbol
         * @param origin excerpt start in score centiseconds
         */
        Symbol(Symbol source, int origin) {
            staff = source.staff;
            offset = source.offset;
            pitch = source.pitch;
            accidental = source.accidental;
            duration = source.duration;
            midi = source.midi;
            tied = source.tied;
            attack = source.attack < 0 ? -1 : source.attack - origin;
        }
    }
}
