package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.content.Context;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;

/** Let the learner choose the first and last bar and whether to repeat them. */
final class NativePassagePicker {
    private static final int ERROR_COLOR = 0xffffb3b9;

    final LinearLayout view;
    private final Spinner first;
    private final Spinner last;
    private final TextView status;
    private boolean repeat;

    /**
     * Build the bar pickers, repeat switch and message for an empty selection.
     * @param context activity context
     * @param bars printed bar numbers of the current piece
     * @param current active passage, or null to start with the opening bars
     */
    NativePassagePicker(Context context, List<Integer> bars, NativePassage current) {
        LinearLayout range = new LinearLayout(context);
        view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        first = addBarPicker(range, bars, "passage_first", 0);
        last = addBarPicker(range, bars, "passage_last", 6);
        first.setSelection(current == null ? 0 : current.first);
        last.setSelection(current == null ? Math.min(1, bars.size() - 1) : current.last);
        repeat = current == null || current.repeat;
        keepBarOrder(first, () -> {
            if (last.getSelectedItemPosition() < first.getSelectedItemPosition()) last.setSelection(first.getSelectedItemPosition());
        });
        keepBarOrder(last, () -> {
            if (first.getSelectedItemPosition() > last.getSelectedItemPosition()) first.setSelection(last.getSelectedItemPosition());
        });
        view.addView(range);
        view.addView(NativeSettings.createSwitch(context, Translations.text("passage_repeat"), repeat, enabled -> repeat = enabled));
        status = LessonStyle.label(context, "", 13.4f, ERROR_COLOR, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        view.addView(status);
    }

    /**
     * Add one labeled bar picker that shares the row equally with the other one.
     * @param row horizontal container
     * @param bars printed bar numbers
     * @param key translation key of the label
     * @param margin space before the picker in density-independent units
     * @return dropdown whose position is the zero-based bar index
     */
    private static Spinner addBarPicker(LinearLayout row, List<Integer> bars, String key, int margin) {
        Context context = row.getContext();
        LinearLayout column = new LinearLayout(context);
        Spinner picker = new Spinner(context, Spinner.MODE_DROPDOWN);
        ArrayAdapter<Integer> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, bars);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setContentDescription(Translations.text(key));
        picker.setMinimumHeight(LessonStyle.dp(context, 44));
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(LessonStyle.label(context, Translations.text(key), 12.8f, LessonStyle.MUTED, true));
        column.addView(picker, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(LessonStyle.dp(context, margin));
        row.addView(column, params);
        return picker;
    }

    /**
     * Move the other end of the range along when a new choice would reverse it.
     * @param picker control the learner changes
     * @param adjust corrects the other picker if necessary
     */
    private void keepBarOrder(Spinner picker, Runnable adjust) {
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            /** Clear an earlier message and restore the order of the range. */
            @Override public void onItemSelected(AdapterView<?> parent, View item, int position, long id) {
                status.setVisibility(View.GONE);
                adjust.run();
            }

            /** The fixed list of bars always keeps a selection. */
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    /** @return the chosen bars and repeat setting, always in score order */
    NativePassage selected() {
        int start = first.getSelectedItemPosition();
        return new NativePassage(start, Math.max(start, last.getSelectedItemPosition()), repeat);
    }

    /** Explain why the chosen bars cannot be practised in the current hand mode. */
    void showEmptySelection() {
        status.setText(Translations.text("passage_empty"));
        status.setVisibility(View.VISIBLE);
    }
}
