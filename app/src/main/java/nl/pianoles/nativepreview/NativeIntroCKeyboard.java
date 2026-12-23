package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import nl.pianoles.Translations;

/** Renders the course keyboard for discovering C or identifying written notes. */
final class NativeIntroCKeyboard {
    private static final int WHITE_KEYS_PER_OCTAVE = 7;
    private static final int[] BLACK_POSITIONS = {0, 1, 3, 4, 5, 7, 8, 10, 11, 12};
    private static final int TARGET_C = 7;
    private static final int HEIGHT_DP = 128;
    private static final int BLACK_HEIGHT_DP = 77;
    private static final int WHITE = 0xfffffaf4;
    private static final int BLACK = 0xff321e30;
    private static final int BORDER = 0xffd9c7d6;
    private static final int MARKED_WHITE = 0xffd9c1e0;
    private static final int MARKED_BLACK = 0xff795280;
    private static final int BLACK_KEY_OUTLINE = 0xfff2c879;

    private final Context context;
    private final TextView feedback;
    private final Runnable onFound;
    private final int staffKey;
    private boolean firstBlack;
    private boolean secondBlack;
    private boolean found;

    /**
     * Bind feedback and completion to the surrounding lesson.
     * @param context owner of the accessible key buttons
     * @param feedback text that announces the current task and each response
     * @param onFound enables the action to proceed to the exercise
     * @param staffKey white-key offset from middle C, or -1 for the C discovery activity
     */
    NativeIntroCKeyboard(Context context, TextView feedback, Runnable onFound, int staffKey) {
        this.context = context;
        this.feedback = feedback;
        this.onFound = onFound;
        this.staffKey = staffKey;
    }

    /**
     * Lay out one or two octaves with narrower black keys centred on the white-key boundaries.
     * @return the keyboard with a fixed height expressed in density-independent pixels
     */
    View create() {
        FrameLayout keyboard = new FrameLayout(context);
        LinearLayout whiteRow = new LinearLayout(context);
        LinearLayout blackRow = new LinearLayout(context);
        int whiteCount = staffKey < 0 ? 2 * WHITE_KEYS_PER_OCTAVE : WHITE_KEYS_PER_OCTAVE;
        int cursor = 0;
        keyboard.setMinimumHeight(LessonStyle.dp(context, HEIGHT_DP));
        keyboard.addView(whiteRow, new FrameLayout.LayoutParams(-1, LessonStyle.dp(context, HEIGHT_DP)));
        keyboard.addView(blackRow, new FrameLayout.LayoutParams(-1, LessonStyle.dp(context, BLACK_HEIGHT_DP)));
        for (int position = 0; position < whiteCount; position++) {
            whiteRow.addView(key(position, false, position + 1), new LinearLayout.LayoutParams(0, -1, 1));
        }
        // Four units equal one white key, so a black key needs two units centred on a boundary.
        for (int index = 0; index < BLACK_POSITIONS.length; index++) {
            int position = BLACK_POSITIONS[index];
            if (position >= whiteCount) break;
            int start = position * 4 + 3;
            blackRow.addView(new View(context), new LinearLayout.LayoutParams(0, 1, start - cursor));
            blackRow.addView(key(position, true, index + 1), new LinearLayout.LayoutParams(0, -1, 2));
            cursor = start + 2;
        }
        blackRow.addView(new View(context), new LinearLayout.LayoutParams(0, 1, whiteCount * 4 - cursor));
        return keyboard;
    }

    /**
     * Create one key button with an accessible label that leaves the target for the student to find.
     * @param position white-key index or the index to the left of the black key
     * @param black whether this key belongs to the overlaid row
     * @param number one-based ordinal within its colour
     * @return keyboard action matching the course colours
     */
    private Button key(int position, boolean black, int number) {
        boolean example = staffKey < 0 && (black ? position < 2 : position == 0);
        Button button = LessonStyle.button(context, "", false);
        button.setMinimumHeight(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, LessonStyle.dp(context, 8));
        button.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        button.setTextColor(BLACK);
        button.setContentDescription(Translations.text(black ? "intro_c_black_key" : "intro_c_white_key", number));
        button.setBackground(keySurface(context, black, example));
        if (!black && example) {
            button.setText(Translations.text("intro_c_note"));
            button.setContentDescription(button.getText());
        }
        button.setOnClickListener(view -> press(button, position, black));
        return button;
    }

    /**
     * Draw a key in the course colours. Black keys show the same gold outline for mouse hover
     * and keyboard focus as the web keyboard.
     * @param context context that provides the display density
     * @param black whether this is a black key
     * @param marked whether the key is an example or a correct answer
     * @return a key background whose outline follows the button state
     */
    static GradientDrawable keySurface(Context context, boolean black, boolean marked) {
        if (!black) return LessonStyle.surface(context, marked ? MARKED_WHITE : WHITE, BORDER, 4);
        GradientDrawable surface = LessonStyle.surface(context, marked ? MARKED_BLACK : BLACK, 0, 4);
        ColorStateList outline = new ColorStateList(
                new int[][]{{android.R.attr.state_hovered}, {android.R.attr.state_focused}, {}},
                new int[]{BLACK_KEY_OUTLINE, BLACK_KEY_OUTLINE, Color.TRANSPARENT});
        surface.setStroke(LessonStyle.dp(context, 2), outline);
        return surface;
    }

    /**
     * Record a distinct black key or check the white key after both black keys have been found.
     * @param button key pressed by the learner
     * @param position white-key index or the index to the left of the black key
     * @param black whether the learner chose a black key
     */
    private void press(Button button, int position, boolean black) {
        if (found) return;
        if (staffKey >= 0) {
            found = !black && position == staffKey;
            feedback.setText(Translations.text(found ? "intro_answer_right" : "intro_answer_retry"));
            if (found) {
                button.setBackground(keySurface(context, false, true));
                onFound.run();
            }
            return;
        }
        if (!firstBlack || !secondBlack) {
            if (!black || position < TARGET_C || position > TARGET_C + 1) {
                feedback.setText(Translations.text("intro_c_try_pair"));
                return;
            }
            if (position == TARGET_C) firstBlack = true;
            else secondBlack = true;
            button.setSelected(true);
            button.setBackground(keySurface(context, true, true));
            feedback.setText(Translations.text(firstBlack && secondBlack ? "intro_c_find_white" : "intro_c_find_pair"));
            return;
        }
        if (black || position != TARGET_C) {
            feedback.setText(Translations.text("intro_c_try_white"));
            return;
        }
        found = true;
        button.setText(Translations.text("intro_c_note"));
        button.setContentDescription(button.getText());
        button.setBackground(keySurface(context, false, true));
        feedback.setText(Translations.text("intro_c_found"));
        onFound.run();
    }
}
