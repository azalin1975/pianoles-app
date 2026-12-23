package android.app;

/** Simulate an activity with granted recording permission and synchronous dispatch. */
public class Activity {
    /**
     * Run a UI callback immediately in this single-threaded fixture.
     * @param task callback posted by the bridge
     */
    public void runOnUiThread(Runnable task) {
        task.run();
    }

    /**
     * Simulate granted permission.
     * @param permission requested Android permission name
     * @return the granted Android result
     */
    public int checkSelfPermission(String permission) {
        return 0;
    }

    /**
     * Fail if the bridge tries to prompt despite having permission.
     * @param permissions permissions requested by the bridge
     * @param code Android result request code
     */
    public void requestPermissions(String[] permissions, int code) {
        throw new AssertionError("Unexpected permission request");
    }
}
