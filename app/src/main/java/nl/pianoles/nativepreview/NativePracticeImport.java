package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.BiConsumer;

/** Present the selected backup, explicit import action and outcome in one PianoLes dialog. */
final class NativePracticeImport {
    private final Dialog dialog;
    private final TextView status;
    private final Button confirm;

    /**
     * Show the backup preview or explain why the file cannot be imported.
     * @param context activity hosting the dialog
     * @param backup validated attempts and personal records, or null for an invalid file
     * @param onConfirm starts the import with the displayed backup
     */
    NativePracticeImport(Context context, PracticeHistoryTransfer.Backup backup,
                         BiConsumer<NativePracticeImport, PracticeHistoryTransfer.Backup> onConfirm) {
        LinearLayout content = new LinearLayout(context);
        LinearLayout.LayoutParams actionSize = new LinearLayout.LayoutParams(-1, -2);
        String message = Translations.text("invalid_practice_backup");
        if (backup != null) {
            message = Translations.text("import_preview", backup.attempts.length(), backup.bestScores.length());
            if (backup.settings != null) {
                int count = backup.music == null ? 0 : backup.music.length();
                message += " " + Translations.text("backup_settings_preview", count);
            }
            if (backup.badges != null) message += " " + Translations.text("backup_badges_preview", backup.badges.size());
            if (backup.lessonProgress != null) {
                message += " " + Translations.text("backup_lessons_preview", backup.lessonProgress.length());
            }
        }

        content.setOrientation(LinearLayout.VERTICAL);
        status = LessonStyle.label(context, message, 13.44f, LessonStyle.MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        confirm = LessonStyle.button(context, Translations.text("import"), false);
        confirm.setVisibility(backup == null ? View.GONE : View.VISIBLE);
        actionSize.topMargin = LessonStyle.dp(context, 12);
        content.addView(confirm, actionSize);
        confirm.setOnClickListener(view -> onConfirm.accept(this, backup));
        dialog = NativeSettings.showInformation(context, Translations.text("import_practice_data"), content, true);
    }

    /**
     * Run the follow-up after the learner closes a successful restore result.
     * @param followUp action that updates the lesson or the practice report
     */
    void afterDismiss(Runnable followUp) {
        if (dialog.isShowing()) dialog.setOnDismissListener(ignored -> followUp.run());
        else followUp.run();
    }

    /** Close the import dialog when the activity is destroyed. */
    void dismiss() {
        dialog.dismiss();
    }

    /**
     * Prevent duplicate imports while the worker saves the confirmed backup.
     * @param busy whether a write is in progress
     */
    void setBusy(boolean busy) {
        confirm.setEnabled(!busy);
        confirm.setAlpha(busy ? .55f : 1f);
    }

    /**
     * Update the visible dialog with the outcome and allow a retry after failure.
     * @param message localized outcome
     * @param imported whether the backup was merged successfully
     */
    void showResult(String message, boolean imported) {
        if (!dialog.isShowing()) return;
        status.setText(message);
        if (imported) confirm.setVisibility(View.GONE);
        setBusy(false);
    }
}
