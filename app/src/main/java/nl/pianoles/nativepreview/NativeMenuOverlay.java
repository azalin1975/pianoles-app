package nl.pianoles.nativepreview;

import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import nl.pianoles.Translations;

/** Keep the menu above the lesson, with a scrollable body and fixed dismissal control. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
final class NativeMenuOverlay extends FrameLayout {
    private static final int PANEL_MAX_WIDTH_DP = 520;
    private static final int PANEL_INSET_DP = 16;
    private final LinearLayout panel;
    private final Button close;
    private OnBackInvokedCallback backCallback;
    private OnBackInvokedDispatcher backDispatcher;

    /**
     * Build the responsive panel with the live settings controls.
     * @param context lesson activity context
     * @param content settings and information to scroll together
     * @param dismiss closes the overlay and restores the lesson
     */
    NativeMenuOverlay(Context context, View content, Runnable dismiss) {
        super(context);
        int inset = LessonStyle.dp(context, PANEL_INSET_DP);
        int gap = LessonStyle.dp(context, 12);
        String title = Translations.text("menu");
        panel = new LinearLayout(context);
        TextView heading = LessonStyle.label(context, title, 20, LessonStyle.TEXT, true);
        ScrollView scroll = new ScrollView(context);
        LayoutParams panelSize = new LayoutParams(-1, -1, Gravity.CENTER);
        LinearLayout.LayoutParams scrollSize = new LinearLayout.LayoutParams(-1, 0, 1);
        LinearLayout.LayoutParams closeSize = new LinearLayout.LayoutParams(-2, -2);

        setPadding(inset, inset, inset, inset);
        setBackgroundColor(0xb3101118);
        setClickable(true);
        if (Build.VERSION.SDK_INT >= 28) {
            setAccessibilityPaneTitle(title);
            heading.setAccessibilityHeading(true);
        }
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(inset, inset, inset, inset);
        panel.setBackground(LessonStyle.surface(context,
                LessonStyle.OVERLAY_FILL, LessonStyle.OVERLAY_BORDER, LessonStyle.OVERLAY_RADIUS_DP));
        panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        scrollSize.topMargin = gap;
        panel.addView(scroll, scrollSize);

        close = LessonStyle.button(context, Translations.text("close"), false);
        close.setMinimumWidth(LessonStyle.dp(context, 96));
        close.setOnClickListener(view -> dismiss.run());
        closeSize.gravity = Gravity.CENTER_HORIZONTAL;
        closeSize.topMargin = gap;
        panel.addView(close, closeSize);
        addView(panel, panelSize);
    }

    /** Handle Android's gesture Back while this overlay is attached to the activity. */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Build.VERSION.SDK_INT < 33) return;
        backDispatcher = findOnBackInvokedDispatcher();
        if (backDispatcher == null) return;
        backCallback = close::performClick;
        backDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
    }

    /** Return Back handling to the activity after the menu is removed. */
    @Override
    protected void onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 33 && backDispatcher != null) {
            backDispatcher.unregisterOnBackInvokedCallback(backCallback);
            backCallback = null;
            backDispatcher = null;
        }
        super.onDetachedFromWindow();
    }

    /** Focus the fixed close button when opening the menu outside the tour. */
    void focusClose() {
        close.requestFocus();
    }

    /**
     * Cap the centered panel width while measuring against the actual window.
     * @param widthSpec available width, in pixels
     * @param heightSpec available height, in pixels
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int innerWidth = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        panel.getLayoutParams().width = Math.max(1, Math.min(innerWidth, LessonStyle.dp(getContext(), PANEL_MAX_WIDTH_DP)));
        super.onMeasure(widthSpec, heightSpec);
    }
}
