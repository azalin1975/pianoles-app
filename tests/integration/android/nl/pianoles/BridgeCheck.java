package nl.pianoles;
import android.app.Activity;

/** Exercise recorder ownership through the actual Android bridge methods. */
final class BridgeCheck {
    /** Check delayed restart and closing the bridge before release. */
    public static void main(String[] args) {
        MicrophoneBridge bridge = new MicrophoneBridge(new Activity());
        bridge.onResume();
        bridge.start();
        if (!"48000".equals(bridge.status())) throw new AssertionError("capture did not start");
        bridge.stop();
        bridge.start();
        if (Microphone.starts != 1 || !"waiting".equals(bridge.status()) || bridge.readFrame() != null) {
            throw new AssertionError("restart exposed the retiring recorder");
        }
        Microphone.finish.run();
        if (Microphone.starts != 2 || !"48000".equals(bridge.status())) throw new AssertionError("restart did not proceed");
        bridge.stop();
        bridge.start();
        bridge.close();
        Microphone.finish.run();
        if (Microphone.starts != 2 || Microphone.active != 0) throw new AssertionError("close did not cancel queued restart");
        System.out.println("Android bridge wait-for-release and close checks passed.");
    }
}
