package nl.pianoles.nativepreview;

/** Hold one immutable melody event in original-tempo seconds. */
final class ScoreNote {
    private static final String[] NAMES = {"C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"};

    private final double onset;
    private final double duration;
    private final int midi;
    private final int velocity;
    private final boolean leftHand;
    private final char finger;

    /**
     * Store an onset and duration from the bundled score.
     * @param onset start in score seconds
     * @param duration length in score seconds
     * @param midi MIDI note number
     */
    ScoreNote(double onset, double duration, int midi) {
        this(onset, duration, midi, 96);
    }

    /**
     * Store a performed note including its MIDI velocity.
     * @param onset start in score seconds
     * @param duration length in score seconds
     * @param midi MIDI pitch
     * @param velocity MIDI velocity
     */
    ScoreNote(double onset, double duration, int midi, int velocity) {
        this(onset, duration, midi, velocity, false);
    }

    /**
     * Store a note and its hand assignment for the practice display.
     * @param onset start in score seconds
     * @param duration length in score seconds
     * @param midi MIDI pitch
     * @param velocity MIDI velocity
     * @param leftHand whether to use the left-hand color
     */
    ScoreNote(double onset, double duration, int midi, int velocity, boolean leftHand) {
        this(onset, duration, midi, velocity, leftHand, '0');
    }

    /**
     * Store a practice attack with its optional shared fingering marker.
     * @param onset start in score seconds
     * @param duration length in score seconds
     * @param midi MIDI pitch
     * @param velocity MIDI velocity
     * @param leftHand whether the note is assigned to the left hand
     * @param finger digit for ordinary attacks, A–E for key moments, or zero
     */
    ScoreNote(double onset, double duration, int midi, int velocity, boolean leftHand, char finger) {
        this.onset = onset;
        this.duration = duration;
        this.midi = midi;
        this.velocity = velocity;
        this.leftHand = leftHand;
        this.finger = finger;
    }

    /** Return the onset in score seconds. */
    double onset() { return onset; }

    /** Return the written note length in score seconds. */
    double duration() { return duration; }

    /** Return the MIDI pitch. */
    int midi() { return midi; }

    /** Return the recorded MIDI velocity. */
    int velocity() { return velocity; }

    /** Return whether the practice arrangement assigns this note to the left hand. */
    boolean leftHand() { return leftHand; }

    /** Return the encoded fingering for this attack. */
    char finger() { return finger; }

    /**
     * Format a pitch in the same notation as the keyboard.
     * @param pitch MIDI pitch
     * @return note name with octave
     */
    static String pitchLabel(int pitch) {
        return NAMES[pitch % 12] + (pitch / 12 - 1);
    }

}
