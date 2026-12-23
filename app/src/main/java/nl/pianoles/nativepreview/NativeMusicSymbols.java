package nl.pianoles.nativepreview;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import nl.pianoles.Translations;

/** Display the bundled notation reference in the current app language. */
final class NativeMusicSymbols {
    private static final String ASSET = "intro/music-symbols.json";

    /** Prevent instantiation because the reference has no persistent state. */
    private NativeMusicSymbols() {}

    /**
     * Open localized notation examples in a scrollable PianoLes dialog.
     * @param context activity that owns the dialog
     */
    static void show(Context context) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        try {
            JSONArray sections = new JSONArray(NativeScoreLibrary.readAsset(context, ASSET));
            for (int index = 0; index < sections.length(); index++) {
                JSONObject section = sections.getJSONObject(index);
                TextView heading = LessonStyle.label(context, Translations.text(section.getString("heading")),
                        18, LessonStyle.TEXT, true);
                if (index > 0) heading.setPadding(0, LessonStyle.dp(context, 16), 0, 0);
                if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                content.addView(heading);
                ImageView example = NativeIntroElements.createImage(context, section.optString("image"));
                if (example != null) {
                    example.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    content.addView(example, new LinearLayout.LayoutParams(-1, -2));
                }
                content.addView(LessonStyle.label(context, Translations.text(section.getString("body")),
                        16, LessonStyle.TEXT, false));
            }
        } catch (IOException | JSONException unavailable) {
            content.addView(LessonStyle.label(context, Translations.text("could_not_load_the_piece"),
                    16, LessonStyle.TEXT, false));
        }
        NativeSettings.showInformation(context, Translations.text("music_symbols"), content,
                false, Gravity.START, Translations.text("close"));
    }
}
