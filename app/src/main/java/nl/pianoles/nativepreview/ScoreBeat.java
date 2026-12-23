package nl.pianoles.nativepreview;

/**
 * Store a beat's score-relative onset in seconds and whether it opens a bar.
 */
final class ScoreBeat {
    final double time;
    final double end;
    final int number;
    final int count;
    final boolean accent;

    /**
     * Store an upcoming click and its accent.
     * @param time original-tempo seconds from the lesson origin
     * @param end end of the beat interval in score seconds
     * @param number one-based number in the written measure
     * @param count number of beats in a complete measure
     * @param accent whether the beat begins a complete measure
     */
    ScoreBeat(double time, double end, int number, int count, boolean accent) {
        this.time = time;
        this.end = end;
        this.number = number;
        this.count = count;
        this.accent = accent;
    }
}
