package nl.pianoles.nativepreview;

/** Select which notes the native guided lesson requires from the player. */
enum PracticeMode {
    ONE_HAND,
    TWO_HANDS,
    ALL_NOTES;

    /**
     * Resolve the requested arrangement for a catalog score.
     * @param hasTwoHands whether the score contains a two-hand track
     * @return the requested arrangement or the one-hand fallback for this score
     */
    PracticeMode forScore(boolean hasTwoHands) {
        if (this == TWO_HANDS && !hasTwoHands) return ONE_HAND;
        return this;
    }
}
