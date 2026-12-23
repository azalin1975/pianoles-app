package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.content.res.AssetFileDescriptor;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

import nl.pianoles.R;
import nl.pianoles.Translations;

/** Presents the bundled introduction course and saves its reading and playing progress locally. */
final class NativeIntroLessons {
    static final String CATALOG = "intro/lessons.json";
    private static final int LESSON_TITLE_INSET_DP = 80;
    private static final int MAX_WIDTH_DP = 880;
    private static final int MAX_FAILURES = 3;
    private static final String FAILURE_KEY = "failures:";
    private static final String REHEARSAL_KEY = "rehearsed:";
    private static final String READING_NOTICE_SEEN = "readingCourseNoticeSeen";
    private static final String CLOSED_LESSON_KEY = "closedLesson";
    private static final String INVITATION_SEEN = "invitationSeen";
    private static final int BLOCK_HEADING_SIZE_SP = 22;
    private static final int SECTION_HEADING_SIZE_SP = 16;
    private static final int BLOCK_HEADING_MARGIN_DP = 20;
    private static final int SECTION_HEADING_MARGIN_DP = 11;
    private static final int BLOCK_HEADING_DIVIDER_GAP_DP = 6;
    private static final int PAPER = 0xfffaf4eb;
    private static final int PLUM = 0xff581742;
    private static final int INK = 0xff321e30;
    private static final int BORDER = 0xffd9c7d6;
    private static final int CARD = 0xfff0e5ed;
    private static final int COMPLETION_WIDTH_DP = 44;
    private static final int CHECK_SIZE_DP = 16;
    private static final int MEDAL_WIDTH_DP = 22;
    private static final int BUTTON_RADIUS_DP = 14;
    private static final int BUTTON_PADDING_DP = 11;
    private static final int CLOSE_MIN_WIDTH_DP = 120;
    private static final int BADGE_WIDTH_DP = 108;
    private static final int BADGE_TITLE_INSET_DP = 112;
    private static final int BADGE_LIGHT = 0xfff3def7;
    private static final int BADGE_DARK = 0xffc99fd9;
    private static final int BADGE_BORDER = 0xfffffaf4;

    private final Context context;
    private final BiConsumer<String, Boolean> openExercise;
    private final SharedPreferences progress;
    private final Executor historyExecutor;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Lesson> lessons = new ArrayList<>();
    private PianoLesDialog dialog;
    private PianoLesDialog invitation;
    private ImageButton stepClose;
    private String activeLesson;
    private LinearLayout body;
    private LinearLayout footer;
    private MediaPlayer example;
    private int readingAttempt;

    /**
     * Bind the introduction UI to the existing practice transport.
     * @param context owner of the view and offline lesson assets
     * @param openExercise loads and starts a score by ID and whether it should play at tempo
     * @param historyExecutor background executor shared with practice history reads
     */
    NativeIntroLessons(Context context, BiConsumer<String, Boolean> openExercise, Executor historyExecutor) {
        this.context = context;
        this.openExercise = openExercise;
        this.historyExecutor = historyExecutor;
        progress = NativeIntroProgress.storage(context);
    }

    /**
     * Offer the course once, independently of lesson progress.
     * @param returning whether the tour was already complete at startup
     */
    void inviteIfUnseen(boolean returning) {
        String seenKey = returning ? READING_NOTICE_SEEN : INVITATION_SEEN;
        if (progress.getBoolean(seenKey, false)) return;
        invitation = PianoLesDialog.message(context, Translations.text(returning ? "intro_new_title" : "intro_invite_title"),
                Translations.text(returning ? "intro_new_body" : "intro_invite_body"));
        invitation.addAction(Translations.text("intro_invite_later"), false, null);
        invitation.addAction(Translations.text(returning ? "intro_new_accept" : "intro_invite_accept"), true,
                () -> {
                    show();
                    if (returning) scrollToReadingCourse();
                });
        invitation.show();
        progress.edit().putBoolean(INVITATION_SEEN, true).putBoolean(READING_NOTICE_SEEN, true).apply();
    }

    /** Bring the new reading block into view after the course dialog is laid out. */
    private void scrollToReadingCourse() {
        if (body == null) return;
        android.view.View heading = body.findViewWithTag("reading_course");
        if (heading == null) return;
        heading.post(() -> {
            if (body.getParent() instanceof ScrollView) {
                ((ScrollView) body.getParent()).scrollTo(0, heading.getTop());
            }
        });
    }

    /** Open the course after an explicit selection on the tour card. */
    void openFromTour() {
        progress.edit().putBoolean(INVITATION_SEEN, true).putBoolean(READING_NOTICE_SEEN, true).apply();
        show();
    }

    /** Open the overview or report a missing installation asset. */
    void show() {
        show(null);
    }

    /**
     * Open the course and optionally show feedback from the previous playing attempt.
     * @param message localized feedback key, or null to show the regular overview
     */
    void show(String message) {
        try {
            if (lessons.isEmpty()) readLessons();
        } catch (IOException | JSONException error) {
            PianoLesDialog.showMessage(context, Translations.text("intro_lessons"), Translations.text("score_load_error"));
            return;
        }
        createDialog();
        overview(message);
        dialog.show();
    }

    /**
     * Record a finished course exercise and defer its navigation until the score closes.
     * @param course shared metadata of the current exercise
     * @param passed whether the learner met the checkpoint requirements
     * @param message ordinary feedback key, or null after success
     * @param continuous whether the attempt was played at tempo
     * @param timedErrors whether early and late notes dominate the timed result
     * @return action to open the result follow-up
     */
    Runnable finishAttempt(JSONObject course, boolean passed, String message, boolean continuous, boolean timedErrors) {
        String id = course.optString("id");
        String key = FAILURE_KEY + id;
        int count = Math.min(MAX_FAILURES, progress.getInt(key, 0) + 1);
        if (passed) {
            progress.edit().remove(key).apply();
            if (course.optBoolean("requireAllChecks") && !progress.getBoolean(id, false)) {
                return () -> returnToPractice(id, true);
            }
            return () -> show(message);
        }
        progress.edit().putInt(key, count).apply();
        if (count < MAX_FAILURES) return () -> show(message);
        String reviewId = timedErrors ? "intro-pulse" : course.optString("reviewLesson");
        return () -> showRetry(id, reviewId, continuous, timedErrors);
    }

    /**
     * Offer a direct retry and open the recommended lesson at its first instruction.
     * @param id checkpoint lesson identifier
     * @param reviewId recommended lesson identifier
     * @param continuous whether to retry at tempo
     * @param timedErrors whether to show the rhythm hint
     */
    private void showRetry(String id, String reviewId, boolean continuous, boolean timedErrors) {
        Lesson current = null;
        Lesson review = null;
        for (Lesson lesson : lessons) {
            if (lesson.id.equals(id)) current = lesson;
            if (lesson.id.equals(reviewId)) review = lesson;
        }
        if (current == null || review == null) {
            show();
            return;
        }
        Lesson checkpoint = current;
        Lesson recommendation = review;
        createDialog();
        prepare(checkpoint.title);
        addLabel(body, timedErrors ? "intro_retry_timing" : "intro_retry_" + id, 16, false);
        addButton(footer, "intro_retry_now", true, () -> launch(checkpoint, continuous));
        addButton(footer, "intro_retry_review", false, () -> step(recommendation, 0));
        addCloseButton();
        dialog.show();
    }

    /**
     * Return directly to the final instructions after completing a rehearsal.
     * @param id stable course lesson identifier
     * @param fullRehearsal whether the learner completed the main guided exercise instead of a separate preparation
     */
    void returnToPractice(String id, boolean fullRehearsal) {
        for (Lesson lesson : lessons) {
            if (!lesson.id.equals(id)) continue;
            if (fullRehearsal) {
                progress.edit().putBoolean(REHEARSAL_KEY + id, true).apply();
            }
            createDialog();
            step(lesson, lesson.steps.length() - 1);
            dialog.show();
            return;
        }
        show();
    }

    /**
     * Show the relevant image while leaving the course's reading progress intact.
     * @param song active course score whose instructions are shown again
     */
    void showReference(NativeScoreLibrary.Song song) {
        createDialog();
        if (song.course != null && song.course.has("lessonNumber")) {
            JSONObject instruction = song.course.optJSONArray("steps").optJSONObject(0);
            prepare(instruction.optString("title"));
            addImage(body, instruction.optString("image"));
            addLabel(body, instruction.optString("body"), 16, false);
        } else if ("intro-first-melody".equals(song.id)) {
            prepare("intro_review_fingers");
            addImage(body, "fingers");
            addLabel(body, "intro_fingers_body", 16, false);
        } else {
            prepare("intro_review_posture");
            addImage(body, "posture");
            addLabel(body, "intro_sit_body", 16, false);
            addLabel(body, "intro_shoulders_body", 16, false);
            addImage(body, "feet");
            addLabel(body, "intro_feet_body", 16, false);
            addImage(body, "hand");
            addLabel(body, "intro_hand_body", 16, false);
        }
        addCloseButton();
        dialog.show();
    }

    /** Create the same course window for the overview, steps and quick references. */
    private void createDialog() {
        body = column();
        footer = column();
        ScrollView scroll = (ScrollView) LayoutInflater.from(context)
                .inflate(R.layout.intro_scroll_view, null);
        dialog = new PianoLesDialog(context, "", body, false, Gravity.START, scroll);
        dialog.setOnDismissListener(closed -> {
            if (dialog == closed) stopExample();
        });
        stepClose = dialog.addHeaderAction(R.drawable.native_icon_xmark, Translations.text("close"),
                48, this::closeStep);
        stepClose.setImageTintList(ColorStateList.valueOf(PLUM));
        stepClose.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22581742),
                LessonStyle.surface(context, PAPER, BORDER, BUTTON_RADIUS_DP), null));
        dialog.setFixedFooter(footer);
        updateWidth(context.getResources().getConfiguration().screenWidthDp);
    }

    /**
     * Keep the course within the available width after rotation or a window resize.
     * @param windowWidth available width in density-independent pixels
     */
    void updateWidth(int windowWidth) {
        if (dialog != null) dialog.setResponsiveWidth(windowWidth, MAX_WIDTH_DP);
    }

    /** Close the current step and retain its lesson as the next resume destination. */
    private void closeStep() {
        if (activeLesson != null) progress.edit().putString(CLOSED_LESSON_KEY, activeLesson).apply();
        dismiss();
    }

    /** Dismiss the course window when its activity is destroyed or a score is opened. */
    void dismiss() {
        stopExample();
        if (dialog != null) dialog.dismiss();
        if (invitation != null) invitation.dismiss();
    }

    /**
     * Save completion for an exercise after the existing score engine reports a played result.
     * @param context context owning the local course settings
     * @param id stable lesson identifier
     */
    static void complete(Context context, String id) {
        NativeIntroProgress.complete(context, id);
    }

    /**
     * Check every lesson in a badge milestone, including completed assessments.
     * @param context app context that owns the shared catalog and local progress
     * @param first first required lesson, numbered from one
     * @param last final required lesson, inclusive
     * @return whether the stored course proves the milestone
     */
    static boolean completedRange(Context context, int first, int last) {
        SharedPreferences progress = NativeIntroProgress.storage(context);
        try {
            JSONArray catalog = new JSONArray(NativeScoreLibrary.readAsset(context, CATALOG));
            for (int index = first - 1; index < last; index++) {
                String id = catalog.getJSONObject(index).getString("id");
                if (!progress.getBoolean(id, false)) return false;
            }
        } catch (IOException | JSONException error) {
            return false;
        }
        return true;
    }

    /** Parse the shared step order before replacing the locally displayed lesson list. */
    private void readLessons() throws IOException, JSONException {
        JSONArray catalog = new JSONArray(NativeScoreLibrary.readAsset(context, CATALOG));
        List<Lesson> parsed = new ArrayList<>();
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject item = catalog.getJSONObject(i);
            parsed.add(new Lesson(item.getString("id"), item.getString("title"),
                    item.optString("blockHeading"), item.optString("sectionHeading"),
                    item.has("seconds"), item.optBoolean("requireAllChecks"), item.getJSONArray("steps"),
                    item.optJSONArray("checks"), item.optJSONArray("preparations")));
        }
        lessons.addAll(parsed);
    }

    /** Show the course without an attempt status. */
    private void overview() {
        overview(null);
    }

    /**
     * Show the next incomplete lesson or the completion message and the full lesson list.
     * @param message localized attempt status or null
     */
    private void overview(String message) {
        prepare("intro_lessons");
        if (message != null) addLabel(body, message, 16, false).setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Lesson next = null;
        String closedLesson = progress.getString(CLOSED_LESSON_KEY, "");
        LinearLayout card = column();
        int padding = LessonStyle.dp(context, 14);
        JSONObject earnedBadge = NativeBadges.latestCourseBadge(context);
        for (Lesson lesson : lessons) {
            boolean done = progress.getBoolean(lesson.id, false);
            if (lesson.id.equals(closedLesson)) {
                next = lesson;
                break;
            }
            if (!done && next == null) next = lesson;
        }
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(LessonStyle.surface(context, CARD, 0, 16));
        TextView cardTitle;
        if (next != null) {
            Lesson featured = next;
            cardTitle = addLabel(card, featured.title, 24, true);
            addImage(card, featured.steps.optJSONObject(0).optString("image"));
            addLabel(card, featured.title + "_hint", 16, false);
            addButton(card, progress.contains(NativeIntroProgress.stepKey(featured.id)) ? "intro_continue" : "intro_start",
                    true, () -> resume(featured));
        } else {
            cardTitle = addLabel(card, "intro_course_done", 24, true);
            addImage(card, "posture");
            addLabel(card, "intro_course_return", 16, false);
        }
        if (!lessons.isEmpty()) {
            if (earnedBadge != null) {
                cardTitle.setPaddingRelative(0, 0, LessonStyle.dp(context, BADGE_TITLE_INSET_DP), 0);
                add(body, withBadge(card, earnedBadge));
            } else {
                add(body, card);
            }
        }
        CompletableFuture<Map<String, Integer>> best = CompletableFuture.supplyAsync(this::bestExerciseScores, historyExecutor);
        for (int index = 0; index < lessons.size(); index++) {
            Lesson lesson = lessons.get(index);
            if (!lesson.blockHeading.isEmpty()) addOverviewHeading(lesson.blockHeading, true);
            if (!lesson.sectionHeading.isEmpty()) addOverviewHeading(lesson.sectionHeading, false);
            add(body, lessonAction(lesson, index + 1, best));
        }
        addCloseButton();
    }

    /**
     * Mark the start of a course block or a lesson section in the overview.
     * @param key localized heading key from the shared lesson catalog
     * @param block whether this heading starts a main block and needs a divider
     */
    private void addOverviewHeading(String key, boolean block) {
        int size = block ? BLOCK_HEADING_SIZE_SP : SECTION_HEADING_SIZE_SP;
        int margin = block ? BLOCK_HEADING_MARGIN_DP : SECTION_HEADING_MARGIN_DP;
        int color = block ? PLUM : INK;
        TextView heading = LessonStyle.label(context, Translations.text(key), size, color, true);
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = LessonStyle.dp(context, margin);
        if (!block) placement.bottomMargin = LessonStyle.dp(context, 9);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        body.addView(heading, placement);
        heading.setTag(key);
        if (block) {
            android.view.View divider = new android.view.View(context);
            LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, LessonStyle.dp(context, 1));
            line.topMargin = LessonStyle.dp(context, BLOCK_HEADING_DIVIDER_GAP_DP);
            divider.setBackgroundColor(BORDER);
            divider.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            body.addView(divider, line);
        }
    }

    /**
     * Build one accessible action with the lesson number at the start and a centered title.
     * @param lesson lesson opened by the button
     * @param number one-based position in the overview
     * @param best future holding the strongest scores in local practice history
     * @return the button and its decorative number and reward strip
     */
    private FrameLayout lessonAction(Lesson lesson, int number, CompletableFuture<Map<String, Integer>> best) {
        String title = Translations.text(lesson.title);
        String numberText = Translations.text("intro_lesson_number", number);
        String description = numberText + " · " + title;
        FrameLayout row = new FrameLayout(context);
        Button button = action(title, false, () -> {
            if (lesson.id.equals(progress.getString(CLOSED_LESSON_KEY, ""))) resume(lesson);
            else step(lesson, 0);
        });
        TextView numberLabel = new TextView(context);
        int padding = LessonStyle.dp(context, BUTTON_PADDING_DP);
        int titleInset = LessonStyle.dp(context, LESSON_TITLE_INSET_DP);
        FrameLayout.LayoutParams numberParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START);
        boolean completed = progress.getBoolean(lesson.id, false);
        LinearLayout rewards = new LinearLayout(context);
        rewards.setOrientation(LinearLayout.HORIZONTAL);
        rewards.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addCompletionSlot(rewards, completed);
        if (completed) description += " · " + Translations.text("intro_done");
        button.setContentDescription(description);
        button.setPadding(titleInset, button.getPaddingTop(), titleInset, button.getPaddingBottom());
        numberLabel.setText(numberText);
        numberLabel.setTextColor(PLUM);
        numberLabel.setTextSize(15);
        numberLabel.setGravity(Gravity.CENTER_VERTICAL);
        numberLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        numberParams.setMarginStart(padding);
        row.addView(button, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        row.addView(numberLabel, numberParams);
        row.addView(rewards, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END));
        if (lesson.exercise) {
            best.thenAccept(scores -> main.post(() -> {
                if (row.isAttachedToWindow()) showExerciseMedals(lesson, button, rewards, scores);
            }));
        }
        return row;
    }

    /**
     * Overlay the earned badge on the upper end of the course card.
     * @param card course content whose title reserves space for the sticker
     * @param definition catalog entry for the highest badge earned by the learner
     * @return the card and its non-interactive sticker, measured as one overview item
     */
    private FrameLayout withBadge(LinearLayout card, JSONObject definition) {
        FrameLayout overlay = new FrameLayout(context);
        LinearLayout badge = column();
        int padding = LessonStyle.dp(context, 9);
        GradientDrawable surface = LessonStyle.surface(context, BADGE_LIGHT, 0, BUTTON_RADIUS_DP);
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(
                LessonStyle.dp(context, BADGE_WIDTH_DP), -2, Gravity.TOP | Gravity.END);
        TextView label = LessonStyle.label(context, Translations.text(definition.optString("title")), 12, PLUM, true);
        ImageView keys = createImage(context, definition.optString("image"));
        overlay.addView(card, new FrameLayout.LayoutParams(-1, -2));
        surface.setOrientation(GradientDrawable.Orientation.TL_BR);
        surface.setColors(new int[]{BADGE_LIGHT, BADGE_DARK});
        surface.setStroke(LessonStyle.dp(context, 2), BADGE_BORDER);
        badge.setBackground(surface);
        badge.setPadding(padding, padding, padding, padding);
        badge.setElevation(LessonStyle.dp(context, 4));
        badge.setRotation(6);
        if (keys != null) {
            keys.setBackground(LessonStyle.surface(context, BADGE_LIGHT, 0, 5));
            keys.setClipToOutline(true);
            badge.addView(keys, new LinearLayout.LayoutParams(-1, -2));
        }
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, LessonStyle.dp(context, 4), 0, 0);
        badge.addView(label, new LinearLayout.LayoutParams(-1, -2));
        placement.topMargin = padding;
        placement.setMarginEnd(LessonStyle.dp(context, 10));
        overlay.addView(badge, placement);
        return overlay;
    }

    /** Add a centered Close button that grows to fit its localized label. */
    private void addCloseButton() {
        Button close = action(Translations.text("close"), false, this::dismiss);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
        close.setMinWidth(LessonStyle.dp(context, CLOSE_MIN_WIDTH_DP));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        size.bottomMargin = LessonStyle.dp(context, 9);
        footer.addView(close, size);
    }

    /**
     * Resume an unfinished lesson at the last instruction the user saw.
     * @param lesson the featured lesson from the overview
     */
    private void resume(Lesson lesson) {
        int position = progress.getInt(NativeIntroProgress.stepKey(lesson.id), 0);
        step(lesson, Math.max(0, Math.min(lesson.steps.length() - 1, position)));
    }

    /**
     * Show one instruction and the actions available in that step.
     * @param lesson ordered collection owning the step
     * @param index zero-based step index
     */
    private void step(Lesson lesson, int index) {
        JSONObject item = lesson.steps.optJSONObject(index);
        if (item == null) return;
        prepare(lesson.title);
        if (lesson.id.equals(progress.getString(CLOSED_LESSON_KEY, ""))) progress.edit().remove(CLOSED_LESSON_KEY).apply();
        activeLesson = lesson.id;
        stepClose.setVisibility(android.view.View.VISIBLE);
        NativeIntroProgress.saveStep(progress, lesson.id, index);
        add(body, LessonStyle.label(context, Translations.text("intro_step", index + 1, lesson.steps.length()),
                14, PLUM, true));
        addLabel(body, item.optString("title"), 27, true);
        boolean last = index == lesson.steps.length() - 1;
        String interaction = item.optString("interaction");
        if (item.has("image") && !"find-c".equals(interaction)) {
            addImage(body, item.optString("image"), item.optString("alt"));
        }
        addLabel(body, item.optString("body"), 16, false);
        if (item.has("note")) addLabel(body, item.optString("note"), 16, false);
        if ("find-c".equals(interaction) || "staff-key".equals(interaction)) {
            Button next = action(Translations.text("intro_next"), true, () -> step(lesson, index + 1));
            next.setEnabled(false);
            next.setAlpha(.5f);
            int staffKey = item.optInt("key", -1);
            String prompt = staffKey < 0 ? Translations.text("intro_c_find_pair") : "";
            TextView feedback = LessonStyle.label(context, prompt, 16, INK, false);
            feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(body, new NativeIntroCKeyboard(context, feedback, () -> {
                next.setEnabled(true);
                next.setAlpha(1);
            }, staffKey).create());
            add(body, feedback);
            add(footer, next);
        } else if ("quiz".equals(interaction)) {
            addQuestion(lesson, index, item);
        } else if ("ready-c".equals(interaction)) {
            addButton(footer, "intro_c_ready", true, () -> launch(lesson, false));
        } else {
            if (!last) addButton(footer, "intro_next", true, () -> step(lesson, index + 1));
            else if (lesson.exercise) {
                if (lesson.preparations != null) {
                    for (int part = 0; part < lesson.preparations.length(); part++) {
                        JSONObject track = lesson.preparations.optJSONObject(part);
                        addButton(body, track.optString("label"), false, () -> {
                            dismiss();
                            openExercise.accept(track.optString("id"), false);
                        });
                    }
                }
                addLabel(body, "intro_practice_help", 15, false);
                boolean assessmentNext = progress.getBoolean(REHEARSAL_KEY + lesson.id, false);
                addButton(footer, "intro_play_along", !assessmentNext, () -> launch(lesson, false));
                String assessmentLabel = lesson.checks == null ? "intro_play_solo" : "intro_sight_start";
                Button assessment = action(Translations.text(assessmentLabel), assessmentNext, () -> launch(lesson, true));
                if (lesson.checks != null && !assessmentNext) {
                    assessment.setEnabled(false);
                    assessment.setAlpha(.5f);
                }
                add(footer, assessment);
            } else addButton(footer, "intro_finish", true, () -> {
                complete(context, lesson.id);
                overview();
            });
        }
        addButton(footer, "intro_back", false, () -> {
            if (index > 0) step(lesson, index - 1);
            else overview();
        });
    }

    /**
     * Return control to the exercise transport with the chosen practice mode.
     * @param lesson course exercise to open
     * @param continuous whether to play in time without waiting
     */
    private void launch(Lesson lesson, boolean continuous) {
        String id = lesson.id;
        if (continuous && lesson.checks != null) {
            int index = readingAttempt++ % lesson.checks.length();
            if (lesson.requireAllChecks) {
                for (int candidate = 0; candidate < lesson.checks.length(); candidate++) {
                    if (progress.getBoolean(lesson.checks.optJSONObject(candidate).optString("id"), false)) continue;
                    index = candidate;
                    break;
                }
            }
            id = lesson.checks.optJSONObject(index).optString("id", id);
        }
        dismiss();
        openExercise.accept(id, continuous);
    }

    /**
     * Add the shared lesson question, optional comparison audio and answer feedback.
     * @param lesson course lesson owning the question
     * @param index zero-based step index
     * @param item shared question data
     */
    private void addQuestion(Lesson lesson, int index, JSONObject item) {
        JSONArray samples = item.optJSONArray("examples");
        JSONArray choices = item.optJSONArray("choices");
        int answer = item.optInt("correct");
        Button next = action(Translations.text("intro_next"), true, () -> step(lesson, index + 1));
        TextView feedback = LessonStyle.label(context, "", 16, INK, false);
        next.setEnabled(false);
        next.setAlpha(.5f);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (samples != null) {
            for (int option = 0; option < samples.length(); option++) {
                String sample = samples.optString(option);
                addButton(body, option == 0 ? "intro_audio_a" : "intro_audio_b", false, () -> playExample(sample));
            }
        }
        for (int option = 0; option < choices.length(); option++) {
            boolean correct = option == answer;
            addButton(body, choices.optString(option), false, () -> {
                feedback.setText(Translations.text(correct ? "intro_answer_right" : "intro_answer_retry"));
                if (correct) {
                    next.setEnabled(true);
                    next.setAlpha(1);
                }
            });
        }
        add(body, feedback);
        add(footer, next);
    }

    /**
     * Play a short offline WAV example and release it when the question closes.
     * @param sample basename of the bundled audio file
     */
    private void playExample(String sample) {
        stopExample();
        try (AssetFileDescriptor asset = context.getAssets().openFd("intro/" + sample + ".wav")) {
            example = new MediaPlayer();
            example.setDataSource(asset.getFileDescriptor(), asset.getStartOffset(), asset.getLength());
            example.setOnPreparedListener(MediaPlayer::start);
            example.prepareAsync();
        } catch (IOException | IllegalStateException error) {
            stopExample();
        }
    }

    /** Release the example when changing questions, leaving the course, or starting practice. */
    private void stopExample() {
        if (example != null) example.release();
        example = null;
    }

    /**
     * Replace the previous screen contents and reset its scroll position.
     * @param title localized heading key
     */
    private void prepare(String title) {
        activeLesson = null;
        stepClose.setVisibility(android.view.View.GONE);
        stopExample();
        dialog.styleIntro(Translations.text(title), PAPER, INK);
        body.removeAllViews();
        footer.removeAllViews();
        if (body.getParent() instanceof ScrollView) ((ScrollView) body.getParent()).scrollTo(0, 0);
    }

    /** @return an empty vertical layout for course content */
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /**
     * Add one full-width item with breathing room below it.
     * @param parent target column
     * @param view item to append
     */
    private void add(LinearLayout parent, android.view.View view) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = LessonStyle.dp(context, 9);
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
    private TextView addLabel(LinearLayout parent, String key, int size, boolean bold) {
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
    private void addImage(LinearLayout parent, String name) {
        addImage(parent, name, "");
    }

    /**
     * Present a bundled illustration with an optional accessible description.
     * @param parent target column
     * @param name shared image asset basename
     * @param alt localized description key, or empty for a decorative illustration
     */
    private void addImage(LinearLayout parent, String name, String alt) {
        ImageView image = createImage(context, name);
        if (image == null) return;
        if (!alt.isEmpty()) {
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            image.setContentDescription(Translations.text(alt));
        }
        add(parent, image);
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
            image.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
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
    private void addButton(LinearLayout parent, String key, boolean primary, Runnable run) {
        add(parent, action(Translations.text(key), primary, run));
    }

    /**
     * Style an Android button to match the warm course screens.
     * @param label visible localized label
     * @param primary whether to use the solid accent background
     * @param run action receiving the click
     * @return accessible button with a full-width touch area
     */
    private Button action(String label, boolean primary, Runnable run) {
        Button button = LessonStyle.button(context, label, primary);
        button.setTextColor(primary ? 0xffffffff : PLUM);
        button.setTextSize(15);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22581742),
                LessonStyle.surface(context, primary ? PLUM : PAPER, primary ? 0 : BORDER,
                        BUTTON_RADIUS_DP), null));
        button.setOnClickListener(view -> run.run());
        return button;
    }

    /**
     * Reserve the rightmost position of the reward strip for the checkmark.
     * @param rewards trailing strip on the lesson button
     * @param completed whether the learner earned the completion mark
     */
    private void addCompletionSlot(LinearLayout rewards, boolean completed) {
        FrameLayout slot = new FrameLayout(context);
        rewards.addView(slot, new LinearLayout.LayoutParams(LessonStyle.dp(context, COMPLETION_WIDTH_DP), -1));
        if (!completed) return;
        ImageView check = new ImageView(context);
        int size = LessonStyle.dp(context, CHECK_SIZE_DP);
        check.setImageResource(R.drawable.native_icon_check);
        slot.addView(check, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        GradientDrawable edge = new GradientDrawable();
        int radius = LessonStyle.dp(context, BUTTON_RADIUS_DP);
        edge.setColor(PLUM);
        edge.setCornerRadii(new float[]{0, 0, radius, radius, radius, radius, 0, 0});
        slot.setBackground(edge);
    }

    /**
     * Read completed course scores from the same history used for backup and restore.
     * @return strongest percentage per bundled score, or an empty map if history is unavailable
     */
    private Map<String, Integer> bestExerciseScores() {
        Map<String, Integer> best = new HashMap<>();
        try {
            JSONArray attempts = PracticeHistoryTransfer.readAttempts(context);
            for (int index = 0; index < attempts.length(); index++) {
                JSONObject attempt = attempts.getJSONObject(index);
                String id = attempt.optString("pieceId");
                long maximum = attempt.optLong("maximum");
                if (!id.startsWith("intro-") || !"completed".equals(attempt.optString("status")) || maximum <= 0) continue;
                int percent = (int) (100.0 * attempt.optLong("points") / maximum);
                best.merge(id, percent, Math::max);
            }
        } catch (IOException | JSONException unavailable) {
            // Leave the lesson list available when practice history cannot be read.
        }
        return best;
    }

    /**
     * Add one medal per exercise in the order of the playback actions.
     * @param lesson course entry identifying each exercise
     * @param button clickable and accessible lesson row
     * @param rewards strip that already contains the reserved checkmark
     * @param best largest completed score percentage per score ID
     */
    private void showExerciseMedals(Lesson lesson, Button button, LinearLayout rewards, Map<String, Integer> best) {
        List<String> descriptions = new ArrayList<>();
        if (lesson.preparations != null) {
            for (int index = 0; index < lesson.preparations.length(); index++) {
                JSONObject exercise = lesson.preparations.optJSONObject(index);
                addExerciseMedal(rewards, descriptions, exercise.optString("label"),
                        best.getOrDefault(exercise.optString("id"), 0));
            }
        }
        addExerciseMedal(rewards, descriptions, lesson.checks == null ? lesson.title : "intro_play_along",
                best.getOrDefault(lesson.id, 0));
        if (lesson.checks != null) {
            // Alternating melodies belong to a single Sight-read exercise.
            int percent = 0;
            for (int index = 0; index < lesson.checks.length(); index++) {
                String id = lesson.checks.optJSONObject(index).optString("id");
                percent = Math.max(percent, best.getOrDefault(id, 0));
            }
            addExerciseMedal(rewards, descriptions, "intro_sight_start", percent);
        }
        if (descriptions.isEmpty()) return;
        int right = Math.max(LESSON_TITLE_INSET_DP, COMPLETION_WIDTH_DP + descriptions.size() * MEDAL_WIDTH_DP + 8);
        button.setPadding(button.getPaddingLeft(), button.getPaddingTop(), LessonStyle.dp(context, right),
                button.getPaddingBottom());
        button.setContentDescription(button.getContentDescription() + " · " + String.join(", ", descriptions));
    }

    /**
     * Render a score's medal and record the localized exercise name for accessibility.
     * @param rewards trailing strip on the lesson button
     * @param descriptions accessible descriptions already collected for the button
     * @param label translation key identifying the exercise
     * @param percent best completed percentage for the exercise
     */
    private void addExerciseMedal(LinearLayout rewards, List<String> descriptions, String label, int percent) {
        Medal medal = Medal.forPercent(percent);
        if (medal == null) return;
        TextView icon = LessonStyle.label(context, medal.icon, 15, PLUM, false);
        icon.setGravity(Gravity.CENTER);
        rewards.addView(icon, rewards.getChildCount() - 1,
                new LinearLayout.LayoutParams(LessonStyle.dp(context, MEDAL_WIDTH_DP), -1));
        descriptions.add(Translations.text(label) + " · " + Translations.text(medal.labelKey));
    }

    /** Preserve the bundled ordering and stable identity of one lesson. */
    private static final class Lesson {
        final String id;
        final String title;
        final String blockHeading;
        final String sectionHeading;
        final boolean exercise;
        final JSONArray steps;
        final boolean requireAllChecks;
        final JSONArray checks;
        final JSONArray preparations;

        /**
         * Store course content from the shared catalog.
         * @param id stable completion and score identifier
         * @param title heading translation key
         * @param blockHeading optional key marking the start of a main course block
         * @param sectionHeading optional key marking the start of a lesson section
         * @param exercise whether the last step leads to a playable score
         * @param steps ordered shared instruction records
         * @param requireAllChecks whether every independent check must pass
         * @param checks optional independent reading checks
         * @param preparations optional single-hand rehearsal scores
         */
        Lesson(String id, String title, String blockHeading, String sectionHeading, boolean exercise,
               boolean requireAllChecks, JSONArray steps, JSONArray checks, JSONArray preparations) {
            this.id = id;
            this.title = title;
            this.blockHeading = blockHeading;
            this.sectionHeading = sectionHeading;
            this.exercise = exercise;
            this.steps = steps;
            this.requireAllChecks = requireAllChecks;
            this.checks = checks;
            this.preparations = preparations;
        }
    }
}
