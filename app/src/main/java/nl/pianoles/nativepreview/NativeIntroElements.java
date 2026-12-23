package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.BitmapFactory;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;

import nl.pianoles.Translations;

/** Builds the texts, pictures and actions shared by all course screens. */
final class NativeIntroElements {
    static final int PAPER = 0xfffaf4eb;
    static final int PLUM = 0xff581742;
    static final int INK = 0xff321e30;
    static final int BORDER = 0xffd9c7d6;
    static final int BUTTON_RADIUS_DP = 14;
    private static final int ITEM_GAP_DP = 9;
    private static final int PICTURE_WIDTH_DP = 480;

    private final Context context;

    /**
     * Bind the elements to the course window.
     * @param context owner of the views and offline lesson assets
     */
    NativeIntroElements(Context context) {
        this.context = context;
    }

    /** @return an empty vertical layout for course content */
    LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /**
     * Add one full-width item with breathing room below it.
     * @param parent target column
     * @param view item to append
     */
    void add(LinearLayout parent, View view) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = LessonStyle.dp(context, ITEM_GAP_DP);
        parent.addView(view, size);
    }

    /**
     * Append an instructional title or paragraph.
     * @param parent target column
     * @param key shared translation key
     * @param size text size in sp
     * @param bold whether the text is a heading
     * @return the label added to the course column
     */
    TextView addLabel(LinearLayout parent, String key, int size, boolean bold) {
        TextView label = LessonStyle.label(context, Translations.text(key), size, INK, bold);
        if (bold && android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        add(parent, label);
        return label;
    }

    /**
     * Present a bundled image at its original aspect ratio. The adjacent text describes the instruction.
     * @param parent target column
     * @param name shared image asset basename
     */
    void addImage(LinearLayout parent, String name) {
        addImage(parent, name, "");
    }

    /**
     * Present a bundled illustration with an optional accessible description.
     * @param parent target column
     * @param name shared image asset basename
     * @param alt localized description key, or empty for a decorative illustration
     */
    void addImage(LinearLayout parent, String name, String alt) {
        ImageView image = createImage(context, name);
        if (image == null) return;
        if (!alt.isEmpty()) {
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            image.setContentDescription(Translations.text(alt));
        }
        add(parent, image);
    }

    /**
     * Present an assignment picture without letting it grow beyond a comfortable reading size.
     * @param parent target column
     * @param name shared image asset basename
     * @param alt localized description key
     */
    void addPicture(LinearLayout parent, String name, String alt) {
        FrameLayout frame = new LimitedWidthFrame(context, LessonStyle.dp(context, PICTURE_WIDTH_DP));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        ImageView image = createImage(context, name);
        if (image == null) return;
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        image.setContentDescription(Translations.text(alt));
        frame.addView(image, new FrameLayout.LayoutParams(-1, -2));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        size.bottomMargin = LessonStyle.dp(context, ITEM_GAP_DP);
        parent.addView(frame, size);
    }

    /**
     * Decode a decorative course image while preserving its original aspect ratio.
     * @param context activity that owns the image view and bundled illustrations
     * @param name shared image asset basename
     * @return image view or null when the illustration cannot be loaded
     */
    static ImageView createImage(Context context, String name) {
        try (InputStream stream = context.getAssets().open("intro/" + name + ".webp")) {
            ImageView image = new ImageView(context);
            image.setImageBitmap(BitmapFactory.decodeStream(stream));
            image.setAdjustViewBounds(true);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            return image;
        } catch (IOException ignored) {
            return null;
        }
    }

    /**
     * Append a localized course action.
     * @param parent target column
     * @param key translation key for the visible action
     * @param primary whether this is the current step's main action
     * @param run action to execute on a click
     */
    void addButton(LinearLayout parent, String key, boolean primary, Runnable run) {
        add(parent, action(Translations.text(key), primary, run));
    }

    /**
     * Style an Android button to match the warm course screens.
     * @param label visible localized label
     * @param primary whether to use the solid accent background
     * @param run action receiving the click
     * @return accessible button with a full-width touch area
     */
    Button action(String label, boolean primary, Runnable run) {
        Button button = LessonStyle.button(context, label, primary);
        button.setTextColor(primary ? 0xffffffff : PLUM);
        button.setTextSize(15);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22581742),
                LessonStyle.surface(context, primary ? PLUM : PAPER, primary ? 0 : BORDER,
                        BUTTON_RADIUS_DP), null));
        button.setOnClickListener(view -> run.run());
        return button;
    }

    /** Fill the available width up to a maximum, also after the window is resized. */
    private static final class LimitedWidthFrame extends FrameLayout {
        private final int maximum;

        /**
         * Create an empty frame.
         * @param context owner of the view
         * @param maximum largest width in pixels
         */
        LimitedWidthFrame(Context context, int maximum) {
            super(context);
            this.maximum = maximum;
        }

        /**
         * Measure the picture with the limited width.
         * @param widthSpec available width
         * @param heightSpec available height
         */
        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = Math.min(maximum, MeasureSpec.getSize(widthSpec));
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
        }
    }
}
