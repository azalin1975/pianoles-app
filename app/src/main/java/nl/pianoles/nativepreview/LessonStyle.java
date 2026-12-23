package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

/** Apply the shared web reference palette and dimensions to native widgets. */
final class LessonStyle {
    static final int OVERLAY_FILL = 0xff222238;
    static final int OVERLAY_BORDER = 0xffbda4ff;
    static final int OVERLAY_RADIUS_DP = 16;
    static final int PAGE = 0xff101118;
    static final int PANEL = 0xff191b26;
    static final int CONTROL = 0xff232534;
    static final int LINE = 0xff35384a;
    static final int TEXT = 0xfff4f2fa;
    static final int MUTED = 0xffb5b6ca;
    static final int ACCENT = 0xfff2c879;
    static final int PRIMARY = 0xffc7a9ff;
    static final int SELECTED = 0xff33294b;

    /** Keep the style helpers stateless. */
    private LessonStyle() {}

    /**
     * Convert web reference dimensions to view pixels at Android density.
     * @param context context providing display density
     * @param value dimension in density-independent pixels
     * @return rounded native pixel dimension
     */
    static int dp(Context context, float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    /**
     * Create a rounded panel with an optional outline.
     * @param context context providing display density
     * @param fill interior color
     * @param border outline color or zero to omit
     * @param radius radius in density-independent pixels
     * @return independently mutable platform drawable
     */
    static GradientDrawable surface(Context context, int fill, int border, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(context, radius));
        if (border != 0) background.setStroke(dp(context, 1), border);
        return background;
    }

    /**
     * Create a text element with consistent font metrics.
     * @param context host context
     * @param text visible content
     * @param size text size in scaled pixels
     * @param color text color
     * @param emphasized whether to use the semibold face
     * @return configured text view
     */
    static TextView label(Context context, CharSequence text, float size, int color, boolean emphasized) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setIncludeFontPadding(false);
        if (emphasized) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    /**
     * Create a native button with geometry and typography matching the web controls.
     * @param context host context
     * @param text action label
     * @param primary whether to apply the lilac primary style
     * @return styled accessible Android button
     */
    static Button button(Context context, CharSequence text, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setLetterSpacing(0);
        button.setStateListAnimator(null);
        button.setTextSize(13.6f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setIncludeFontPadding(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(context, 11), 0, dp(context, 11), 0);
        setButtonState(button, primary, false);
        return button;
    }

    /**
     * Set a button's palette while keeping the touch feedback clipped to its background.
     * @param button styled action
     * @param primary whether this is the primary action
     * @param selected whether the control is currently selected
     */
    static void setButtonState(Button button, boolean primary, boolean selected) {
        int color = CONTROL;
        int border = LINE;
        if (primary) {
            color = PRIMARY;
            border = PRIMARY;
        } else if (selected) {
            color = SELECTED;
            border = PRIMARY;
        }
        button.setTextColor(primary ? 0xff211535 : TEXT);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x207f65ba),
                surface(button.getContext(), color, border, 10), null));
    }

    /**
     * Create a transport button that centers a vector at its intrinsic size.
     * @param context context used to resolve dimensions and drawable resources
     * @param resource initial Font Awesome icon for the transport action
     * @param label localized accessible name and tooltip
     * @return icon button with the secondary control background and touch feedback
     */
    static ImageButton transportButton(Context context, int resource, CharSequence label) {
        ImageButton button = new ImageButton(context);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x207f65ba),
                surface(context, CONTROL, LINE, 10), null));
        button.setPadding(0, 0, 0, 0);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setImageTintList(ColorStateList.valueOf(TEXT));
        button.setImageResource(resource);
        button.setContentDescription(label);
        button.setTooltipText(label);
        return button;
    }

    /**
     * Place a shared icon beside the button text.
     * @param button action receiving the icon
     * @param resource drawable resource for the matching web icon
     * @param color icon foreground
     */
    static void icon(Button button, int resource, int color) {
        Drawable icon = button.getContext().getDrawable(resource).mutate();
        icon.setTint(color);
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        button.setCompoundDrawablePadding(dp(button.getContext(), 7));
    }
}
