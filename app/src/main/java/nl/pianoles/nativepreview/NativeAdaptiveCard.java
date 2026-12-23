package nl.pianoles.nativepreview;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import nl.pianoles.Translations;

/** Show the repeated timing evidence and let the learner choose the transition tempo. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
final class NativeAdaptiveCard extends LinearLayout {
    /**
     * Show localized evidence and focus/retest actions matching the web report.
     * @param context host dialog context
     * @param plan prepared transition and its historical input and tempo
     * @param launch callback to open the selected lesson
     */
    NativeAdaptiveCard(Context context, NativeAdaptivePractice.Plan plan, NativeAdaptivePractice.Launcher launch) {
        super(context);
        int padding = LessonStyle.dp(context, 12);
        setPadding(padding, padding, padding, padding);
        setOrientation(VERTICAL);
        setBackground(LessonStyle.surface(context, LessonStyle.SELECTED, 0, 12));

        TextView heading = LessonStyle.label(context, Translations.text("adaptive_title", plan.target),
                16f, LessonStyle.TEXT, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        addView(heading);
        if (plan.current.affected >= 2) {
            addText("adaptive_evidence", plan.current.affected, plan.current.attempts);
        } else if (plan.before.affected >= 2) {
            addText("adaptive_earlier_evidence", plan.before.affected, plan.before.attempts);
        }
        if (plan.before.attempts >= 2 && plan.current.attempts >= 2) {
            addText("adaptive_comparison", plan.originalTempo(), plan.before.errors, plan.before.assessed,
                    plan.current.errors, plan.current.assessed);
        }
        if (plan.last.assessed > 0) addText("adaptive_latest", plan.last.errors, plan.last.assessed);
        addText("adaptive_guide", plan.lead, plan.target, plan.originalTempo());
        if ("microphone".equals(plan.input)) addText("timing_microphone_note");

        LinearLayout row = new LinearLayout(context);
        TextView label = LessonStyle.label(context, Translations.text("adaptive_tempo"), 14.4f, LessonStyle.TEXT, false);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.addView(label, new LayoutParams(0, -2, 1));
        Spinner speed = new Spinner(context, Spinner.MODE_DROPDOWN);
        speed.setId(generateViewId());
        label.setLabelFor(speed.getId());
        String[] speeds = java.util.Arrays.copyOf(NativePreferences.SPEED_PERCENT_LABELS, plan.speedIndex + 1);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, speeds);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        speed.setAdapter(adapter);
        speed.setSelection(Math.max(0, plan.speedIndex - 1));
        row.addView(speed);
        addView(row, spaced());

        Button focus = LessonStyle.button(context, Translations.text("adaptive_start"), true);
        Button retest = LessonStyle.button(context, Translations.text("adaptive_retest"), false);
        addView(focus, spaced());
        addView(retest, spaced());
        focus.setOnClickListener(view -> launch.open(plan, speed.getSelectedItemPosition(), true));
        retest.setOnClickListener(view -> launch.open(plan, plan.speedIndex, false));
    }

    /** Append a localized detail to the evidence card with shared row spacing. */
    private void addText(String key, Object... values) {
        addView(LessonStyle.label(getContext(), Translations.text(key, values), 14.4f, LessonStyle.TEXT, false), spaced());
    }

    /** @return full width and the gap between evidence rows */
    private LayoutParams spaced() {
        LayoutParams size = new LayoutParams(-1, -2);
        size.topMargin = LessonStyle.dp(getContext(), 8);
        return size;
    }
}
