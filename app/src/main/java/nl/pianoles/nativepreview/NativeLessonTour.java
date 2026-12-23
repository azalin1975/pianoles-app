package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import nl.pianoles.R;

import java.util.function.Consumer;

/** Guide the user through the actual lesson controls with a modal explanation and spotlight. */
final class NativeLessonTour {
    private static final int FIRST_SETTINGS_STEP = 4;
    private static final int LESSONS_STEP = 8;
    private static final int CARD_MARGIN_DP = 12;
    private static final int CARD_MAX_WIDTH_DP = 420;
    private static final int[] ICONS = {
            R.drawable.native_icon_keyboard, R.drawable.native_icon_caret_down,
            R.drawable.native_icon_transport_play, R.drawable.native_icon_music, R.drawable.native_icon_microphone,
            R.drawable.native_icon_transport_play, R.drawable.native_icon_sliders,
            R.drawable.native_icon_keyboard, R.drawable.native_icon_book_open, R.drawable.native_icon_chart_line
    };
    private static final String[] TITLES = {
            "welcome_to_pianoles", "choose_a_piece", "listen_and_play_along", "music_symbols", "choose_how_to_play",
            "choose_a_practice_mode", "make_practice_your_own", "choose_your_display", "intro_lessons", "practice_data"
    };
    private static final String[] DESCRIPTIONS = {
            "tour_welcome_description",
            "tour_piece_description",
            "tour_transport_description",
            "music_symbols_reminder",
            "tour_input_description",
            "tour_practice_description",
            "tour_tempo_description",
            "tour_display_description",
            "tour_lessons_description",
            "tour_data_description"
    };

    private final View host;
    private final NativePreferences preferences;
    private final Consumer<Boolean> setSettingsOpen;
    private final View[] targets;
    private final Consumer<Boolean> afterDismiss;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect visibleTarget = new Rect();
    private final RectF spotlight = new RectF();
    private final Point hostOrigin = new Point();
    private final int[] hostScreen = new int[2];
    private final int[] overlayScreen = new int[2];
    private Dialog dialog;
    private FrameLayout overlay;
    private NativeTourCard card;
    private int stepIndex;
    private boolean openLessons;

    /**
     * Create the tour for the lesson.
     * @param host lesson surface that draws the spotlight under the modal window
     * @param preferences local store used to record completion
     * @param setSettingsOpen exposes the settings controls used by later steps
     * @param targets live lesson controls in tour order
     * @param afterDismiss continues onboarding after the overlay closes
     */
    NativeLessonTour(View host, NativePreferences preferences, Consumer<Boolean> setSettingsOpen, View[] targets, Consumer<Boolean> afterDismiss) {
        this.host = host;
        this.preferences = preferences;
        this.setSettingsOpen = setSettingsOpen;
        this.targets = targets;
        this.afterDismiss = afterDismiss;
    }

    /** @return whether the tour owns the current modal interaction */
    boolean isShowing() { return dialog != null && dialog.isShowing(); }

    /** Open the first step and prevent touches from reaching the highlighted controls. */
    void show() {
        if (isShowing()) return;
        stepIndex = 0;
        openLessons = false;
        dialog = new Dialog(host.getContext());
        overlay = new FrameLayout(host.getContext()) {
            /** Draw the spotlight below the tour instructions in window coordinates. */
            @Override
            protected void dispatchDraw(Canvas canvas) {
                drawSpotlight(canvas);
                super.dispatchDraw(canvas);
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            overlay.setAccessibilityPaneTitle(Translations.text("getting_started_with_pianoles"));
        }
        card = new NativeTourCard(host.getContext(), this::finishTour, this::moveBack, this::advance, this::chooseLessons);
        // The spotlight and its card share physical screen coordinates in both layout directions.
        @android.annotation.SuppressLint("RtlHardcoded")
        FrameLayout.LayoutParams cardSize = new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT);
        overlay.addView(card, cardSize);
        overlay.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) positionCard();
        });

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(overlay);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(window -> restoreLesson());
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        dialog.show();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        renderStep();
    }

    /** Close the modal when the activity is destroyed without recording completion. */
    void dismiss() {
        if (isShowing()) dialog.dismiss();
    }

    /** Restore the lesson and remove the overlay on any dismissal. */
    private void restoreLesson() {
        dialog = null;
        overlay = null;
        card = null;
        setSettingsOpen.accept(false);
        host.invalidate();
        afterDismiss.accept(openLessons);
    }

    /** Update the instructions and reveal their target without operating it. */
    private void renderStep() {
        card.showStep(Translations.text(TITLES[stepIndex]), Translations.text(DESCRIPTIONS[stepIndex]), ICONS[stepIndex], stepIndex, TITLES.length, stepIndex == LESSONS_STEP);
        setSettingsOpen.accept(stepIndex >= FIRST_SETTINGS_STEP && stepIndex <= LESSONS_STEP);
        revealTarget();
    }

    /**
     * Wait for the menu or orientation change to finish laying out the target.
     * Scroll the actual control into view before choosing the dialog position.
     */
    void revealTarget() {
        if (!isShowing()) return;
        host.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            /** Apply placement once the current view hierarchy has been measured. */
            @Override
            public boolean onPreDraw() {
                host.getViewTreeObserver().removeOnPreDrawListener(this);
                if (isShowing()) scrollToTarget();
                return true;
            }
        });
        host.invalidate();
    }

    /** Scroll the real control into view before placing the instruction card. */
    private void scrollToTarget() {
        View target = targets[stepIndex];
        Rect scrollBounds = new Rect(0, 0, target.getWidth(), target.getHeight());
        target.requestRectangleOnScreen(scrollBounds, true);
        positionCard();
        overlay.invalidate();
    }

    /**
     * Dock the card beside the spotlight in dialog coordinates. The activity
     * and dialog can have different system bar insets, so their shared visible
     * area is measured in screen coordinates before placing the card.
     */
    private void positionCard() {
        if (!isShowing() || overlay.getWidth() == 0 || !readSpotlight()) return;

        int margin = LessonStyle.dp(host.getContext(), CARD_MARGIN_DP);
        int maxWidth = LessonStyle.dp(host.getContext(), CARD_MAX_WIDTH_DP);
        host.getLocationOnScreen(hostScreen);
        overlay.getLocationOnScreen(overlayScreen);
        int hostLeft = hostScreen[0] - overlayScreen[0];
        int hostTop = hostScreen[1] - overlayScreen[1];
        int left = Math.max(0, hostLeft) + margin;
        int top = Math.max(0, hostTop) + margin;
        int right = Math.min(overlay.getWidth(), hostLeft + host.getWidth()) - margin;
        int bottom = Math.min(overlay.getHeight(), hostTop + host.getHeight()) - margin;

        int above = Math.round(hostTop + spotlight.top) - margin;
        int below = Math.round(hostTop + spotlight.bottom) + margin;
        int beside = Math.round(hostLeft + spotlight.left) - margin;
        boolean placeBeside = host.getWidth() > host.getHeight() && beside > left + (right - left) * .6f;
        boolean placeAbove = !placeBeside && above - top > bottom - below;
        if (placeBeside) {
            right = beside;
        } else if (placeAbove) {
            bottom = above;
        } else {
            top = below;
        }

        int width = Math.min(maxWidth, right - left);
        int availableHeight = bottom - top;
        if (width <= 0 || availableHeight <= 0) return;
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(availableHeight, View.MeasureSpec.AT_MOST));
        int height = card.getMeasuredHeight();
        int x = left + (right - left - width) / 2;
        int y = top;
        if (placeAbove) y = bottom - height;
        else if (placeBeside) y = top + (availableHeight - height) / 2;

        FrameLayout.LayoutParams size = (FrameLayout.LayoutParams) card.getLayoutParams();
        if (size.width == width && size.height == height && size.leftMargin == x && size.topMargin == y) return;
        size.width = width;
        size.height = height;
        size.leftMargin = x;
        size.topMargin = y;
        card.setLayoutParams(size);
    }

    /** @return whether the live target has visible bounds in lesson coordinates */
    private boolean readSpotlight() {
        if (!host.getGlobalVisibleRect(visibleTarget, hostOrigin)) return false;
        if (!targets[stepIndex].getGlobalVisibleRect(visibleTarget)) return false;
        visibleTarget.offset(-hostOrigin.x, -hostOrigin.y);
        spotlight.set(visibleTarget);
        int padding = LessonStyle.dp(host.getContext(), 4);
        spotlight.inset(-padding, -padding);
        return true;
    }

    /**
     * Dim the lesson or menu beneath the tour while highlighting the active control.
     * @param canvas tour overlay canvas in pixels
     */
    private void drawSpotlight(Canvas canvas) {
        if (!isShowing() || !readSpotlight()) return;
        host.getLocationOnScreen(hostScreen);
        overlay.getLocationOnScreen(overlayScreen);
        spotlight.offset(hostScreen[0] - overlayScreen[0], hostScreen[1] - overlayScreen[1]);
        int saved = canvas.save();
        canvas.clipOutRect(spotlight);
        canvas.drawColor(0xb8101118);
        canvas.restoreToCount(saved);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(LessonStyle.dp(host.getContext(), 2));
        paint.setColor(0xffd4beff);
        int radius = LessonStyle.dp(host.getContext(), 10);
        canvas.drawRoundRect(spotlight, radius, radius, paint);
    }

    /** Return to the preceding step while keeping the dialog open. */
    private void moveBack() {
        stepIndex -= 1;
        renderStep();
    }

    /** Finish the tour and open the lessons chosen on its dedicated step. */
    private void chooseLessons() {
        openLessons = true;
        finishTour();
    }

    /** Save explicit completion or skipping and dismiss the tour. */
    private void finishTour() {
        preferences.markTourSeen();
        dismiss();
    }

    /** Advance one step or persist completion and dismiss from the last step. */
    private void advance() {
        if (stepIndex == TITLES.length - 1) {
            finishTour();
            return;
        }
        stepIndex += 1;
        renderStep();
    }
}
