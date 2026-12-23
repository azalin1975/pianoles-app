package nl.pianoles.nativepreview;

import nl.pianoles.R;
import nl.pianoles.Translations;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;

import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

/** Render the tour instructions with the same surface, controls and icons as the lesson. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
final class NativeTourCard extends ScrollView {
    private static final int STEP_COLOR = 0xffcab6fb;
    private static final int PADDING_DP = 16;
    private static final int GAP_DP = 8;

    private final TextView progress;
    private final TextView title;
    private final TextView description;
    private final ImageView icon;
    private final Button back;
    private final Button next;
    private final Button lessons;

    /**
     * Build a scrollable tour card so the actions remain reachable on short screens
     * and with enlarged Android text.
     * @param context activity context
     * @param skipTour completes the tour from any step
     * @param previousStep returns to the preceding step
     * @param nextStep advances or completes the tour
     * @param openLessons completes the tour and opens the course
     */
    NativeTourCard(Context context, Runnable skipTour, Runnable previousStep, Runnable nextStep, Runnable openLessons) {
        super(context);
        int padding = LessonStyle.dp(context, PADDING_DP);
        LinearLayout content = new LinearLayout(context);
        LinearLayout top = new LinearLayout(context);
        LinearLayout heading = new LinearLayout(context);
        LinearLayout.LayoutParams titleSize = new LinearLayout.LayoutParams(0, -2, 1);
        ImageButton skip = LessonStyle.transportButton(context, R.drawable.native_icon_xmark, Translations.text("skip"));
        int targetSize = LessonStyle.dp(context, 48);
        back = LessonStyle.button(context, Translations.text("back"), false);
        next = LessonStyle.button(context, Translations.text("next"), true);
        lessons = LessonStyle.button(context, Translations.text("intro_lessons"), false);
        LessonStyle.icon(lessons, R.drawable.native_icon_book_open, LessonStyle.TEXT);
        lessons.setOnClickListener(view -> openLessons.run());
        LinearLayout actions = new LinearLayout(context);
        LinearLayout.LayoutParams skipSize = new LinearLayout.LayoutParams(targetSize, targetSize);
        LinearLayout.LayoutParams spacerSize = new LinearLayout.LayoutParams(0, 0, 1);
        back.setMaxLines(1);
        next.setMaxLines(1);

        setBackground(LessonStyle.surface(context,
                LessonStyle.OVERLAY_FILL, LessonStyle.OVERLAY_BORDER, LessonStyle.OVERLAY_RADIUS_DP));
        setClipToOutline(true);
        setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, padding, padding, padding);
        addView(content, new LayoutParams(-1, -2));

        progress = LessonStyle.label(context, "", 14, STEP_COLOR, false);
        title = LessonStyle.label(context, "", 18, LessonStyle.TEXT, true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            title.setAccessibilityHeading(true);
        }
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        description = LessonStyle.label(context, "", 13.6f, LessonStyle.MUTED, false);
        description.setLineSpacing(LessonStyle.dp(context, 3), 1);
        icon = new ImageView(context);
        icon.setImageTintList(ColorStateList.valueOf(STEP_COLOR));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(progress, new LinearLayout.LayoutParams(0, -2, 1));
        skipSize.setMarginStart(LessonStyle.dp(context, 10));
        top.addView(skip, skipSize);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(icon, new LinearLayout.LayoutParams(padding, padding));
        titleSize.setMarginStart(LessonStyle.dp(context, 10));
        heading.addView(title, titleSize);
        spacerSize.setMarginStart(LessonStyle.dp(context, GAP_DP));
        actions.addView(back, new LinearLayout.LayoutParams(-2, -2));
        actions.addView(new Space(context), spacerSize);
        actions.addView(next, new LinearLayout.LayoutParams(-2, -2));
        content.addView(top, new LinearLayout.LayoutParams(-1, -2));
        content.addView(heading, spaced(GAP_DP));
        content.addView(description, spaced(GAP_DP));
        content.addView(lessons, spaced(GAP_DP));
        content.addView(actions, spaced(12));
        skip.setOnClickListener(view -> skipTour.run());
        back.setOnClickListener(view -> previousStep.run());
        next.setOnClickListener(view -> nextStep.run());
    }

    /**
     * Update the visible instructions and navigation state without rebuilding the card.
     * @param titleText localized step heading
     * @param message localized step instructions
     * @param iconResource Font Awesome drawable matching the web step
     * @param step zero-based step index
     * @param count total number of steps
     * @param showLessons whether this step offers the course shortcut
     */
    void showStep(String titleText, String message, int iconResource, int step, int count, boolean showLessons) {
        progress.setText(Translations.text("tour_progress", step + 1, count));
        title.setText(titleText);
        description.setText(message);
        icon.setImageResource(iconResource);
        lessons.setVisibility(showLessons ? VISIBLE : GONE);
        back.setEnabled(step > 0);
        back.setAlpha(step > 0 ? 1f : .45f);
        next.setText(step == count - 1 ? Translations.text("get_started") : Translations.text("next"));
        scrollTo(0, 0);
    }

    /**
     * Create full-width layout parameters with a gap above the next element.
     * @param gap spacing in density-independent pixels
     * @return margins for the vertical content column
     */
    private LinearLayout.LayoutParams spaced(int gap) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = LessonStyle.dp(getContext(), gap);
        return size;
    }

}
