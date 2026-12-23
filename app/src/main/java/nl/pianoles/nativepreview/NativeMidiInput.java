package nl.pianoles.nativepreview;

import android.content.Context;
import android.media.midi.MidiDevice;
import android.media.midi.MidiDeviceInfo;
import android.media.midi.MidiManager;
import android.media.midi.MidiOutputPort;
import android.media.midi.MidiReceiver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.Closeable;
import java.io.IOException;

/** Read the first available USB MIDI 1.0 output port through Android's MIDI service. */
final class NativeMidiInput {
    private static final int NOTE_OFF = 0x80;
    private static final int NOTE_ON = 0x90;
    private final MidiManager manager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MidiManager.DeviceCallback callback;
    private MidiManager.DeviceCallback reconnectCallback;
    private MidiDevice device;
    private MidiOutputPort port;
    private int generation;

    /** Receives a decoded MIDI key event on the view thread. */
    interface NoteListener {
        /** Handle a note change with a zero-based channel, MIDI pitch and pressed state. */
        void note(int channel, int pitch, boolean pressed);
    }

    /** Obtain the optional Android MIDI service from the lesson context. */
    NativeMidiInput(Context context) {
        manager = context.getSystemService(MidiManager.class);
    }

    /**
     * Open a USB instrument for this attempt.
     * @param notes receives decoded note events on the main thread
     * @param ready resumes the lesson clock after the port opens
     * @param failure receives a localized message key for missing, inaccessible or unplugged devices
     */
    void open(NoteListener notes, Runnable ready, java.util.function.Consumer<String> failure) {
        stopWatchingForReconnect();
        close();
        int request = generation;
        if (manager == null) {
            failure.accept("midi_unsupported");
            return;
        }
        MidiDeviceInfo selected = firstUsbInput();
        if (selected == null) {
            failure.accept("midi_no_device");
            return;
        }
        int id = selected.getId();
        callback = new MidiManager.DeviceCallback() {
            /** Report removal only for the USB instrument used by this attempt. */
            @Override
            public void onDeviceRemoved(MidiDeviceInfo removed) {
                if (request == generation && removed.getId() == id) failure.accept("midi_disconnected");
            }
        };
        try {
            registerByteStreamCallback(callback);
            manager.openDevice(selected, opened -> {
                if (request != generation) {
                    closeResource(opened);
                    return;
                }
                device = opened;
                try {
                    if (device != null) port = device.openOutputPort(0);
                    if (port == null) {
                        failure.accept("midi_access_failed");
                        return;
                    }
                    port.connect(new NoteReceiver((channel, pitch, pressed) -> main.post(() -> {
                        if (request == generation) notes.note(channel, pitch, pressed);
                    })));
                    ready.run();
                } catch (RuntimeException error) {
                    failure.accept("midi_access_failed");
                }
            }, main);
        } catch (RuntimeException error) {
            failure.accept("midi_access_failed");
        }
    }

    /**
     * Report whether a USB instrument is available and observe hotplug while the lesson is attached.
     * @param status receives a localized message key, or null when an input is available
     * @return unsubscribes from MIDI device changes
     */
    Runnable observeAvailability(java.util.function.Consumer<String> status) {
        if (manager == null) {
            status.accept("midi_unsupported");
            return null;
        }
        MidiManager.DeviceCallback observer = new MidiManager.DeviceCallback() {
            /** Enable MIDI immediately when Android reports a usable USB input. */
            @Override
            public void onDeviceAdded(MidiDeviceInfo device) {
                if (isUsbInput(device)) status.accept(null);
            }

            /** Refresh availability when an input is removed. */
            @Override
            public void onDeviceRemoved(MidiDeviceInfo device) {
                reportAvailability(status);
            }
        };
        try {
            registerByteStreamCallback(observer);
            reportAvailability(status);
        } catch (RuntimeException error) {
            manager.unregisterDeviceCallback(observer);
            status.accept("midi_access_failed");
            return null;
        }
        return () -> manager.unregisterDeviceCallback(observer);
    }

    /** Report a missing input using the same USB device filter as practice. */
    private void reportAvailability(java.util.function.Consumer<String> status) {
        status.accept(firstUsbInput() == null ? "midi_not_detected" : null);
    }

    /** Return the first USB instrument with an output port, or null when none is present. */
    private MidiDeviceInfo firstUsbInput() {
        for (MidiDeviceInfo candidate : byteStreamDevices()) {
            if (isUsbInput(candidate)) return candidate;
        }
        return null;
    }

    /** Return MIDI 1.0 devices, using the original enumeration on API 26–32. */
    @SuppressWarnings("deprecation")
    private Iterable<MidiDeviceInfo> byteStreamDevices() {
        if (Build.VERSION.SDK_INT >= 33) {
            return manager.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM);
        }
        return java.util.Arrays.asList(manager.getDevices());
    }

    /**
     * Observe MIDI 1.0 hotplug on the main thread.
     * @param listener callback paired with MidiManager.unregisterDeviceCallback
     */
    @SuppressWarnings("deprecation")
    private void registerByteStreamCallback(MidiManager.DeviceCallback listener) {
        if (Build.VERSION.SDK_INT >= 33) {
            manager.registerDeviceCallback(MidiManager.TRANSPORT_MIDI_BYTE_STREAM, main::post, listener);
        } else {
            manager.registerDeviceCallback(listener, main);
        }
    }

    /**
     * Watch Android's MIDI service for a new USB input while practice remains paused.
     * @param recovered clears the disconnection notice when an instrument becomes available
     */
    void watchForReconnect(Runnable recovered) {
        stopWatchingForReconnect();
        reconnectCallback = new MidiManager.DeviceCallback() {
            /** Ignore callbacks from older registrations and from other transports. */
            @Override
            public void onDeviceAdded(MidiDeviceInfo added) {
                if (reconnectCallback != this || !isUsbInput(added)) return;
                stopWatchingForReconnect();
                recovered.run();
            }
        };
        registerByteStreamCallback(reconnectCallback);
    }

    /** Release the passive USB watcher when leaving the interrupted attempt. */
    void stopWatchingForReconnect() {
        if (reconnectCallback == null) return;
        manager.unregisterDeviceCallback(reconnectCallback);
        reconnectCallback = null;
    }

    /** Return whether the instrument exposes a USB port that can send notes to the app. */
    private static boolean isUsbInput(MidiDeviceInfo info) {
        return info.getType() == MidiDeviceInfo.TYPE_USB && info.getOutputPortCount() > 0;
    }

    /** Cancel queued callbacks and release the output port and service device. */
    void close() {
        generation++;
        if (callback != null) manager.unregisterDeviceCallback(callback);
        callback = null;
        closeResource(port);
        closeResource(device);
        port = null;
        device = null;
    }

    /** Close an Android MIDI resource even if its device has already disappeared. */
    private static void closeResource(Closeable resource) {
        if (resource == null) return;
        try {
            resource.close();
        } catch (IOException ignored) {
            // Device removal can close the transport before this attempt releases it.
        }
    }

    /**
     * Frame MIDI 1.0 bytes across Android receiver calls. Running status survives
     * channel messages and real-time bytes, but system-common and SysEx bytes
     * cancel it. Ignoring their data prevents it from being interpreted as notes.
     */
    private static final class NoteReceiver extends MidiReceiver {
        private final NoteListener notes;
        private int status;
        private int firstData = -1;

        /** Create a receiver with independent framing state for its output port. */
        NoteReceiver(NoteListener notes) {
            this.notes = notes;
        }

        /**
         * Decode note changes in the supplied byte range. Android delivers the
         * timestamp in nanoseconds, while lesson timing uses monotonic view time.
         */
        @Override
        public synchronized void onSend(byte[] bytes, int offset, int count, long timestamp) {
            for (int i = offset; i < offset + count; i++) {
                int value = bytes[i] & 0xff;
                if (value >= 0xf8) continue;
                if (value >= 0x80) {
                    status = value;
                    firstData = -1;
                    continue;
                }
                int command = status & 0xf0;
                if (command != NOTE_OFF && command != NOTE_ON) continue;
                if (firstData < 0) {
                    firstData = value;
                } else {
                    notes.note(status & 0x0f, firstData, command == NOTE_ON && value > 0);
                    firstData = -1;
                }
            }
        }
    }
}
