package nl.pianoles;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;

/**
 * Own Android microphone permission and capture for the bundled lesson.
 * Lifecycle changes run on the activity thread. lesson reads use volatile
 * references and the recorder's atomic frame mailbox.
 */
public final class MicrophoneBridge {
    private static final int PERMISSION_REQUEST = 1;
    private static final String STOPPED = "stopped";
    private static final String WAITING = "waiting";
    private static final String DENIED = "denied";

    private final Activity activity;
    private volatile Microphone microphone;
    private Microphone worker;
    private volatile String captureStatus = STOPPED;
    private boolean resumed;
    private boolean permissionPending;
    private boolean closed;

    /**
     * Create a bridge tied to the activity that owns the permission prompt.
     * @param activity host used to dispatch capture and request permission
     */
    MicrophoneBridge(Activity activity) {
        this.activity = activity;
    }

    /**
     * Request permission or start a recorder on the activity thread.
     * A pending Android prompt can serve a later explicit start request.
     */
    public void start() {
        activity.runOnUiThread(this::requestCapture);
    }

    /**
     * Report the recorder state or current input sample rate.
     * @return a status string or a sample rate in hertz
     */
    public String status() {
        Microphone input = microphone;
        return input == null ? captureStatus : input.status();
    }

    /**
     * Consume one frame from the current recorder.
     * @return Base64 PCM data, or null when no recorder frame is ready
     */
    public String readFrame() {
        Microphone input = microphone;
        return input == null ? null : input.readFrame();
    }

    /** Cancel the current request and stop recording on the activity thread. */
    public void stop() {
        activity.runOnUiThread(this::stopCapture);
    }

    /** Resume a granted capture request that was waiting for the foreground. */
    void onResume() {
        resumed = true;
        if (WAITING.equals(captureStatus) && !permissionPending && hasPermission()) {
            startRecorder();
        }
    }

    /**
     * Stop capture when the activity loses focus, except during its own permission prompt.
     * @return whether the lesson should also pause the lesson
     */
    boolean onPause() {
        resumed = false;
        if (permissionPending) return false;
        stopCapture();
        return true;
    }

    /**
     * Apply permission only when capture is still requested. A result received
     * while paused is handled on resume after Android confirms permission.
     * @param code Android permission request identifier
     * @param results grant decisions returned by Android
     */
    void onPermissionResult(int code, int[] results) {
        if (code != PERMISSION_REQUEST) return;
        permissionPending = false;
        if (closed || !WAITING.equals(captureStatus)) return;
        if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED) {
            captureStatus = DENIED;
        } else if (resumed) {
            startRecorder();
        }
    }

    /** Permanently stop the bridge when its lesson is destroyed. */
    void close() {
        closed = true;
        resumed = false;
        stopCapture();
    }

    /** Record the current request and open at most one Android permission prompt. */
    private void requestCapture() {
        if (closed || !resumed) return;
        captureStatus = WAITING;
        if (hasPermission()) {
            startRecorder();
        } else if (!permissionPending) {
            permissionPending = true;
            activity.requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, PERMISSION_REQUEST);
        }
    }

    /**
     * Check the permission state reported by Android.
     * @return whether audio recording is permitted
     */
    private boolean hasPermission() {
        return activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Attach and start a worker if no recorder is currently owned. */
    private void startRecorder() {
        if (worker != null || microphone != null) return;
        Microphone input = new Microphone();
        worker = input;
        microphone = input;
        input.start(() -> activity.runOnUiThread(() -> onWorkerReleased(input)));
    }

    /**
     * Retire the worker only after AudioRecord release. Failed active capture
     * stays visible to the lesson until it acknowledges the failure with stop.
     * @param input worker that has finished releasing its recorder
     */
    private void onWorkerReleased(Microphone input) {
        if (worker != input) return;
        worker = null;
        if (microphone == input) return;
        if (!closed && resumed && !permissionPending && WAITING.equals(captureStatus) && hasPermission()) {
            startRecorder();
        }
    }

    /**
     * Hide the old worker from the lesson immediately and request shutdown.
     * Keep ownership until the release callback so a restart cannot overlap it.
     */
    private void stopCapture() {
        captureStatus = STOPPED;
        microphone = null;
        if (worker != null) worker.stop();
    }
}
