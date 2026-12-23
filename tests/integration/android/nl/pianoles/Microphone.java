package nl.pianoles;

/** Simulate a recorder that stays active until the test explicitly finishes it. */
final class Microphone {
    static int starts;
    static int active;
    static Runnable finish;
    /**
     * Start the fake recorder and retain its release callback.
     * @param released bridge callback to run after the test finishes capture
     */
    void start(Runnable released) {
        if (++active > 1) throw new AssertionError("overlapping recorders");
        starts++;
        finish = () -> { active--; released.run(); };
    }
    /** Simulate a stop request that returns before the worker releases audio. */
    void stop() {}
    /** Return the fake recorder sample rate in hertz. */
    String status() { return "48000"; }
    /** Return a sentinel frame so the test can detect stale access. */
    String readFrame() { return "sample"; }
}
