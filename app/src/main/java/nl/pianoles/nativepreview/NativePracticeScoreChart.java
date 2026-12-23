package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import nl.pianoles.Translations;

import java.text.DateFormat;
import java.util.Date;

/** Display a chronological score series with a slider for reading each exact score. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
final class NativePracticeScoreChart extends LinearLayout implements SeekBar.OnSeekBarChangeListener {
    private static final int GRID_COLOR = 0xff51536a;
    private static final int[] TICKS = {100, 75, 50, 25, 0};

    private final NativePracticeProgress.Series series;
    private final DateFormat dates = DateFormat.getDateInstance(DateFormat.MEDIUM, Translations.locale());
    private final SeekBar position;
    private final TextView detail;
    private final Plot plot;
    private final LinearLayout frame;

    /**
     * Open the chart at its latest attempt, retaining all earlier points for inspection.
     * @param context dialog context
     * @param series nonempty chronological attempts and their record index
     */
    NativePracticeScoreChart(Context context, NativePracticeProgress.Series series) {
        super(context);
        this.series = series;
        int padding = LessonStyle.dp(context, 12);
        setPadding(padding, padding, padding, padding);
        setOrientation(VERTICAL);
        setBackground(LessonStyle.surface(context, LessonStyle.PANEL, 0, 12));

        frame = new LinearLayout(context);
        LinearLayout axis = new LinearLayout(context);
        axis.setOrientation(VERTICAL);
        axis.setGravity(Gravity.END);
        for (int tick : TICKS) {
            TextView label = LessonStyle.label(context, tick + "%", 12f, LessonStyle.MUTED, false);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            axis.addView(label, new LayoutParams(-2, tick == 0 ? -2 : 0, tick == 0 ? 0 : 1));
        }
        frame.addView(axis, new LayoutParams(-2, -1));
        plot = new Plot(context);
        LayoutParams plotSize = new LayoutParams(0, -1, 1);
        plotSize.setMarginStart(LessonStyle.dp(context, 6));
        frame.addView(plot, plotSize);
        addView(frame, new LayoutParams(-1, LessonStyle.dp(context, 144)));

        LinearLayout dateRange = new LinearLayout(context);
        dateRange.addView(LessonStyle.label(context, date(0), 12f, LessonStyle.MUTED, false),
                new LayoutParams(0, -2, 1));
        int last = series.points.size() - 1;
        if (last > 0) {
            TextView end = LessonStyle.label(context, date(last), 12f, LessonStyle.MUTED, false);
            end.setGravity(Gravity.END);
            dateRange.addView(end, new LayoutParams(0, -2, 1));
        }
        addView(dateRange, spaced());

        position = new SeekBar(context);
        position.setMax(last);
        position.setProgress(last);
        position.setEnabled(last > 0);
        position.setContentDescription(Translations.text("progress_attempt_selector"));
        position.setProgressTintList(ColorStateList.valueOf(LessonStyle.PRIMARY));
        position.setThumbTintList(ColorStateList.valueOf(LessonStyle.PRIMARY));
        addView(position, spaced());

        detail = LessonStyle.label(context, "", 14f, LessonStyle.TEXT, false);
        detail.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(detail, spaced());
        TextView legend = LessonStyle.label(context, Translations.text("progress_variant_best"), 14f, LessonStyle.TEXT, false);
        android.graphics.drawable.Drawable swatch = LessonStyle.surface(context, LessonStyle.ACCENT, 0, 4);
        int size = LessonStyle.dp(context, 8);
        swatch.setBounds(0, 0, size, size);
        legend.setCompoundDrawablesRelative(swatch, null, null, null);
        legend.setCompoundDrawablePadding(LessonStyle.dp(context, 6));
        addView(legend, spaced());

        position.setOnSeekBarChangeListener(this);
        select(last);
    }

    /**
     * Adapt the plot height in place, preserving the selected attempt.
     * @param heightDp requested plot height in density-independent pixels
     */
    void setPlotHeight(int heightDp) {
        LayoutParams size = (LayoutParams) frame.getLayoutParams();
        int height = LessonStyle.dp(getContext(), heightDp);
        if (size.height == height) return;
        size.height = height;
        frame.setLayoutParams(size);
    }

    /** @return full-width chart row with the common vertical spacing */
    private LayoutParams spaced() {
        LayoutParams size = new LayoutParams(-1, -2);
        size.topMargin = LessonStyle.dp(getContext(), 8);
        return size;
    }

    /** @return locale-formatted completion date of the indexed attempt */
    private String date(int index) {
        return dates.format(new Date(series.points.get(index).date));
    }

    /** Refresh the selected score text and the point outline for the given attempt index. */
    private void select(int index) {
        String label = Translations.text("progress_attempt_detail", index + 1, series.points.size(),
                date(index), series.points.get(index).score);
        if (index == series.bestIndex) label += " · " + Translations.text("progress_variant_best");
        detail.setText(label);
        if (android.os.Build.VERSION.SDK_INT >= 30) position.setStateDescription(label);
        plot.invalidate();
    }

    /** Repaint the active attempt when the slider moves through touch or keyboard input. */
    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
        select(progress);
    }

    /** Rely on slider progress callbacks throughout the gesture. */
    @Override public void onStartTrackingTouch(SeekBar bar) {}

    /** Keep the chosen point visible when the gesture ends. */
    @Override public void onStopTrackingTouch(SeekBar bar) {}

    /** Draw a fixed-scale grid, chronological line, record dot and active point outline. */
    private final class Plot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float inset;

        /** Create the plot and route accessible attempt selection through the slider. */
        Plot(Context context) {
            super(context);
            inset = LessonStyle.dp(context, 6);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setClickable(true);
        }

        /** @return plot x coordinate of an evenly spaced attempt, in pixels */
        private float x(int index) {
            int last = series.points.size() - 1;
            if (last == 0) return getWidth() / 2f;
            return inset + index / (float) last * (getWidth() - 2 * inset);
        }

        /** @return plot y coordinate of a score fraction, in pixels */
        private float y(float fraction) {
            return inset + (1f - fraction) * (getHeight() - 2 * inset);
        }

        /** Paint the complete series on the shared zero-to-one-hundred scale. */
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(GRID_COLOR);
            paint.setStrokeWidth(LessonStyle.dp(getContext(), 1));
            for (int tick : TICKS) {
                float height = y(tick / 100f);
                canvas.drawLine(inset, height, getWidth() - inset, height, paint);
            }
            path.reset();
            path.moveTo(x(0), y(series.points.get(0).fraction));
            for (int i = 1; i < series.points.size(); i++) path.lineTo(x(i), y(series.points.get(i).fraction));
            paint.setColor(LessonStyle.PRIMARY);
            paint.setStrokeWidth(LessonStyle.dp(getContext(), 2));
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < series.points.size(); i++) {
                boolean record = i == series.bestIndex;
                paint.setColor(record ? LessonStyle.ACCENT : LessonStyle.PRIMARY);
                canvas.drawCircle(x(i), y(series.points.get(i).fraction), LessonStyle.dp(getContext(), record ? 5 : 3), paint);
            }
            int index = position.getProgress();
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(LessonStyle.TEXT);
            paint.setStrokeWidth(LessonStyle.dp(getContext(), 1));
            canvas.drawCircle(x(index), y(series.points.get(index).fraction), LessonStyle.dp(getContext(), 5), paint);
        }

        /** Choose the nearest attempt on a tap, while allowing vertical scrolling to intercept swipes. */
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                int last = series.points.size() - 1;
                float relative = (event.getX() - inset) / Math.max(1f, getWidth() - 2 * inset);
                position.setProgress(Math.max(0, Math.min(last, Math.round(relative * last))));
                performClick();
            }
            return super.onTouchEvent(event);
        }

        /** Complete the framework click gesture after updating the slider. */
        @Override public boolean performClick() {
            return super.performClick();
        }
    }
}
