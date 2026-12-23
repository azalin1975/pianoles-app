package nl.pianoles.nativepreview;

import nl.pianoles.MicrophoneBridge;
import nl.pianoles.Translations;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Show which notes the selected input delivers before practice starts.
 * The check records nothing and leaves scores and practice history untouched.
 * The lesson must release its own input before opening this dialog.
 */
final class NativeInputCheck {
    private static final double MILLISECONDS_PER_SECOND = 1000;
    private static final float NOTE_TEXT_SIZE = 56;
    private static final int STATUS_MINIMUM_LINES = 4;

    private final NativePreferences preferences;
    private final NativeMicrophoneInput microphone;
    private final NativeMidiInput midi;
    private final PianoLesDialog dialog;
    private final TextView input;
    private final TextView note;
    private final TextView notes;
    private final TextView status;
    private final Button retry;
    private NativeInputCheckProgress progress;
    private int attempt;

    /**
     * Build the dialog without opening an input.
     * @param context activity that owns the dialog
     * @param preferences current input choice
     * @param bridge microphone lifecycle shared with practice
     */
    NativeInputCheck(Context context, NativePreferences preferences, MicrophoneBridge bridge) {
        LinearLayout content = new LinearLayout(context);
        this.preferences = preferences;
        microphone = new NativeMicrophoneInput(bridge);
        midi = new NativeMidiInput(context);
        input = LessonStyle.label(context, "", 12.8f, LessonStyle.MUTED, false);
        note = LessonStyle.label(context, "", NOTE_TEXT_SIZE, LessonStyle.ACCENT, true);
        notes = LessonStyle.label(context, "", 16, 0xfff0e7ff, false);
        status = LessonStyle.label(context, "", 16, LessonStyle.TEXT, false);
        retry = LessonStyle.button(context, Translations.text("try_again"), false);

        content.setOrientation(LinearLayout.VERTICAL);
        note.setGravity(Gravity.CENTER_HORIZONTAL);
        note.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        notes.setGravity(Gravity.CENTER_HORIZONTAL);
        notes.setMinLines(1);
        notes.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setMinLines(STATUS_MINIMUM_LINES);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        retry.setOnClickListener(view -> start());
        content.addView(input);
        content.addView(note, spaced(context));
        content.addView(notes, spaced(context));
        content.addView(status, spaced(context));
        content.addView(retry, spaced(context));
        dialog = new PianoLesDialog(context, Translations.text("input_check"), content, true, Gravity.START);
        dialog.addAction(Translations.text("close"), false, null);
        dialog.setOnDismissListener(closed -> stop());
    }

    /** Open the dialog and start listening to the selected input. */
    void show() {
        dialog.show();
        start();
    }

    /** Close the dialog and release its input. */
    void dismiss() {
        dialog.dismiss();
    }

    /** Continue an open check with a newly selected input. */
    void refreshInput() {
        if (!dialog.isShowing()) return;
        if (preferences.microphone() || preferences.midi()) start();
        else dismiss();
    }

    /** Open the selected input and begin a fresh check. */
    private void start() {
        boolean midiInput = preferences.midi();
        stop();
        int id = attempt;
        retry.setVisibility(View.GONE);
        input.setText(Translations.text(midiInput ? "midi" : "microphone"));
        showNotes();
        showStatus(midiInput ? "midi_connecting" : "allow_microphone_access_to_start");
        if (midiInput) {
            midi.open((channel, pitch, pressed) -> {
                if (pressed) addNote(pitch);
            }, () -> {
                progress = new NativeInputCheckProgress(true, seconds());
                update(id);
            }, this::failMidi);
        } else {
            microphone.start();
            update(id);
        }
    }

    /** Release both inputs and invalidate scheduled frames. */
    private void stop() {
        attempt++;
        progress = null;
        microphone.stop();
        midi.stopWatchingForReconnect();
        midi.close();
    }

    /**
     * Stop the attempt while leaving its reason and a retry action visible.
     * @param key shared translation key
     */
    private void fail(String key) {
        stop();
        showStatus(key);
        retry.setVisibility(View.VISIBLE);
    }

    /**
     * Explain a MIDI failure and restart when an unplugged keyboard returns.
     * @param key localized status key reported by the MIDI input
     */
    private void failMidi(String key) {
        fail("midi_no_device".equals(key) ? "midi_not_detected" : key);
        if ("midi_disconnected".equals(key)) midi.watchForReconnect(this::start);
    }

    /**
     * Refresh the check on each display frame until its attempt ends.
     * @param id attempt that scheduled the frame
     */
    private void update(int id) {
        if (id != attempt) return;
        if (!preferences.midi() && !readMicrophone()) return;
        if (progress != null) showStatus(progress.messageKey(seconds()));
        status.postOnAnimation(() -> update(id));
    }

    /**
     * Follow the permission request and feed captured frames to the check.
     * @return false when capture failed and the attempt has ended
     */
    private boolean readMicrophone() {
        String state = microphone.status();
        if ("denied".equals(state) || "unavailable".equals(state) || "stopped".equals(state)) {
            fail("microphone_error_details");
            return false;
        }
        if ("waiting".equals(state)) return true;
        if (progress == null) progress = new NativeInputCheckProgress(false, seconds());
        int before = progress.count();
        microphone.updateCheck(progress, seconds());
        if (progress.count() != before) showNotes();
        return true;
    }

    /**
     * Record one MIDI key press and show it immediately.
     * @param pitch pressed MIDI pitch
     */
    private void addNote(int pitch) {
        if (progress == null) return;
        progress.addNote(pitch, seconds());
        showNotes();
    }

    /** Render the latest note prominently, followed by the recent sequence. */
    private void showNotes() {
        StringBuilder sequence = new StringBuilder();
        String latest = "–";
        if (progress != null) {
            for (int pitch : progress.notes()) {
                latest = ScoreNote.pitchLabel(pitch);
                if (sequence.length() > 0) sequence.append(" · ");
                sequence.append(latest);
            }
        }
        note.setText(latest);
        notes.setText(sequence.length() == 0 ? "" : Translations.text("heard_notes", sequence));
    }

    /**
     * Update the live status only when its text changes, to avoid repeated announcements.
     * @param key shared translation key
     */
    private void showStatus(String key) {
        String message = Translations.text(key);
        if (!message.contentEquals(status.getText())) status.setText(message);
    }

    /** @return monotonic time in seconds */
    private static double seconds() {
        return SystemClock.uptimeMillis() / MILLISECONDS_PER_SECOND;
    }

    /**
     * Separate a full-width row from the one above it.
     * @param context context providing display density
     * @return row layout parameters
     */
    private static LinearLayout.LayoutParams spaced(Context context) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = LessonStyle.dp(context, 12);
        return size;
    }
}
