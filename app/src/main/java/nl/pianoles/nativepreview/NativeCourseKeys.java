package nl.pianoles.nativepreview;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import nl.pianoles.Translations;

/** Asks the learner to find keys, such as the next step of a scale or the rest of a chord. */
final class NativeCourseKeys {
    private static final int HEIGHT_DP = 128;
    private static final int BLACK_HEIGHT_DP = 77;
    private static final int LABEL_PADDING_DP = 8;
    private static final int BLACK_LABEL_SP = 11;
    private static final int SMALLEST_LABEL_SP = 7;
    private static final int KEY_UNITS = 4;
    private static final int BLACK_KEY_UNITS = 2;
    private static final int BLACK_KEY_OFFSET = 3;
    private static final int PITCHES = 12;
    private static final int TAP_LENGTH = 70;
    private static final int SEQUENCE_STEP = 45;
    private static final int CHORD_LENGTH = 180;
    private static final int RESULT_DELAY = 60;
    private static final int INK = 0xff321e30;

    private final Context context;
    private final JSONObject task;
    private final TextView feedback;
    private final NativeCourseAudio audio;
    private final Consumer<Boolean> onSolved;
    private final List<Integer> given;
    private final List<Integer> answer;
    private final Set<Integer> found = new HashSet<>();
    private final String[] names;
    private boolean clean = true;

    /**
     * Prepare one keyboard assignment.
     * @param context owner of the accessible key buttons
     * @param task lowest key, number of white keys, given and expected pitches, and feedback keys
     * @param feedback text that announces each response
     * @param audio plays the pressed key and the completed answer
     * @param onSolved reports whether the assignment was solved without a mistake
     */
    NativeCourseKeys(Context context, JSONObject task, TextView feedback, NativeCourseAudio audio,
                     Consumer<Boolean> onSolved) {
        this.context = context;
        this.task = task;
        this.feedback = feedback;
        this.audio = audio;
        this.onSolved = onSolved;
        given = pitches(task.optJSONArray("given"));
        answer = pitches(task.optJSONArray("answer"));
        names = Translations.text(task.optBoolean("flats") ? "course_note_names_flat" : "course_note_names_sharp")
                .split(" ");
    }

    /**
     * Read an optional list of MIDI pitches.
     * @param source JSON numbers, or null
     * @return the pitches in their authored order
     */
    private static List<Integer> pitches(JSONArray source) {
        List<Integer> result = new ArrayList<>();
        if (source == null) return result;
        for (int index = 0; index < source.length(); index++) result.add(source.optInt(index));
        return result;
    }

    /**
     * Lay out the white keys with narrower black keys centred on their boundaries.
     * @return the keyboard with a fixed height expressed in density-independent pixels
     */
    View create() {
        FrameLayout keyboard = new FrameLayout(context);
        LinearLayout whiteRow = new LinearLayout(context);
        LinearLayout blackRow = new LinearLayout(context);
        int whiteCount = task.optInt("whites");
        int whites = 0;
        int blacks = 0;
        int cursor = 0;
        keyboard.setMinimumHeight(LessonStyle.dp(context, HEIGHT_DP));
        keyboard.addView(whiteRow, new FrameLayout.LayoutParams(-1, LessonStyle.dp(context, HEIGHT_DP)));
        keyboard.addView(blackRow, new FrameLayout.LayoutParams(-1, LessonStyle.dp(context, BLACK_HEIGHT_DP)));
        for (int midi = task.optInt("low"); whites < whiteCount; midi++) {
            if (isBlack(midi)) {
                int start = (whites - 1) * KEY_UNITS + BLACK_KEY_OFFSET;
                blackRow.addView(new View(context), new LinearLayout.LayoutParams(0, 1, start - cursor));
                blackRow.addView(key(midi, ++blacks), new LinearLayout.LayoutParams(0, -1, BLACK_KEY_UNITS));
                cursor = start + BLACK_KEY_UNITS;
            } else {
                whiteRow.addView(key(midi, ++whites), new LinearLayout.LayoutParams(0, -1, 1));
            }
        }
        blackRow.addView(new View(context), new LinearLayout.LayoutParams(0, 1, whiteCount * KEY_UNITS - cursor));
        return keyboard;
    }

    /**
     * Tell the colour of a key from its pitch.
     * @param midi MIDI pitch
     * @return whether this is a black key
     */
    private static boolean isBlack(int midi) {
        switch (midi % PITCHES) {
            case 1: case 3: case 6: case 8: case 10: return true;
            default: return false;
        }
    }

    /**
     * Create one key whose accessible label does not reveal the pitch before it is found.
     * @param midi MIDI pitch of the key
     * @param number one-based ordinal within its colour
     * @return keyboard action matching the course colours
     */
    private Button key(int midi, int number) {
        boolean black = isBlack(midi);
        Button button = LessonStyle.button(context, "", false);
        button.setMinimumHeight(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, LessonStyle.dp(context, LABEL_PADDING_DP));
        button.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        button.setTextColor(black ? 0xffffffff : INK);
        button.setMaxLines(1);
        if (black) {
            button.setAutoSizeTextTypeUniformWithConfiguration(
                    SMALLEST_LABEL_SP, BLACK_LABEL_SP, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        button.setContentDescription(Translations.text(black ? "intro_c_black_key" : "intro_c_white_key", number));
        button.setBackground(NativeIntroCKeyboard.keySurface(context, black, false));
        if (given.contains(midi)) mark(button, midi);
        button.setOnClickListener(view -> press(button, midi));
        return button;
    }

    /**
     * Show the localized pitch name on a given or correctly chosen key.
     * @param button keyboard button
     * @param midi MIDI pitch of the key
     */
    private void mark(Button button, int midi) {
        button.setText(names[midi % PITCHES]);
        button.setContentDescription(button.getText());
        button.setBackground(NativeIntroCKeyboard.keySurface(context, isBlack(midi), true));
    }

    /**
     * Play a key, check it against the remaining answer and explain a mistake.
     * @param button pressed keyboard button
     * @param midi MIDI pitch of the key
     */
    private void press(Button button, int midi) {
        playTap(midi);
        if (found.size() == answer.size() || given.contains(midi) || found.contains(midi)) return;
        boolean expected = task.optBoolean("ordered") ? midi == answer.get(found.size()) : answer.contains(midi);
        if (!expected) {
            JSONObject hints = task.optJSONObject("hints");
            String retry = task.optString("retry");
            clean = false;
            if (hints != null) retry = hints.optString(String.valueOf(midi), retry);
            feedback.setText(Translations.text(retry));
            return;
        }
        found.add(midi);
        mark(button, midi);
        if (found.size() < answer.size()) {
            feedback.setText(Translations.text("course_keys_left", answer.size() - found.size()));
            return;
        }
        feedback.setText(Translations.text(task.optString("done", "intro_answer_right")));
        playAnswer(midi);
        onSolved.accept(clean);
    }

    /**
     * Sound a single key.
     * @param midi MIDI pitch of the key
     */
    private void playTap(int midi) {
        List<ScoreNote> notes = new ArrayList<>();
        notes.add(NativeCourseAudio.note(0, TAP_LENGTH, midi));
        audio.play(notes);
    }

    /**
     * Follow the last key with the full answer as a rising sequence or a chord, when the task asks for it.
     * @param last MIDI pitch of the key that completed the answer
     */
    private void playAnswer(int last) {
        List<ScoreNote> notes = new ArrayList<>();
        List<Integer> pitches = new ArrayList<>(given);
        String form = task.optString("play");
        pitches.addAll(answer);
        notes.add(NativeCourseAudio.note(0, RESULT_DELAY, last));
        for (int index = 0; index < pitches.size(); index++) {
            if ("chord".equals(form)) {
                notes.add(NativeCourseAudio.note(RESULT_DELAY, CHORD_LENGTH, pitches.get(index)));
            } else if ("sequence".equals(form)) {
                notes.add(NativeCourseAudio.note(
                        RESULT_DELAY + index * SEQUENCE_STEP, SEQUENCE_STEP, pitches.get(index)));
            }
        }
        audio.play(notes);
    }
}
