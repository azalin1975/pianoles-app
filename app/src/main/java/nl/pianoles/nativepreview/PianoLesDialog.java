package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Display app-owned prompts with a scrollable PianoLes panel and fixed actions. */
public final class PianoLesDialog extends Dialog {
    private static final int AWARD_BORDER = 0xff524a69;
    private static final int AWARD_PANEL_WIDTH_DP = 340;
    private static final int AWARD_PANEL_PADDING_DP = 53;
    private static final int AWARD_END_INSET_DP = 12;

    private final FrameLayout frame;
    private final View body;
    private final LinearLayout panel;
    private final TextView heading;
    private final LinearLayout actions;
    private View awardRibbon;
    private int awardOverhang;

    /**
     * Prepare a PianoLes modal without showing it.
     * @param context activity that owns the window
     * @param title visible heading
     * @param content body view that scrolls when space is limited
     * @param compact whether to fit the panel to the content and limit its width
     * @param headingGravity horizontal heading alignment
     */
    public PianoLesDialog(Context context, CharSequence title, View content, boolean compact, int headingGravity) {
        this(context, title, content, compact, headingGravity, new ScrollView(context));
    }

    /**
     * Prepare a PianoLes modal using the caller's configured scroll view.
     * @param context activity that owns the window
     * @param title visible heading
     * @param content body view that scrolls when space is limited
     * @param compact whether to fit the panel to the content and limit its width
     * @param headingGravity horizontal heading alignment
     * @param scroll empty scroll view that will contain the body
     */
    PianoLesDialog(Context context, CharSequence title, View content, boolean compact, int headingGravity,
            ScrollView scroll) {
        super(context);
        int margin = LessonStyle.dp(context, 16);
        int panelHeight = compact ? -2 : -1;
        int panelWidth = -1;
        frame = new FrameLayout(context);
        body = content;
        panel = new LinearLayout(context);
        heading = LessonStyle.label(context, title, 20, LessonStyle.TEXT, true);
        LinearLayout.LayoutParams scrollSize = new LinearLayout.LayoutParams(-1, compact ? -2 : 0, 1);
        LinearLayout.LayoutParams actionSize = new LinearLayout.LayoutParams(-1, -2);

        if (compact) {
            int screenWidth = context.getResources().getConfiguration().screenWidthDp;
            if (screenWidth > 32) panelWidth = LessonStyle.dp(context, Math.min(420, screenWidth - 32));
        }
        FrameLayout.LayoutParams panelSize = new FrameLayout.LayoutParams(panelWidth, panelHeight, Gravity.CENTER);
        panelSize.setMargins(margin, margin, margin, margin);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(margin, margin, margin, margin);
        panel.setBackground(LessonStyle.surface(context,
                LessonStyle.OVERLAY_FILL, LessonStyle.OVERLAY_BORDER, LessonStyle.OVERLAY_RADIUS_DP));
        frame.addView(panel, panelSize);
        heading.setGravity(headingGravity);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        scrollSize.topMargin = LessonStyle.dp(context, 12);
        panel.addView(scroll, scrollSize);

        actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER);
        actionSize.topMargin = LessonStyle.dp(context, compact ? 24 : 12);
        panel.addView(actions, actionSize);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(frame);
        setCanceledOnTouchOutside(false);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.7f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    /**
     * Update the visible heading and surface for an introduction course screen.
     * @param title localized screen title
     * @param fill surface color
     * @param foreground title color
     */
    void styleIntro(CharSequence title, int fill, int foreground) {
        heading.setText(title);
        heading.setTextColor(foreground);
        panel.setBackground(LessonStyle.surface(getContext(), fill, 0, LessonStyle.OVERLAY_RADIUS_DP));
    }

    /**
     * Add a footer button before showing the window.
     * @param label visible action text
     * @param primary whether to use the accent action style
     * @param afterDismiss optional callback after the dialog closes
     */
    public void addAction(CharSequence label, boolean primary, Runnable afterDismiss) {
        Context context = getContext();
        Button button = LessonStyle.button(context, label, primary);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
        int count = actions.getChildCount();
        if (count > 0) {
            View first = actions.getChildAt(0);
            first.setMinimumWidth(0);
            first.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            size = new LinearLayout.LayoutParams(0, -2, 1);
            size.setMarginStart(LessonStyle.dp(context, 8));
        } else {
            button.setMinimumWidth(LessonStyle.dp(context, 96));
        }
        actions.addView(button, size);
        button.setOnClickListener(view -> {
            dismiss();
            if (afterDismiss != null) afterDismiss.run();
        });
    }

    /**
     * Place an action alongside the title without scrolling it with the body.
     * @param resource multicolor drawable for the action
     * @param label accessible button name
     * @param widthDp action width in density-independent pixels
     * @param action invoked when the control is pressed
     * @return the installed action for caller-specific styling or visibility
     */
    ImageButton addHeaderAction(int resource, CharSequence label, int widthDp, Runnable action) {
        Context context = getContext();
        LinearLayout row;
        if (heading.getParent() == panel) {
            row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            panel.removeView(heading);
            row.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
            panel.addView(row, 0, new LinearLayout.LayoutParams(-1, -2));
        } else {
            row = (LinearLayout) heading.getParent();
        }
        ImageButton button = LessonStyle.transportButton(context, resource, label);
        button.setImageTintList(null);
        LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(
                LessonStyle.dp(context, widthDp), LessonStyle.dp(context, 48));
        buttonSize.setMarginStart(LessonStyle.dp(context, 8));
        row.addView(button, buttonSize);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    /**
     * Resize a compact panel for a window whose width can change while the dialog is open.
     * @param windowWidth available window width in dp
     * @param maximumWidth limits line lengths in wide desktop or tablet windows, in dp
     */
    void setResponsiveWidth(int windowWidth, int maximumWidth) {
        FrameLayout.LayoutParams size = (FrameLayout.LayoutParams) panel.getLayoutParams();
        size.width = LessonStyle.dp(getContext(), Math.max(1, Math.min(maximumWidth, windowWidth - 32)));
        panel.setLayoutParams(size);
    }

    /** Fill the available activity window with a square-edged PianoLes panel. */
    void fillWindow() {
        FrameLayout.LayoutParams size = (FrameLayout.LayoutParams) panel.getLayoutParams();
        size.width = -1;
        size.height = -1;
        size.setMargins(0, 0, 0, 0);
        panel.setLayoutParams(size);
        panel.setBackgroundColor(LessonStyle.OVERLAY_FILL);
    }

    /**
     * Place a result's stickers outside the panel border, with the result itself still scrollable.
     * @param ribbon one or more rows containing illustrated award titles
     * @param overhangDp height that should extend above the panel, in density-independent pixels
     */
    void setAwardRibbon(View ribbon, int overhangDp) {
        Context context = getContext();
        awardOverhang = LessonStyle.dp(context, overhangDp);
        // Measure the dialog in the space below the overhang rather than shifting a full-height panel.
        frame.setPadding(0, awardOverhang + LessonStyle.dp(context, 10), 0, 0);
        frame.setClipToPadding(false);
        if (awardRibbon == null) {
            panel.setPadding(panel.getPaddingLeft(), LessonStyle.dp(context, AWARD_PANEL_PADDING_DP),
                    panel.getPaddingRight(), panel.getPaddingBottom());
            useAwardPanel();
            panel.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                    positionAwardRibbon());
        } else {
            frame.removeView(awardRibbon);
        }
        awardRibbon = ribbon;
        frame.addView(ribbon, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
        ribbon.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                positionAwardRibbon());
        ribbon.post(this::positionAwardRibbon);
        heading.setGravity(Gravity.CENTER_HORIZONTAL);
        if (body instanceof LinearLayout) {
            LinearLayout lines = (LinearLayout) body;
            for (int index = 0; index < lines.getChildCount(); index++) {
                View line = lines.getChildAt(index);
                if (line instanceof TextView) ((TextView) line).setGravity(Gravity.CENTER_HORIZONTAL);
            }
        }
    }

    /** Match the compact surface used for badge results and historical notices on the web. */
    void useAwardPanel() {
        Context context = getContext();
        setResponsiveWidth(context.getResources().getConfiguration().screenWidthDp, AWARD_PANEL_WIDTH_DP);
        panel.setBackground(LessonStyle.surface(context,
                LessonStyle.OVERLAY_FILL, AWARD_BORDER, LessonStyle.OVERLAY_RADIUS_DP));
    }

    /** Align the measured sticker strip with the physical top right corner of the current panel. */
    private void positionAwardRibbon() {
        if (awardRibbon == null) return;
        Context context = getContext();
        awardRibbon.setTranslationX(panel.getRight() - awardRibbon.getWidth() - awardRibbon.getLeft()
                - LessonStyle.dp(context, AWARD_END_INSET_DP));
        awardRibbon.setTranslationY(panel.getTop() - awardRibbon.getTop() - awardOverhang);
    }

    /**
     * Install a custom footer whose controls stay visible while the body scrolls.
     * @param footer complete action area, including its dismissal control
     */
    void setFixedFooter(View footer) {
        actions.removeAllViews();
        LinearLayout.LayoutParams size = (LinearLayout.LayoutParams) actions.getLayoutParams();
        size.topMargin = LessonStyle.dp(getContext(), 12);
        actions.setLayoutParams(size);
        actions.addView(footer, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Show the modal and give its panel the available space within the activity window. */
    @Override
    public void show() {
        super.show();
        Window window = getWindow();
        if (window != null) window.setLayout(-1, -1);
    }

    /**
     * Create a compact notice whose caller can add a dismissal action.
     * @param context owning activity
     * @param title visible heading
     * @param message localized body text
     * @return prepared dialog with a styled, scrollable message
     */
    public static PianoLesDialog message(Context context, CharSequence title, CharSequence message) {
        TextView content = LessonStyle.label(context, message, 13.44f, LessonStyle.MUTED, false);
        return new PianoLesDialog(context, title, content, true, Gravity.START);
    }

    /**
     * Show a dismissible notice for an in-app operation.
     * @param context owning activity
     * @param title visible heading
     * @param message localized body text
     */
    public static void showMessage(Context context, CharSequence title, CharSequence message) {
        PianoLesDialog dialog = message(context, title, message);
        dialog.addAction("OK", false, null);
        dialog.show();
    }

    /**
     * Present single-choice settings as styled rows. Choosing a row commits it and closes the dialog.
     * @param context owning activity
     * @param title visible heading
     * @param labels available option labels
     * @param selected index of the current option
     * @param apply callback receiving the chosen index after the dialog closes
     */
    static void showChoices(Context context, CharSequence title, CharSequence[] labels, int selected,
                            IntConsumer apply) {
        LinearLayout rows = new LinearLayout(context);
        PianoLesDialog dialog = new PianoLesDialog(context, title, rows, true, Gravity.START);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (int index = 0; index < labels.length; index++) {
            int choice = index;
            boolean current = choice == selected;
            Button button = LessonStyle.button(context, labels[choice], false);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            if (choice > 0) size.topMargin = LessonStyle.dp(context, 6);
            LessonStyle.setButtonState(button, false, current);
            button.setSelected(current);
            rows.addView(button, size);
            button.setOnClickListener(view -> {
                dialog.dismiss();
                apply.accept(choice);
            });
        }
        dialog.addAction(Translations.text("cancel"), false, null);
        dialog.show();
    }
}
