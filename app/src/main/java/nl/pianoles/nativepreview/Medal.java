package nl.pianoles.nativepreview;

/** Pair each medal icon with its translation key. */
enum Medal {
    GOLD("🥇", "gold"),
    SILVER("🥈", "silver"),
    BRONZE("🥉", "bronze");

    final String icon;
    final String labelKey;

    /**
     * Define the reward shown in the result and record.
     * @param icon medal glyph
     * @param labelKey localized medal name key
     */
    Medal(String icon, String labelKey) {
        this.icon = icon;
        this.labelKey = labelKey;
    }

    /**
     * Resolve the reward for a completed attempt.
     * @param percent earned percentage rounded down to a whole number
     * @return earned medal, or null below the bronze threshold
     */
    static Medal forPercent(int percent) {
        if (percent == 100) return Medal.GOLD;
        if (percent >= 75) return Medal.SILVER;
        if (percent >= NativeIntroResult.BRONZE_MIN_PERCENT) return Medal.BRONZE;
        return null;
    }
}
