package nl.pianoles;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import nl.pianoles.nativepreview.NativeLessonPreview;
import nl.pianoles.nativepreview.PianoLesDialog;

import org.json.JSONException;

import java.io.IOException;

/**
 * Hosts the bundled PianoLes interface and coordinates Android permissions, capture and file selection.
 */
public class MainActivity extends Activity {
    private static final int OPEN_AUDIO = 2;
    private static final int OPEN_HISTORY = 3;
    private static final int SAVE_HISTORY = 4;

    private final MicrophoneBridge microphoneBridge = new MicrophoneBridge(this);

    private PianoLesDialog errorDialog;
    private OnBackInvokedCallback menuBackCallback;
    private boolean choosingAudio;
    private NativeLessonPreview nativePreview;

    /**
     * Keep the display awake and attach the bundled user interface.
     * @param state Android saved instance state, if this activity is being recreated
     */
    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        AppLanguage.load(this);
        // Remove the obsolete installation identifiers and grant from older APKs.
        deleteSharedPreferences("offline_activation");
        openLesson();
    }

    /**
     * Attach the bundled lesson, apply window insets and handle loading errors.
     */
    private void openLesson() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        int background = Color.rgb(16, 17, 24);
        FrameLayout content = createContent(background);
        try {
            nativePreview = new NativeLessonPreview(this, microphoneBridge, this::chooseAudio,
                    this::chooseHistoryDocument, this::updateMenuBackCallback);
            content.addView(nativePreview, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            setContentView(content);
            content.requestApplyInsets();
            nativePreview.showOnboarding();
        } catch (IOException | JSONException error) {
            errorDialog = PianoLesDialog.message(this, Translations.text("could_not_open_pianoles"), Translations.text("the_lesson_could_not_be_opened"));
            errorDialog.addAction(Translations.text("close"), false, this::finish);
            errorDialog.setOnCancelListener(dialog -> finish());
            errorDialog.show();
        }
    }

    /**
     * Intercept predictive Back only while the lesson menu is open.
     * @param open whether the app-owned menu should consume Back
     */
    private void updateMenuBackCallback(boolean open) {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        if (open && menuBackCallback == null) {
            menuBackCallback = nativePreview::closeSettings;
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, menuBackCallback);
        } else if (!open && menuBackCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback(menuBackCallback);
            menuBackCallback = null;
        }
    }

    /** Dismiss the lesson menu on Android versions that dispatch Back through Activity. */
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (Build.VERSION.SDK_INT < 33 && nativePreview != null && nativePreview.closeSettings()) return;
        super.onBackPressed();
    }

    /** Open the Android document provider for a user-selected local recording. */
    private void chooseAudio() {
        if (choosingAudio) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, NativeLessonPreview.importMimeTypes());
        try {
            startActivityForResult(intent, OPEN_AUDIO);
            choosingAudio = true;
        } catch (ActivityNotFoundException | SecurityException error) {
            errorDialog = PianoLesDialog.message(this, Translations.text("could_not_open_the_file_picker"),
                    Translations.text("the_file_picker_could_not_be_opened"));
            errorDialog.addAction("OK", false, null);
            errorDialog.show();
        }
    }

    /**
     * Open the Android document provider to import or save practice history.
     * @param exporting whether to create an output document
     */
    private void chooseHistoryDocument(boolean exporting) {
        Intent intent = new Intent(exporting ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        if (exporting) intent.putExtra(Intent.EXTRA_TITLE, Translations.text("practice_data_file"));
        try {
            startActivityForResult(intent, exporting ? SAVE_HISTORY : OPEN_HISTORY);
        } catch (ActivityNotFoundException | SecurityException error) {
            if (nativePreview != null) nativePreview.showPracticePickerError();
        }
    }

    /**
     * Create the lesson container and reserve space for system bars and display
     * cutouts. Android versions below API 30 use the default window fitting.
     *
     * @param background color shown in the safe-area padding
     * @return content container ready to host the lesson
     */
    private FrameLayout createContent(int background) {
        FrameLayout content = new FrameLayout(this);
        content.setBackgroundColor(background);
        if (Build.VERSION.SDK_INT >= 30) {
            enableLegacyEdgeToEdge();
            content.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets topAndCutout = insets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
                Insets otherBars = insets.getInsets(
                        WindowInsets.Type.navigationBars() | WindowInsets.Type.captionBar());
                Insets safe = Insets.max(topAndCutout, otherBars);
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets.inset(safe.left, safe.top, safe.right, safe.bottom);
            });
        }
        return content;
    }

    /** Opt into manual inset handling on API 30–34, before edge-to-edge is enforced. */
    @SuppressWarnings("deprecation")
    private void enableLegacyEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30 && Build.VERSION.SDK_INT < 35) {
            getWindow().setDecorFitsSystemWindows(false);
        }
    }

    /**
     * Restore immersive navigation whenever this activity regains window focus.
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideNavigationBar();
    }

    /**
     * Hide navigation controls while leaving a swipe gesture available.
     * Use the legacy immersive flags on API levels below 30.
     */
    @SuppressWarnings("deprecation")
    private void hideNavigationBar() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.navigationBars());
            }
        } else {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    /**
     * Complete the current recording request after Android returns its permission result.
     * Ignore stale responses and defer actual capture until the activity is resumed.
     */
    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        microphoneBridge.onPermissionResult(code, results);
    }

    /**
     * Deliver a selected audio or history document to the appropriate worker.
     * @param code picker request code
     * @param result picker outcome
     * @param data selected document, if any
     */
    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == OPEN_AUDIO) choosingAudio = false;
        if (result != RESULT_OK || data == null || data.getData() == null || nativePreview == null) return;
        if (code == OPEN_AUDIO) nativePreview.importRecording(data.getData());
        else if (code == OPEN_HISTORY || code == SAVE_HISTORY) {
            nativePreview.transferPracticeHistory(data.getData(), code == SAVE_HISTORY);
        }
    }

    /**
     * Mark the shell active and resume a still-pending granted microphone request.
     */
    @Override
    protected void onResume() {
        super.onResume();
        microphoneBridge.onResume();
    }

    /**
     * Release capture and pause the lesson when leaving the foreground.
     * Keep pending permission requests alive while the permission UI has focus.
     */
    @Override
    protected void onPause() {
        if (microphoneBridge.onPause() && nativePreview != null) nativePreview.pause();
        super.onPause();
    }

    /** Release capture, import and audio resources before destroying this activity. */
    @Override
    protected void onDestroy() {
        updateMenuBackCallback(false);
        if (errorDialog != null) errorDialog.dismiss();
        if (nativePreview != null) nativePreview.close();
        microphoneBridge.close();
        super.onDestroy();
    }
}
