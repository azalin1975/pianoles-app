package nl.pianoles.nativepreview;

import nl.pianoles.R;
import nl.pianoles.Translations;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Spinner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.concurrent.Executor;
import java.util.function.IntConsumer;
import java.util.function.Consumer;

/** Present the web practice-data controls and their inline feedback in a native PianoLes dialog. */
final class NativePracticeData {
    private static final int MAX_WIDTH_DP = 1120;
    private static final int WIDE_DP = 720;
    private static final int LANDSCAPE_WIDE_DP = 600;

    private final PianoLesDialog dialog;
    private final Executor historyExecutor;
    private final NativeAdaptivePractice.Launcher adaptive;
    final NativeAdaptivePractice.Plan review;
    private final LinearLayout progress;
    private final Button export;
    private final CheckBox includeMusic;
    private final Button chooseImport;
    private final Button close;
    private final LinearLayout footerControls;
    private final LinearLayout backupActions;
    private final TextView status;
    private PianoLesDialog recordsDialog;
    private PianoLesDialog badgesDialog;
    private PianoLesDialog historicalBadges;
    private Set<String> pendingBadgeAwards;
    private LinearLayout recordsContent;
    private List<NativePracticeProgress.Row> records = Collections.singletonList(
            NativePracticeProgress.Row.message("progress_loading"));
    private String selectedVariant;
    private LinearLayout columns;
    private LinearLayout graphColumn;
    private LinearLayout details;
    private NativePracticeScoreChart chart;

    /**
     * Open the compact practice-data panel with no previous selection or status.
     * @param context activity hosting the panel
     * @param chooseDocument opens the save picker when true, or the open picker when false
     * @param adaptive prepares a proposed exercise or comparable retest
     * @param review previously chosen transition when returning from a retest
     * @param historyExecutor worker for practice history reads
     */
    NativePracticeData(Context context, Consumer<Boolean> chooseDocument, NativeAdaptivePractice.Launcher adaptive,
                       NativeAdaptivePractice.Plan review, Executor historyExecutor) {
        this.review = review;
        this.historyExecutor = historyExecutor;
        this.adaptive = adaptive;
        LinearLayout footer = new LinearLayout(context);
        backupActions = new LinearLayout(context);
        footerControls = new LinearLayout(context);
        LinearLayout.LayoutParams importSize = new LinearLayout.LayoutParams(0, -1, 1);

        progress = new LinearLayout(context);
        progress.setOrientation(LinearLayout.VERTICAL);
        showProgress(Collections.singletonList(NativePracticeProgress.Row.message("progress_loading")));

        footer.setOrientation(LinearLayout.VERTICAL);
        status = LessonStyle.label(context, "", 13.44f, LessonStyle.MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusSize = new LinearLayout.LayoutParams(-1, -2);
        statusSize.bottomMargin = LessonStyle.dp(context, 8);
        footer.addView(status, statusSize);

        includeMusic = new CheckBox(context);
        includeMusic.setText(Translations.text("backup_include_music"));
        includeMusic.setTextColor(LessonStyle.TEXT);
        includeMusic.setButtonTintList(ColorStateList.valueOf(LessonStyle.PRIMARY));
        footer.addView(includeMusic, new LinearLayout.LayoutParams(-1, -2));

        export = LessonStyle.button(context, Translations.text("export"), false);
        chooseImport = LessonStyle.button(context, Translations.text("choose_a_file_to_import"), false);
        backupActions.addView(export, new LinearLayout.LayoutParams(0, -1, 1));
        importSize.setMarginStart(LessonStyle.dp(context, 8));
        backupActions.addView(chooseImport, importSize);
        close = LessonStyle.button(context, Translations.text("close"), false);
        close.setMinimumWidth(LessonStyle.dp(context, 96));
        footerControls.addView(backupActions);
        footerControls.addView(close);
        footer.addView(footerControls, new LinearLayout.LayoutParams(-1, -2));

        dialog = new PianoLesDialog(context, Translations.text("practice_data"), progress, true, Gravity.START);
        dialog.setFixedFooter(footer);
        dialog.addHeaderAction(R.drawable.native_icon_badge, Translations.text("practice_badges"), 48, this::openBadges);
        dialog.addHeaderAction(R.drawable.native_icon_records_medals, Translations.text("progress_open_records"),
                76, this::openRecords);
        updateLayout(context.getResources().getConfiguration());
        export.setOnClickListener(view -> chooseDocument.accept(true));
        chooseImport.setOnClickListener(view -> chooseDocument.accept(false));
        close.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
    }

    /** Return whether the requested export should also contain original music files. */
    boolean includeMusic() {
        return includeMusic.isChecked();
    }

    /**
     * Adapt the action bar and chart columns to the current window without replacing the selected attempt.
     * @param configuration current available window dimensions and orientation
     */
    void updateLayout(Configuration configuration) {
        Context context = progress.getContext();
        boolean landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean wide = configuration.screenWidthDp >= (landscape ? LANDSCAPE_WIDE_DP : WIDE_DP);
        int gap = LessonStyle.dp(context, 8);
        dialog.setResponsiveWidth(configuration.screenWidthDp, MAX_WIDTH_DP);
        footerControls.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        backupActions.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -2, 1)
                : new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams closeSize = new LinearLayout.LayoutParams(-2, -2);
        if (wide) {
            closeSize.setMarginStart(gap);
            closeSize.gravity = Gravity.CENTER_VERTICAL;
        } else {
            closeSize.topMargin = gap;
            closeSize.gravity = Gravity.CENTER_HORIZONTAL;
        }
        close.setLayoutParams(closeSize);
        if (columns == null) return;
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        graphColumn.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -2, 3)
                : new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams detailsSize = wide ? new LinearLayout.LayoutParams(0, -2, 2)
                : new LinearLayout.LayoutParams(-1, -2);
        if (wide) detailsSize.setMarginStart(LessonStyle.dp(context, 20));
        else detailsSize.topMargin = gap;
        details.setLayoutParams(detailsSize);
        int plotHeight = 144;
        if (wide) plotHeight = Math.max(144, Math.min(220, Math.round(configuration.screenHeightDp * .3f)));
        if (chart != null) chart.setPlotHeight(plotHeight);
    }

    /**
     * Replace the report rows inside the existing scrollable panel.
     * @param rows localized history, comparison and record rows
     */
    void showProgress(List<NativePracticeProgress.Row> rows) {
        columns = null;
        graphColumn = null;
        details = null;
        chart = null;
        NativePracticeProgress.render(progress, rows);
    }

    /**
     * Display the score history, selected timing comparison and shared records in the panel.
     * @param report prepared chart series and practice rows from the worker
     */
    void showReport(NativePracticeProgress.Report report) {
        Context context = progress.getContext();
        setRecords(report.records);
        if (report.series.isEmpty()) {
            List<NativePracticeProgress.Row> rows = new ArrayList<>(report.level);
            rows.addAll(report.activity);
            rows.add(NativePracticeProgress.Row.heading("progress_comparison"));
            rows.add(NativePracticeProgress.Row.message("progress_no_attempts"));
            showProgress(rows);
            return;
        }

        progress.removeAllViews();
        chart = null;
        LinearLayout level = new LinearLayout(context);
        level.setOrientation(LinearLayout.VERTICAL);
        NativePracticeProgress.render(level, report.level);
        progress.addView(level, new LinearLayout.LayoutParams(-1, -2));
        columns = new LinearLayout(context);
        graphColumn = new LinearLayout(context);
        graphColumn.setOrientation(LinearLayout.VERTICAL);
        details = new LinearLayout(context);
        details.setOrientation(LinearLayout.VERTICAL);
        columns.addView(graphColumn);
        columns.addView(details);
        progress.addView(columns, reportSpacing());
        TextView heading = LessonStyle.label(context, Translations.text("progress_score_chart"), 16f, LessonStyle.TEXT, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        graphColumn.addView(heading);
        Spinner piecePicker = addReportPicker("choose_a_piece");
        Spinner variantPicker = addReportPicker("progress_variant");
        LinkedHashMap<String, List<NativePracticeProgress.Series>> grouped = new LinkedHashMap<>();
        NativePracticeProgress.Series initial = report.series.get(0);
        for (NativePracticeProgress.Series series : report.series) {
            grouped.computeIfAbsent(series.piece, key -> new ArrayList<>()).add(series);
            if (series.key.equals(selectedVariant) || (selectedVariant == null && series.reviewed)) initial = series;
        }
        List<String> pieceKeys = new ArrayList<>(grouped.keySet());
        List<String> titles = new ArrayList<>();
        for (List<NativePracticeProgress.Series> group : grouped.values()) titles.add(group.get(0).title);

        LinearLayout selection = new LinearLayout(context);
        selection.setOrientation(LinearLayout.VERTICAL);
        graphColumn.addView(selection, reportSpacing());
        updateLayout(context.getResources().getConfiguration());
        selectedVariant = initial.key;
        bindReportPicker(piecePicker, titles, pieceKeys.indexOf(initial.piece), index -> {
            List<NativePracticeProgress.Series> entries = grouped.get(pieceKeys.get(index));
            List<String> options = new ArrayList<>();
            int selected = 0;
            for (NativePracticeProgress.Series series : entries) {
                if (series.key.equals(selectedVariant) || (selectedVariant == null && series.reviewed)) selected = options.size();
                options.add(series.settings);
            }
            bindReportPicker(variantPicker, options, selected, choice -> showSeries(selection, report, entries.get(choice)));
        });
    }

    /**
     * Append a labeled native selector to the score column.
     * @param key localized picker label
     * @return the selector to populate
     */
    private Spinner addReportPicker(String key) {
        Context context = graphColumn.getContext();
        TextView label = LessonStyle.label(context, Translations.text(key), 14.4f, LessonStyle.TEXT, false);
        Spinner picker = new Spinner(context, Spinner.MODE_DROPDOWN);
        picker.setId(View.generateViewId());
        picker.setMinimumHeight(LessonStyle.dp(context, 40));
        picker.setBackgroundTintList(android.content.res.ColorStateList.valueOf(LessonStyle.MUTED));
        label.setLabelFor(picker.getId());
        graphColumn.addView(label, reportSpacing());
        graphColumn.addView(picker, reportSpacing());
        return picker;
    }

    /**
     * Replace the picker choices and select one before responding to user changes.
     * @param picker the piece or variant control
     * @param options available localized options in display order
     * @param initial index of the initially selected option
     * @param select callback that updates the dependent controls
     */
    private void bindReportPicker(Spinner picker, List<String> options, int initial, IntConsumer select) {
        Context context = picker.getContext();
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, options) {
            /** Style the collapsed selection with the same palette as the report. */
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                TextView label = LessonStyle.label(context, getItem(index), 14.4f, LessonStyle.TEXT, false);
                int padding = LessonStyle.dp(context, 8);
                label.setPadding(padding, padding, padding, padding);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                return label;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setOnItemSelectedListener(null);
        picker.setAdapter(adapter);
        picker.setEnabled(options.size() > 1);
        picker.setSelection(initial);
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int displayed = initial;

            /** Update the variant list or score report only after the selected item changes. */
            @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                if (displayed == index) return;
                displayed = index;
                select.accept(index);
            }

            /** The picker is only shown when at least one choice is available. */
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        select.accept(initial);
    }

    /**
     * Replace the chart and its details together when a variant changes.
     * @param selection score display below the pickers
     * @param report shared activity and records
     * @param series comparable attempts selected for the chart
     */
    private void showSeries(LinearLayout selection, NativePracticeProgress.Report report,
                            NativePracticeProgress.Series series) {
        Context context = selection.getContext();
        selectedVariant = series.key;
        selection.removeAllViews();
        chart = new NativePracticeScoreChart(context, series);
        selection.addView(chart, new LinearLayout.LayoutParams(-1, -2));
        if (series.plan != null) {
            selection.addView(new NativeAdaptiveCard(context, series.plan, (plan, tempo, focus) -> {
                if (adaptive.open(plan, tempo, focus)) {
                    dismiss();
                    return true;
                }
                showStatus(Translations.text("adaptive_unavailable"));
                return false;
            }), reportSpacing());
        }
        List<NativePracticeProgress.Row> rows = new ArrayList<>(report.activity);
        rows.addAll(series.comparison);
        NativePracticeProgress.render(details, rows);
        updateLayout(context.getResources().getConfiguration());
    }

    /** @return sizing and vertical spacing for a full-width report section */
    private LinearLayout.LayoutParams reportSpacing() {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = LessonStyle.dp(progress.getContext(), 8);
        return size;
    }

    /** Open all personal records in a second dialog, preserving the underlying progress selection. */
    private void openRecords() {
        Context context = progress.getContext();
        if (recordsDialog != null && recordsDialog.isShowing()) return;
        recordsContent = new LinearLayout(context);
        recordsContent.setOrientation(LinearLayout.VERTICAL);
        int padding = LessonStyle.dp(context, 12);
        recordsContent.setPadding(padding, padding, padding, padding);
        recordsContent.setBackground(LessonStyle.surface(context, LessonStyle.SELECTED, 0, 12));
        NativePracticeProgress.render(recordsContent, records);
        recordsDialog = new PianoLesDialog(context, Translations.text("progress_records"), recordsContent,
                true, Gravity.START);
        recordsDialog.addAction(Translations.text("close"), false, null);
        recordsDialog.setOnDismissListener(ignored -> showPendingBadgeNotice());
        recordsDialog.show();
    }

    /** Open the badge grid over the current practice report. */
    private void openBadges() {
        Context context = progress.getContext();
        if (badgesDialog != null && badgesDialog.isShowing()) return;
        ScrollView viewport = new ScrollView(context);
        View collection = NativeBadges.collection(context, viewport, historyExecutor);
        badgesDialog = new PianoLesDialog(context, Translations.text("practice_badges"),
                collection, false, Gravity.START, viewport);
        badgesDialog.fillWindow();
        badgesDialog.addAction(Translations.text("close"), false, null);
        badgesDialog.setOnDismissListener(ignored -> showPendingBadgeNotice());
        badgesDialog.show();
    }

    /**
     * Announce retrospective awards as one modal when the report remains the active screen.
     * @param awards known course and practice award identifiers
     */
    void showHistoricalBadges(Set<String> awards) {
        pendingBadgeAwards = awards;
        showPendingBadgeNotice();
    }

    /** Present the pending notice when the report has no other open child dialog. */
    private void showPendingBadgeNotice() {
        if (pendingBadgeAwards == null || !dialog.isShowing() || (recordsDialog != null && recordsDialog.isShowing())
                || (badgesDialog != null && badgesDialog.isShowing())
                || (historicalBadges != null && historicalBadges.isShowing())) return;
        historicalBadges = NativeBadgeNotices.showHistorical(progress.getContext(), pendingBadgeAwards);
        pendingBadgeAwards = null;
    }

    /**
     * Keep the record list synchronized with the same snapshot used for progress.
     * @param rows records, or a localized storage error if the snapshot failed
     */
    void setRecords(List<NativePracticeProgress.Row> rows) {
        records = rows;
        if (recordsDialog != null && recordsDialog.isShowing()) NativePracticeProgress.render(recordsContent, rows);
    }

    /** @return whether this particular opening of the panel is still visible */
    boolean isShowing() {
        return dialog.isShowing();
    }

    /** Dismiss this panel when the owning activity closes. */
    void dismiss() {
        pendingBadgeAwards = null;
        if (historicalBadges != null) historicalBadges.dismiss();
        if (recordsDialog != null) recordsDialog.dismiss();
        if (badgesDialog != null) badgesDialog.dismiss();
        dialog.dismiss();
    }

    /**
     * Disable document actions while the worker is handling the current operation.
     * @param busy whether a read, export or import is in progress
     */
    void setBusy(boolean busy) {
        for (Button action : new Button[] {export, chooseImport}) {
            action.setEnabled(!busy);
            action.setAlpha(busy ? .55f : 1f);
        }
    }

    /**
     * Report the current operation inline and allow the next action.
     * @param message localized status shown below the actions
     */
    void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        setBusy(false);
    }
}
