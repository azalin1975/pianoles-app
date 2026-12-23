package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.view.ViewGroup;
import android.app.Dialog;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import nl.pianoles.R;
import nl.pianoles.MicrophoneBridge;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** Bind the responsive native lesson interface to its score, audio and settings. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
public final class NativeLessonPreview extends LinearLayout {
    private static final int LANDSCAPE_PRACTICE_BUTTON_MIN_WIDTH_DP = 152;
    private final Paint countInPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final NativeKeyboard keyboard;
    private final LinearLayout sheetControls;
    private final LinearLayout subtitleRow;
    private final LinearLayout scoreRow;
    private final LinearLayout progressRow;
    private final LinearLayout feedback;
    private final NativeVisualBeatPulse visualBeat;
    private final Button rollMode;
    private final Button sheetMode;
    private final LinearLayout sheetKeyboard;
    private boolean showSheetKeyboard;
    private NativeSheetMusic.Layout sheetLayout;
    private boolean sheetActive;
    private int countInNumber;
    private final NativePreferences preferences;
    private final NativeLessonTour tour;
    private final Consumer<Boolean> chooseHistory;
    private NativeAdaptivePractice.Plan adaptiveFocus;
    private NativeSheetMusic.Layout adaptiveNotation;
    private NativeAdaptivePractice.Plan adaptiveRetest;
    private NativePassage passage;
    private NativeSheetMusic.Layout passageNotation;
    private NativePracticeData practiceData;
    private NativePracticeImport practiceImport;
    private Dialog analysisDialog;
    private final ExecutorService importer = Executors.newSingleThreadExecutor();
    private final LinearLayout header;
    private final LinearLayout controls;
    private final LinearLayout body;
    private final LinearLayout portraitContent;
    private final ScrollView pageScroll;
    private final LinearLayout settingsContent;
    private final NativeMenuOverlay menuOverlay;
    private final Consumer<Boolean> menuVisibilityChanged;
    private final LinearLayout trackPickers;
    private final LinearLayout lessonCard;
    private final LinearLayout brandRow;
    private final LinearLayout headRow;
    private final LinearLayout settingsSlot;
    private final Button settings;
    private final Button practiceButton;
    private final TextView lessonSubtitle;
    private final Button introReference;
    private final LinearLayout introReferenceActions;
    private final TextView bestScore;
    private final TextView legend;
    private final TextView backingLegend;
    private String trackSubtitle = "";
    private boolean settingsOpen;
    private Future<?> pendingImport;
    private NativeLocalMusic.Piece localPiece;
    private int importGeneration;
    private boolean closed;
    private NativeIntroLessons introLessons;
    private NativeInputCheck inputCheck;
    private final MicrophoneBridge microphoneBridge;
    private final List<NativeScoreLibrary.Song> songs;
    private final Button songPicker;
    private final Button modePicker;
    private final ImageButton listeningButton;
    private final Button phrasePicker;
    private int selectedPhrase = -1;
    private PracticePhrase.Part phrasePart = PracticePhrase.Part.RIGHT;
    private NativeScoreLibrary.Score activeScore;
    private int selectedSong;

    /**
     * Build the native screen and open the default bundled score.
     * @param context activity hosting the lesson
     * @param bridge native microphone lifecycle
     * @param chooseAudio callback opening Android's document picker
     * @param chooseHistory callback opening the history import or export picker
     * @param menuVisibilityChanged callback for registering Android Back while the menu is visible
     * @throws IOException if the initial score cannot be read
     * @throws JSONException if the bundled score is malformed
     */
    public NativeLessonPreview(Activity context, MicrophoneBridge bridge, Runnable chooseAudio,
            Consumer<Boolean> chooseHistory, Consumer<Boolean> menuVisibilityChanged) throws IOException, JSONException {
        super(context);
        this.chooseHistory = chooseHistory;
        microphoneBridge = bridge;
        this.menuVisibilityChanged = menuVisibilityChanged;
        preferences = new NativePreferences(context);
        songs = NativeScoreLibrary.catalog(context);
        if (songs.isEmpty()) throw new IOException("Missing songs");
        String savedSong = preferences.song();
        for (int i = 0; i < songs.size(); i++) {
            NativeScoreLibrary.Song saved = songs.get(i);
            if (saved.course == null && savedSong.equals(saved.id)) selectedSong = i;
        }
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        activeScore = NativeScoreLibrary.load(context, song);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xff222238, LessonStyle.PAGE, LessonStyle.PAGE});
        setBackground(background);
        header = column(context);
        headRow = row(context);
        brandRow = row(context);
        ImageView mark = new ImageView(context);
        mark.setImageResource(R.drawable.native_brand_mark);
        mark.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xffbfa4ff, 0xff8264dc}));
        GradientDrawable markBackground = (GradientDrawable) mark.getBackground();
        markBackground.setCornerRadius(dp(9));
        brandRow.addView(mark, new LayoutParams(dp(29), dp(29)));
        TextView brand = LessonStyle.label(context, "PianoLes", 18, LessonStyle.TEXT, true);
        brand.setSingleLine();
        LayoutParams brandParams = new LayoutParams(-2, -2);
        brandParams.leftMargin = dp(8);
        brandRow.addView(brand, brandParams);
        settings = LessonStyle.button(context, "", false);
        settings.setContentDescription(Translations.text("menu"));
        settings.setTooltipText(Translations.text("menu"));
        settings.setPadding(dp(16), 0, dp(16), 0);
        LessonStyle.icon(settings, R.drawable.native_icon_sliders, LessonStyle.TEXT);
        settings.setOnClickListener(view -> setSettingsOpen(!settingsOpen));
        settingsSlot = row(context);
        settingsSlot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageButton practiceDataButton = LessonStyle.transportButton(context, R.drawable.native_icon_chart_line,
                Translations.text("practice_data"));
        practiceDataButton.setOnClickListener(view -> showPracticeData());
        LayoutParams practiceDataSize = new LayoutParams(dp(48), dp(48));
        practiceDataSize.setMarginEnd(dp(8));
        settingsSlot.addView(practiceDataButton, practiceDataSize);
        settingsSlot.addView(settings, new LayoutParams(dp(48), dp(48)));
        header.addView(headRow);
        addView(header);

        body = row(context);
        body.setGravity(Gravity.TOP);
        addView(body, new LayoutParams(-1, 0, 1));
        pageScroll = new ScrollView(context);
        pageScroll.setFillViewport(false);
        portraitContent = column(context);
        pageScroll.addView(portraitContent);
        lessonCard = column(context);
        lessonCard.setBackground(LessonStyle.surface(context, LessonStyle.PANEL, LessonStyle.LINE, 16));
        lessonCard.setClipToOutline(true);
        lessonCard.setElevation(dp(4));

        keyboard = new NativeKeyboard(context, activeScore, preferences, bridge);
        keyboard.setReadingCheck(readingCheck(), advancedReadingCheck());
        songPicker = createTrackPicker(context, song.label, Translations.text("choose_a_piece"));
        songPicker.setOnClickListener(view -> chooseScore(chooseAudio));
        phrasePicker = createTrackPicker(context, Translations.text("whole_piece"), Translations.text("choose_a_practice_phrase"));
        phrasePicker.setOnClickListener(view -> choosePhrase());
        trackPickers = row(context);
        trackPickers.addView(songPicker);
        trackPickers.addView(phrasePicker);
        LinearLayout track = column(context);
        inset(track, 15, 8, 15, 6);
        track.addView(trackPickers, new LayoutParams(-1, -2));

        sheetControls = column(context);
        sheetControls.addView(NativeSettings.settingsHelpHeading(context, "display", "settings_hint_display"));
        LinearLayout displayModes = row(context);
        rollMode = LessonStyle.button(context, Translations.text("falling_notes"), false);
        sheetMode = LessonStyle.button(context, Translations.text("sheet_music"), false);
        rollMode.setOnClickListener(view -> setSheetMode(false));
        sheetMode.setOnClickListener(view -> setSheetMode(true));
        LayoutParams rollParams = new LayoutParams(0, -2, 1);
        rollParams.setMarginEnd(dp(6));
        displayModes.addView(rollMode, rollParams);
        displayModes.addView(sheetMode, new LayoutParams(0, -2, 1));
        sheetControls.addView(displayModes, gap(5));
        Runnable applyPracticeSettings = () -> {
            keyboard.pause();
            keyboard.refreshSettings();
            refreshSheetDisplay();
            refreshBestScore();
            if (inputCheck != null) inputCheck.refreshInput();
        };
        sheetKeyboard = NativeSettings.createSwitch(context, Translations.text("show_on_screen_keyboard"), false, value -> {
            showSheetKeyboard = value;
            refreshSheetDisplay();
        });
        sheetControls.addView(sheetKeyboard, gap(4));

        lessonSubtitle = LessonStyle.label(context, "", 13.4f, LessonStyle.MUTED, false);
        legend = LessonStyle.label(context, Translations.text("left_right"), 11.2f, LessonStyle.MUTED, false);
        subtitleRow = row(context);
        subtitleRow.addView(lessonSubtitle, new LayoutParams(0, -2, 1));
        subtitleRow.addView(legend);
        track.addView(subtitleRow, gap(4));

        bestScore = LessonStyle.label(context, "", 13, LessonStyle.ACCENT, true);
        backingLegend = LessonStyle.label(context, Translations.text("dark_purple_accompaniment"), 11.2f, 0xffc5a8ef, false);
        backingLegend.setGravity(Gravity.END);
        scoreRow = row(context);
        scoreRow.setGravity(Gravity.TOP | Gravity.END);
        scoreRow.addView(bestScore, new LayoutParams(0, -2, 1));
        LayoutParams backingParams = new LayoutParams(-2, -2);
        backingParams.setMarginStart(dp(8));
        scoreRow.addView(backingLegend, backingParams);
        track.addView(scoreRow, gap(4));
        introReference = LessonStyle.button(context, "", false);
        introReferenceActions = row(context);
        introReferenceActions.setVisibility(GONE);
        introReference.setOnClickListener(view -> {
            pause();
            getIntroLessons().showReference(songs.get(selectedSong));
        });
        introReferenceActions.addView(introReference, new LayoutParams(-2, -2));
        ImageButton lessonMusicSymbols = LessonStyle.transportButton(context, R.drawable.native_icon_music,
                Translations.text(NativeSettings.MUSIC_SYMBOLS));
        lessonMusicSymbols.setOnClickListener(view -> showMusicSymbols());
        LayoutParams symbolsSize = new LayoutParams(dp(48), dp(48));
        symbolsSize.setMarginStart(dp(8));
        introReferenceActions.addView(lessonMusicSymbols, symbolsSize);
        track.addView(introReferenceActions, gap(4));
        lessonCard.addView(track);
        progressRow = row(context);
        inset(progressRow, 15, 0, 15, 10);
        ProgressBar progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressDrawable(progressDrawable(context));
        progress.setContentDescription(Translations.text("progress"));
        progressRow.addView(progress, new LayoutParams(0, dp(5), 1));
        TextView count = LessonStyle.label(context, "", 12, LessonStyle.MUTED, false);
        LayoutParams countParams = new LayoutParams(-2, -2);
        countParams.leftMargin = dp(12);
        progressRow.addView(count, countParams);
        lessonCard.addView(progressRow);
        keyboard.setProgressListener(progress::setProgress);
        lessonCard.addView(keyboard);

        feedback = row(context);
        LinearLayout feedbackText = column(context);
        feedback.addView(feedbackText, new LayoutParams(0, -2, 1));
        visualBeat = new NativeVisualBeatPulse(context);
        feedback.addView(visualBeat, new LayoutParams(dp(59), dp(59)));
        keyboard.setVisualBeatPulse(visualBeat);
        inset(feedback, 15, 10, 15, 10);
        feedback.setMinimumHeight(dp(59));
        TextView pitch = LessonStyle.label(context, "", 16.3f, 0xfff0e7ff, true);
        TextView status = LessonStyle.label(context, "", 13.4f, LessonStyle.MUTED, false);
        feedbackText.addView(pitch);
        LayoutParams statusParams = new LayoutParams(-1, -2);
        statusParams.topMargin = dp(3);
        feedbackText.addView(status, statusParams);
        lessonCard.addView(feedback);

        controls = row(context);
        addTransportButton(R.drawable.native_icon_transport_reset, Translations.text("restart"), () -> keyboard.reset(true));
        listeningButton = addTransportButton(R.drawable.native_icon_transport_play,
                Translations.text("listen"), () -> keyboard.toggle(false));
        practiceButton = addButton(Translations.text("start_practice"), true, () -> keyboard.toggle(true));
        keyboard.setFeedbackListener((note, message, listen, play, progressText, error) -> {
            setText(pitch, note);
            if (pitch.getVisibility() != (note.isEmpty() ? GONE : VISIBLE)) {
                pitch.setVisibility(note.isEmpty() ? GONE : VISIBLE);
            }
            status.setAccessibilityLiveRegion(error ? ACCESSIBILITY_LIVE_REGION_POLITE : ACCESSIBILITY_LIVE_REGION_NONE);
            setText(status, message);
            int remaining = keyboard.countInRemaining();
            if (remaining != countInNumber) {
                countInNumber = remaining;
                invalidate();
            }
            if (!android.text.TextUtils.equals(listeningButton.getContentDescription(), listen)) {
                int icon = R.drawable.native_icon_transport_play;
                if (Translations.text("pause_listening").equals(listen)) {
                    icon = R.drawable.native_icon_transport_pause;
                }
                listeningButton.setImageResource(icon);
                listeningButton.setContentDescription(listen);
                listeningButton.setTooltipText(listen);
            }
            setText(practiceButton, play);
            setText(count, progressText);
        });
        keyboard.setResultListener(this::showPracticeResult);
        keyboard.setPerformanceResultListener(this::showPerformanceResult);
        keyboard.setPauseResultListener(this::showPauseResult);
        keyboard.setRoundListener(this::refreshBestScore);

        modePicker = LessonStyle.button(context, modeLabel(keyboard.practiceMode()), false);
        modePicker.setOnClickListener(view -> chooseMode());
        settingsContent = NativeSettings.create(context, preferences, this, applyPracticeSettings, keyboard::invalidate,
                modePicker, sheetControls, this::startTour, this::showIntroLessons, this::showMusicSymbols,
                this::showInputCheck);
        menuOverlay = new NativeMenuOverlay(context, settingsContent, this::closeSettings);
        tour = new NativeLessonTour(this, preferences, this::setSettingsOpen, new View[] {
                settings, trackPickers, controls, settings, settingsContent.findViewWithTag(NativeSettings.TOUR_INPUT),
                settingsContent.findViewWithTag(NativeSettings.TOUR_PRACTICE),
                settingsContent.findViewWithTag(NativeSettings.TOUR_TEMPO), sheetControls,
                settingsContent.findViewWithTag(NativeSettings.TOUR_LESSONS), practiceDataButton
        }, this::finishTour);
        refreshPhraseControls();
        updateTrack(song.label, song.subtitle);
        placeLayout(getResources().getConfiguration());
        if (savedSong.startsWith("local:")) {
            for (NativeLocalMusic.Piece piece : NativeLocalMusic.list(context)) {
                if (savedSong.equals(piece.id())) {
                    openLocalPiece(piece, preferences.mode());
                    break;
                }
            }
        }
    }

    /** Pause the current score and open the independent beginner course. */
    private void showIntroLessons() {
        pause();
        closeSettings();
        getIntroLessons().show();
    }

    /** @return the course controller that can open lessons and quick references */
    private NativeIntroLessons getIntroLessons() {
        if (introLessons == null) introLessons = new NativeIntroLessons(getContext(), this::openIntroExercise, importer);
        return introLessons;
    }

    /**
     * Load the bundled exercise and start the regular practice transport.
     * @param id stable course exercise identifier
     * @param continuous whether to play in time without waiting
     */
    private void openIntroExercise(String id, boolean continuous) {
        for (int i = 0; i < songs.size(); i++) {
            if (!songs.get(i).id.equals(id)) continue;
            preferences.continuous(continuous);
            boolean loaded = selectScore(i);
            NativeSettings.refreshAdaptiveSettings(settingsContent, preferences);
            if (loaded && continuous && "duet".equals(songs.get(i).assessment) && preferences.microphone()) {
                getIntroLessons().show("intro_duet_input");
            } else if (loaded) {
                keyboard.start(true);
            }
            return;
        }
    }

    /** Offer onboarding after the lesson has been attached to the activity. */
    public void showOnboarding() {
        if (!preferences.tourSeen()) startTour();
        else getIntroLessons().inviteIfUnseen(true);
    }

    /**
     * Continue with the course choice after the tour window closes.
     * @param openLessons whether the learner chose the course from its tour step
     */
    private void finishTour(boolean openLessons) {
        if (closed) return;
        if (openLessons) getIntroLessons().openFromTour();
        else getIntroLessons().inviteIfUnseen(false);
    }

    /** Pause the lesson, close settings and open the tour at its welcome step. */
    private void startTour() {
        pause();
        tour.show();
    }

    /**
     * Reposition the settings panel and transport after rotation.
     * @param configuration updated screen configuration
     */
    @Override
    protected void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        placeLayout(configuration);
        if (introLessons != null) introLessons.updateWidth(configuration.screenWidthDp);
        if (practiceData != null && practiceData.isShowing()) practiceData.updateLayout(configuration);
        tour.revealTarget();
    }

    /**
     * Draw the count-in above the lesson at the center of the available screen.
     * The status text also announces the number outside the drawing surface.
     * @param canvas native view canvas in pixels
     */
    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (countInNumber == 0) return;
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float halfWidth = dp(84);
        float halfHeight = dp(58);
        float radius = dp(LessonStyle.OVERLAY_RADIUS_DP);
        countInPaint.setColor(LessonStyle.OVERLAY_BORDER);
        canvas.drawRoundRect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight,
                radius, radius, countInPaint);
        float border = dp(1);
        countInPaint.setColor(LessonStyle.OVERLAY_FILL);
        canvas.drawRoundRect(x - halfWidth + border, y - halfHeight + border,
                x + halfWidth - border, y + halfHeight - border, radius - border, radius - border,
                countInPaint);
        countInPaint.setTextAlign(Paint.Align.CENTER);
        countInPaint.setTypeface(Typeface.DEFAULT);
        countInPaint.setTextSize(dp(16));
        countInPaint.setColor(LessonStyle.TEXT);
        canvas.drawText(Translations.text("count_in"), x, y - dp(22), countInPaint);
        countInPaint.setTypeface(Typeface.DEFAULT_BOLD);
        countInPaint.setTextSize(dp(56));
        countInPaint.setColor(LessonStyle.ACCENT);
        canvas.drawText(Integer.toString(countInNumber), x, y + dp(33), countInPaint);
    }

    /**
     * Resize the portrait roll to match the web clamp as the window changes.
     * @param width new view width
     * @param height new view height
     * @param oldWidth previous view width
     * @param oldHeight previous view height
     */
    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // A size callback occurs during layout. Defer height changes to the next traversal.
        post(this::resizePortraitRoll);
    }

    /**
     * Move the existing widgets into the responsive web layout.
     * @param configuration current orientation and width class
     */
    private void placeLayout(Configuration configuration) {
        boolean landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int horizontal = landscape ? Math.max(10, Math.min(26, configuration.screenWidthDp / 50)) : 16;
        inset(this, horizontal, landscape ? 8 : 16, horizontal, landscape ? 8 : 12);
        detach(brandRow);
        detach(settingsSlot);
        detach(controls);
        headRow.removeAllViews();
        headRow.addView(brandRow, new LayoutParams(0, -2, 1));
        if (landscape && configuration.screenWidthDp > 470) {
            headRow.addView(controls, new LayoutParams(-2, -2));
        } else if (landscape) {
            LayoutParams compact = new LayoutParams(-2, -2);
            compact.gravity = Gravity.CENTER_HORIZONTAL;
            header.addView(controls, compact);
        }
        LayoutParams settingsParams = new LayoutParams(-2, -2);
        if (landscape && configuration.screenWidthDp > 470) {
            settingsParams.width = 0;
            settingsParams.weight = 1;
        }
        headRow.addView(settingsSlot, settingsParams);
        detach(lessonCard);
        body.removeAllViews();
        portraitContent.removeAllViews();
        layoutTrackPickers(!landscape && configuration.screenWidthDp <= 480);
        layoutSheetHeader(configuration);
        lessonSubtitle.setMaxLines(landscape ? 1 : Integer.MAX_VALUE);
        lessonSubtitle.setEllipsize(landscape ? android.text.TextUtils.TruncateAt.END : null);
        LayoutParams bodyParams = (LayoutParams) body.getLayoutParams();
        int width = landscape || configuration.screenWidthDp <= 760 ? -1 : dp(728);
        bodyParams.width = width;
        LayoutParams headerParams = (LayoutParams) header.getLayoutParams();
        headerParams.width = width;
        header.setLayoutParams(headerParams);
        bodyParams.topMargin = dp(landscape ? 7 : 12);
        body.setLayoutParams(bodyParams);
        if (landscape) {
            body.addView(lessonCard, new LayoutParams(0, -1, 1));
            keyboard.setLayoutParams(new LayoutParams(-1, 0, 1));
        } else {
            body.addView(pageScroll, new LayoutParams(-1, -1));
            // Reparenting preserves layout parameters. The landscape card uses
            // a weighted width and fills the height, while the scroll content
            // needs a full-width card measured from the height of its children.
            portraitContent.addView(lessonCard, new LayoutParams(-1, -2));
            portraitContent.addView(controls, gap(11));
            resizePortraitRoll();
        }
        LayoutParams primary = (LayoutParams) practiceButton.getLayoutParams();
        primary.width = landscape ? -2 : 0;
        primary.weight = landscape ? 0 : 1;
        practiceButton.setMinimumWidth(landscape ? dp(LANDSCAPE_PRACTICE_BUTTON_MIN_WIDTH_DP) : 0);
        practiceButton.setLayoutParams(primary);
    }

    /** Apply the portrait CSS clamp to the native keyboard height. */
    private void resizePortraitRoll() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) return;
        int cap = getHeight() - dp(390);
        int height = Math.max(dp(sheetActive ? 250 : 165), Math.min(dp(440), cap));
        ViewGroup.LayoutParams params = keyboard.getLayoutParams();
        if (params != null && params.height == height) return;
        keyboard.setLayoutParams(new LayoutParams(-1, height));
    }

    /**
     * Show settings above the stationary lesson and synchronize the opener.
     * @param open whether settings are visible in this view
     */
    private void setSettingsOpen(boolean open) {
        if (settingsOpen == open) return;
        settingsOpen = open;
        menuVisibilityChanged.accept(open);
        settings.setSelected(open);
        LessonStyle.setButtonState(settings, false, open);
        if (open) {
            NativeSettings.refreshFingering(settingsContent, preferences, keyboard.hasFingering());
            FrameLayout host = (FrameLayout) getParent();
            host.addView(menuOverlay, new FrameLayout.LayoutParams(-1, -1));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            if (!tour.isShowing()) menuOverlay.focusClose();
        } else {
            detach(menuOverlay);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
            if (!tour.isShowing()) settings.requestFocus();
        }
    }

    /**
     * Close the settings overlay when the close button or Android Back is pressed.
     * @return whether the menu consumed the dismissal
     */
    public boolean closeSettings() {
        if (!settingsOpen) return false;
        setSettingsOpen(false);
        return true;
    }

    /**
     * Detach a widget before moving it to its other orientation container.
     * @param child widget being moved
     */
    private static void detach(View child) {
        if (child.getParent() instanceof ViewGroup) ((ViewGroup) child.getParent()).removeView(child);
    }

    /**
     * Build a horizontal row aligned to the text and button centerline.
     * @param context activity context
     * @return native horizontal row
     */
    private static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    /**
     * Build a vertical column with no platform spacing.
     * @param context activity context
     * @return native column
     */
    private static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        return column;
    }

    /**
     * Apply padding in reference density-independent units.
     * @param view target layout
     * @param left left padding
     * @param top top padding
     * @param right right padding
     * @param bottom bottom padding
     */
    private void inset(View view, int left, int top, int right, int bottom) {
        view.setPadding(dp(left), dp(top), dp(right), dp(bottom));
    }

    /**
     * Convert a reference dimension using the current density.
     * @param size density-independent size
     * @return view pixels
     */
    private int dp(float size) { return LessonStyle.dp(getContext(), size); }

    /**
     * Set a full-width row with a gap above it.
     * @param top upper margin in density-independent units
     * @return row layout parameters
     */
    private LayoutParams gap(int top) {
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = dp(top);
        return params;
    }

    /**
     * Create a track picker that can truncate long titles to fit a single line.
     * @param context activity context
     * @param title initial visible choice
     * @param action accessible action prefix
     * @return tappable score or phrase selector
     */
    private Button createTrackPicker(Context context, String title, String action) {
        Button button = LessonStyle.button(context, title, false);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        setPickerText(button, title, action);
        android.graphics.drawable.Drawable caret = context.getDrawable(R.drawable.native_icon_caret_down).mutate();
        caret.setTint(LessonStyle.TEXT);
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, caret, null);
        button.setCompoundDrawablePadding(dp(7));
        return button;
    }

    /**
     * Update both the visible selection and its accessible action label.
     * @param button score or phrase selector
     * @param title full selection, even if visually truncated
     * @param action accessible action prefix
     */
    private void setPickerText(Button button, String title, String action) {
        button.setText(title);
        button.setContentDescription(action + ": " + title);
    }

    /**
     * Stack the pickers on narrow portrait screens and keep landscape controls in one row.
     * @param stack whether horizontal space is limited in portrait
     */
    private void layoutTrackPickers(boolean stack) {
        trackPickers.setOrientation(stack ? VERTICAL : HORIZONTAL);
        trackPickers.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (stack) {
            songPicker.setLayoutParams(new LayoutParams(-1, -2));
            phrasePicker.setLayoutParams(gap(5));
        } else {
            songPicker.setLayoutParams(new LayoutParams(0, -2, 3));
            LayoutParams phraseParams = new LayoutParams(0, -2, 2);
            phraseParams.setMarginStart(dp(6));
            phrasePicker.setLayoutParams(phraseParams);
        }
    }

    /**
     * Build the thin, amber reference progress indicator.
     * @param context host context
     * @return layered progress drawable
     */
    private static LayerDrawable progressDrawable(Context context) {
        LayerDrawable drawable = new LayerDrawable(new android.graphics.drawable.Drawable[] {
                LessonStyle.surface(context, 0xff323449, 0, 10),
                new ClipDrawable(LessonStyle.surface(context, LessonStyle.ACCENT, 0, 10),
                        Gravity.START, ClipDrawable.HORIZONTAL)
        });
        drawable.setId(0, android.R.id.background);
        drawable.setId(1, android.R.id.progress);
        return drawable;
    }

    /**
     * Refresh the score heading independently of the menu controls.
     * @param title score or recording title
     * @param subtitle duration and composer or recording description
     */
    private void updateTrack(String title, String subtitle) {
        setPickerText(songPicker, title, Translations.text("choose_a_piece"));
        trackSubtitle = subtitle;
        lessonSubtitle.setText(subtitle);
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        introReferenceActions.setVisibility(localPiece == null && song.introExercise() ? VISIBLE : GONE);
        listeningButton.setVisibility(readingCheck() ? GONE : VISIBLE);
        String reference = song.course != null && song.course.has("lessonNumber")
                ? song.course.optJSONArray("steps").optJSONObject(0).optString("title")
                : song.id.equals("intro-first-melody") ? "intro_review_fingers" : "intro_review_posture";
        introReference.setText(Translations.text(reference));
        refreshBestScore();
        boolean twoHands = keyboard.practiceMode() == PracticeMode.TWO_HANDS;
        if (selectedPhrase >= 0) twoHands = phrasePart == PracticePhrase.Part.BOTH;
        legend.setVisibility(twoHands ? VISIBLE : GONE);
        backingLegend.setVisibility(keyboard.hasBackingNotes() ? VISIBLE : GONE);
        selectSheetLayout();
    }

    /** Resolve notation for the currently active whole piece or phrase step. */
    private void selectSheetLayout() {
        sheetLayout = null;
        if (activeScore.sheetMusic != null) {
            String key = "one";
            if (selectedPhrase >= 0) {
                key = selectedPhrase + ":" + phrasePart.name().toLowerCase(java.util.Locale.ROOT);
            } else if (keyboard.practiceMode() == PracticeMode.TWO_HANDS) {
                key = "two";
            } else if (keyboard.practiceMode() == PracticeMode.ALL_NOTES) {
                key = "full";
            }
            sheetLayout = activeScore.sheetMusic.layout(key);
        }
        if (adaptiveNotation != null) sheetLayout = adaptiveNotation;
        if (passageNotation != null) sheetLayout = passageNotation;
        keyboard.setMetronomeLayout(sheetLayout);
        updateHistoryLesson();
        boolean wasActive = sheetActive;
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        boolean preferSheet = preferences.sheetMusicPreferred();
        if (localPiece == null && song.course != null) {
            preferSheet = song.course.optBoolean("defaultSheet", preferSheet);
        }
        sheetActive = sheetLayout != null && (readingCheck() || preferSheet);
        refreshSheetDisplay();
        if (wasActive != sheetActive) placeLayout(getResources().getConfiguration());
        else resizePortraitRoll();
    }

    /** Attach piece, hand selection, and measure positions to the next attempt. */
    private void updateHistoryLesson() {
        Map<String, Object> lesson = new LinkedHashMap<>();
        List<List<Number>> measures = new ArrayList<>();
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        String hand = "one";
        if (keyboard.practiceMode() == PracticeMode.TWO_HANDS) hand = "two";
        if (keyboard.practiceMode() == PracticeMode.ALL_NOTES) hand = "all";
        if (selectedPhrase >= 0) {
            hand = phrasePart.name().toLowerCase(Locale.ROOT);
        }
        if (sheetLayout != null) {
            for (NativeSheetMusic.Measure measure : sheetLayout.measures) {
                measures.add(Arrays.asList(measure.number, measure.start * 10L, measure.end * 10L));
            }
        }
        lesson.put("pieceId", localPiece == null ? song.id : localPiece.id());
        lesson.put("title", localPiece == null ? song.label : localPiece.title);
        lesson.put("handMode", hand);
        lesson.put("phraseIndex", selectedPhrase < 0 ? org.json.JSONObject.NULL : selectedPhrase);
        lesson.put("measures", measures);
        // Both kinds of bar excerpt are compared by their bars and never count as a whole piece.
        if (adaptiveFocus != null || passage != null) lesson.put("adaptive", true);
        keyboard.setHistoryLesson(lesson);
    }

    /**
     * Give short landscape screens more staff space by putting choices on one row.
     * @param configuration active screen dimensions and orientation
     */
    private void layoutSheetHeader(Configuration configuration) {
        boolean compact = sheetActive && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                && configuration.screenHeightDp <= 420;
        subtitleRow.setVisibility(compact ? GONE : VISIBLE);
        scoreRow.setVisibility(compact ? GONE : VISIBLE);
        inset(progressRow, 15, 0, 15, compact ? 3 : 10);
        int feedbackPadding = compact ? 4 : 10;
        inset(feedback, 15, feedbackPadding, 15, feedbackPadding);
        feedback.setMinimumHeight(dp(compact ? 28 : 59));
        int pulseSize = dp(sheetActive ? 40 : 59);
        if (visualBeat.getLayoutParams().width != pulseSize) {
            visualBeat.setLayoutParams(new LayoutParams(pulseSize, pulseSize));
        }
    }

    /**
     * Select the lesson view without replacing the current score or resetting playback.
     * @param showSheet whether notation is requested
     */
    private void setSheetMode(boolean showSheet) {
        if (readingCheck() || sheetActive == showSheet || (showSheet && sheetLayout == null)) return;
        preferences.sheetMusicPreferred(showSheet);
        sheetActive = showSheet;
        refreshSheetDisplay();
        placeLayout(getResources().getConfiguration());
    }

    /** Apply display mode and mark the active settings option. */
    private void refreshSheetDisplay() {
        sheetMode.setEnabled(sheetLayout != null);
        rollMode.setEnabled(!readingCheck());
        rollMode.setSelected(!sheetActive);
        sheetMode.setSelected(sheetActive);
        LessonStyle.setButtonState(rollMode, false, !sheetActive);
        LessonStyle.setButtonState(sheetMode, false, sheetActive);
        sheetKeyboard.setVisibility(sheetActive && preferences.microphone() ? VISIBLE : GONE);
        backingLegend.setVisibility(!sheetActive && keyboard.hasBackingNotes() ? VISIBLE : GONE);
        double origin = 0;
        if (sheetActive && selectedPhrase >= 0) origin = activeScore.phrases.get(selectedPhrase).start;
        keyboard.setSheetDisplay(sheetActive ? sheetLayout : null, showSheetKeyboard, origin);
    }

    /**
     * Identify the selected arrangement and its tempo for offline record storage.
     * @return record key for the catalog piece or local original
     */
    private String practiceRecordKey() {
        if (adaptiveFocus != null || passage != null) return null;
        if (localPiece != null) return localRecordKey(localPiece.recordId());
        String arrangement = keyboard.practiceMode().name();
        if (selectedPhrase >= 0) arrangement = "phrase/" + selectedPhrase + "/" + phrasePart.name();
        return songs.get(selectedSong).id + "/" + arrangement + "/" + preferences.speed();
    }

    /**
     * Build the record key for the active local arrangement.
     * @param pieceId content-derived or older library ID of the original music
     * @return key including the active arrangement and tempo
     */
    private String localRecordKey(String pieceId) {
        return pieceId + "/" + keyboard.practiceMode().name() + "/" + preferences.speed();
    }

    /**
     * Include records saved under the older Android library ID.
     * @param key current portable record key
     * @param maximum maximum possible points
     * @return highest saved score for this exercise
     */
    private int savedBestScore(String key, int maximum) {
        int points = preferences.bestScore(key, maximum);
        if (localPiece == null) return points;
        return Math.max(points, preferences.bestScore(localRecordKey(localPiece.id()), maximum));
    }

    /** Show the best score of this arrangement, or the previous round of a repeating passage. */
    private void refreshBestScore() {
        String key = practiceRecordKey();
        int rounds = keyboard.completedRounds();
        bestScore.setVisibility(key == null && rounds == 0 ? GONE : VISIBLE);
        if (key == null) {
            if (rounds > 0) {
                bestScore.setText(Translations.text("passage_round", rounds + 1,
                        scoreLabel(keyboard.previousRoundPoints(), keyboard.previousRoundMaximum())));
            }
            return;
        }
        String tempo = NativePreferences.SPEED_LABELS[preferences.speedIndex()];
        int maximum = keyboard.practiceMaximum();
        int points = savedBestScore(key, maximum);
        if (points < 0) bestScore.setText(Translations.text("no_score", tempo));
        else bestScore.setText(Translations.text("best_score", tempo, scoreLabel(points, maximum)));
    }

    /**
     * Store a completed score if it improves the record for this arrangement and tempo.
     * @param points earned points
     * @param maximum possible points for the completed attempt
     * @return whether this attempt set a new record
     */
    private boolean savePracticeRecord(int points, int maximum) {
        String key = practiceRecordKey();
        boolean record = key != null && points > savedBestScore(key, maximum)
                && preferences.saveBestScore(key, points, maximum);
        refreshBestScore();
        return record;
    }

    /**
     * Show a completed attempt and save it if it improves the catalog record.
     * @param result completed guided timeline with scoring and timing analysis
     * @param attemptId finished result in the local history
     */
    private void showPracticeResult(PracticeTimeline result, String attemptId) {
        if (closed) return;
        int points = result.points();
        int maximum = result.possiblePoints();
        Consumer<PianoLesDialog> badges = resultBadgePresenter(attemptId);
        boolean record = savePracticeRecord(points, maximum);
        Runnable returnToCourse = prepareIntroResult(points, maximum, null, false);
        String tempo = NativePreferences.SPEED_LABELS[preferences.speedIndex()];
        int percent = (int) (100L * points / maximum);
        Medal medal = Medal.forPercent(percent);
        String score = resultScore(points, maximum, percent, tempo, medal);
        showScoredResult(Translations.text("practice_result"), score, result.timingReport(preferences.microphone()),
                medal, record, true, "OK", returnToCourse, badges);
    }

    /**
     * Build the score line shared by guided and continuous results.
     * @param points earned points
     * @param maximum available points
     * @param percent score as a whole percentage
     * @param tempo selected tempo label
     * @param medal earned medal, or null below the bronze threshold
     * @return score line with tempo and optional medal name
     */
    private static String resultScore(int points, int maximum, int percent, String tempo, Medal medal) {
        String score = points + "/" + maximum + " (" + percent + "%) · " + tempo;
        if (medal != null) score += " · " + Translations.text(medal.labelKey);
        return score;
    }

    /**
     * Show the score, original medal and timing analysis as separate elements like the web result.
     * @param title localized dialog title
     * @param score formatted score and tempo
     * @param report timing analysis
     * @param medal earned medal, or null below the bronze threshold
     * @param record whether this attempt set a new personal record
     * @param centered whether to center the header, medal and score
     * @param closeLabel localized dismissal action matching the web dialog
     * @param badges presenter that attaches any newly earned badges
     * @param afterDismiss optional navigation after the learner reads the result
     */
    private void showScoredResult(String title, String score, String report, Medal medal,
                                  boolean record, boolean centered, String closeLabel, Runnable afterDismiss,
                                  Consumer<PianoLesDialog> badges) {
        Context context = getContext();
        LinearLayout content = column(context);
        int alignment = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        TextView scoreLabel = LessonStyle.label(context, score, 13.44f, LessonStyle.ACCENT, false);
        TextView summary = LessonStyle.label(context, report, 13.44f, LessonStyle.MUTED, false);

        if (medal != null) {
            int height = context.getResources().getConfiguration().screenHeightDp;
            float size = Math.max(64, Math.min(112, height * .14f));
            TextView icon = LessonStyle.label(context, medal.icon, size, LessonStyle.ACCENT, false);
            icon.setGravity(alignment);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(icon, gap(0));
        }
        scoreLabel.setGravity(alignment);
        content.addView(scoreLabel, gap(medal == null ? 0 : 8));
        if (record) {
            TextView recordLabel = LessonStyle.label(context, Translations.text("new_record"), 13.44f, LessonStyle.ACCENT, false);
            recordLabel.setGravity(alignment);
            content.addView(recordLabel, gap(0));
        }
        content.addView(summary, gap(12));
        PianoLesDialog dialog = new PianoLesDialog(context, title, content, true, alignment);
        NativeAdaptivePractice.Plan focus = adaptiveFocus;
        if (focus != null || adaptiveRetest != null) {
            Button next = LessonStyle.button(context,
                    Translations.text(focus != null ? "adaptive_retest" : "adaptive_view"), true);
            next.setOnClickListener(view -> {
                dialog.dismiss();
                if (focus == null) showPracticeData(adaptiveRetest);
                else if (!openAdaptive(focus, focus.speedIndex, false)) showAdaptiveError();
            });
            content.addView(next, gap(12));
        }
        dialog.addAction(closeLabel, false, null);
        if (afterDismiss != null) {
            dialog.setOnDismissListener(dismissed -> {
                if (!closed) afterDismiss.run();
            });
        }
        analysisDialog = dialog;
        dialog.show();
        badges.accept(dialog);
    }

    /**
     * Capture earlier evidence before updating the current record or course completion.
     * @param attemptId finished history ID, or null when no attempt was stored
     * @return presenter that adds new awards to the result once it is visible
     */
    private Consumer<PianoLesDialog> resultBadgePresenter(String attemptId) {
        Context context = getContext().getApplicationContext();
        Set<String> known = NativeBadges.current(context);
        Map<String, ?> previousScores = preferences.snapshotBestScores();
        return dialog -> {
            List<JSONObject> displayed = new ArrayList<>();
            Set<String> course = new LinkedHashSet<>(NativeBadges.current(context));
            course.removeAll(known);
            NativeBadgeNotices.addResultStickers(dialog, displayed, course);
            if (attemptId == null) return;
            importer.execute(() -> {
                try {
                    Set<String> awards = NativeBadgeNotices.resultAwards(context,
                            PracticeHistoryTransfer.readAttempts(context), preferences.exportBestScores(context, previousScores),
                            attemptId, known);
                    post(() -> {
                        if (!closed) NativeBadgeNotices.addResultStickers(dialog, displayed, awards);
                    });
                } catch (IOException | JSONException unavailable) {
                    // The score remains available when the app cannot read past practice.
                }
            });
        };
    }

    /**
     * Show the interim analysis while preserving the paused attempt.
     * @param report localized summary of the current attempt
     */
    private void showPauseResult(String report) {
        if (closed) return;
        Context context = getContext();
        TextView summary = LessonStyle.label(context, report, 13.44f, LessonStyle.MUTED, false);
        analysisDialog = NativeSettings.showInformation(context, Translations.text("interim_analysis"), summary, true);
    }

    /**
     * Save the continuous score and show its timing analysis.
     * @param attempt completed continuous attempt
     * @param microphone whether pitch and timing were estimated from audio
     * @param attemptId finished result in the local history
     */
    private void showPerformanceResult(PerformanceAttempt attempt, boolean microphone, String attemptId) {
        if (closed) return;
        int maximum = attempt.maximum();
        if (maximum == 0) return;
        int points = attempt.points();
        Consumer<PianoLesDialog> badges = resultBadgePresenter(attemptId);
        boolean record = savePracticeRecord(points, maximum);
        Map<String, Object> timing = attempt.timingSnapshot(Double.POSITIVE_INFINITY);
        Runnable returnToCourse = prepareIntroResult(points, maximum, timing, !microphone);
        int percent = (int) (100L * points / maximum);
        Medal medal = Medal.forPercent(percent);
        String tempo = NativePreferences.SPEED_LABELS[preferences.speedIndex()];
        String score = resultScore(points, maximum, percent, tempo, medal);
        String report = attempt.report(microphone, Double.POSITIVE_INFINITY);
        if (localPiece == null && "duet".equals(songs.get(selectedSong).assessment)) {
            report += "\n\n" + NativeIntroResult.duetSummary(timing, !microphone);
        }
        showScoredResult(Translations.text("play_at_tempo_result"), score, report,
                medal, record, false, Translations.text("close"), returnToCourse, badges);
    }

    /**
     * Save completed course progress and defer navigation until the result is dismissed.
     * @param points score computed by the current practice mode
     * @param maximum available points
     * @param timing completed timed attempt summary, or null for guided practice
     * @param direct whether the learner used the screen keys or MIDI
     * @return action to run on dismissal, or null for a regular catalog piece
     */
    private Runnable prepareIntroResult(int points, int maximum, Map<String, Object> timing, boolean direct) {
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        if (localPiece != null || song.course == null) return null;
        String lessonId = song.course.optString("id");
        if (song.preparation || (song.course.has("checks") && song.assessment.isEmpty())
                || ("duet".equals(song.assessment) && timing == null)) {
            return () -> getIntroLessons().returnToPractice(lessonId, !song.preparation);
        }
        boolean passed = NativeIntroResult.passed(song, points, maximum, timing, direct);
        if (passed && song.course.optBoolean("requireAllChecks")) {
            NativeIntroLessons.complete(getContext(), song.id);
            org.json.JSONArray checks = song.course.optJSONArray("checks");
            android.content.SharedPreferences progress = NativeIntroProgress.storage(getContext());
            boolean allPassed = true;
            for (int index = 0; index < checks.length(); index++) {
                if (progress.getBoolean(checks.optJSONObject(index).optString("id"), false)) continue;
                allPassed = false;
                break;
            }
            if (allPassed) NativeIntroLessons.complete(getContext(), lessonId);
        } else if (passed) {
            NativeIntroLessons.complete(getContext(), lessonId);
        }
        String message = null;
        if (!passed) {
            int percent = (int) (100L * points / maximum);
            message = Medal.forPercent(percent) == null ? "intro_bronze_required" : "intro_practice_retry";
        }
        return getIntroLessons().finishAttempt(song.course, passed, message, timing != null,
                hasMoreTimingErrors(timing));
    }

    /**
     * Decide whether played notes landed early or late more often than pitches were missed or added.
     * @param timing completed timed-attempt summary, or null in guided practice
     * @return whether to recommend the pulse and rests lesson
     */
    private static boolean hasMoreTimingErrors(Map<String, Object> timing) {
        if (timing == null) return false;
        int early = ((Number) timing.get("early")).intValue();
        int late = ((Number) timing.get("late")).intValue();
        int missed = ((Number) timing.get("missed")).intValue();
        int extra = ((Number) timing.get("extra")).intValue();
        return early + late > missed + extra;
    }

    /** @return whether the active score is a sight-reading check with hidden staff labels and fingering */
    private boolean readingCheck() {
        return localPiece == null && "sight".equals(songs.get(selectedSong).assessment);
    }

    /**
     * Format an exact score and the medal earned at its percentage threshold.
     * @param points earned points
     * @param maximum positive number of possible points
     * @return visible score with an icon and medal name when earned
     */
    static String scoreLabel(int points, int maximum) {
        int percent = (int) (100L * points / maximum);
        String score = points + "/" + maximum + " (" + percent + "%)";
        Medal medal = Medal.forPercent(percent);
        return medal == null ? score : score + " · " + medal.icon + " " + Translations.text(medal.labelKey);
    }

    /**
     * Avoid a layout pass when live feedback is unchanged.
     * @param view visible feedback element
     * @param text latest text from the lesson
     */
    private static void setText(TextView view, String text) {
        if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    /**
     * Determine whether a follow-up assessment also removes static key labels.
     * @return true for an unseen passage in the follow-up reading course
     */
    private boolean advancedReadingCheck() {
        return readingCheck() && songs.get(selectedSong).course.optInt("lessonNumber") > 10;
    }

    /** Pause the current score and open the bundled notation reference. */
    private void showMusicSymbols() {
        keyboard.pause();
        NativeMusicSymbols.show(getContext());
    }

    /** Release the lesson's input and show which notes the selected input delivers. */
    private void showInputCheck() {
        keyboard.pause();
        if (inputCheck == null) inputCheck = new NativeInputCheck(getContext(), preferences, microphoneBridge);
        inputCheck.show();
    }

    /** Pause transport and release touches while the activity is in the background. */
    public void pause() {
        if (inputCheck != null) inputCheck.dismiss();
        keyboard.pause();
        if (settingsOpen && !tour.isShowing() && (practiceData == null || !practiceData.isShowing())) {
            setSettingsOpen(false);
        }
    }

    /** Release the native synthesizer when the activity is destroyed. */
    public void close() {
        closed = true;
        tour.dismiss();
        closeSettings();
        if (analysisDialog != null) analysisDialog.dismiss();
        if (introLessons != null) introLessons.dismiss();
        if (inputCheck != null) inputCheck.dismiss();
        if (practiceImport != null) practiceImport.dismiss();
        if (practiceData != null) practiceData.dismiss();
        cancelImport();
        importer.shutdownNow();
        keyboard.close();
    }

    /** @return supported MIME values for the Android document picker */
    public static String[] importMimeTypes() { return NativeLocalMusic.mimeTypes(); }

    /**
     * Open the exact historical arrangement or the selected two-bar excerpt using shared catalog assets.
     * @param plan previously analyzed catalog transition
     * @param speedIndex selected index in the existing tempo control
     * @param focus true for the excerpt, false for the same-settings full retest
     * @return whether the lesson could be prepared without changing the existing score on validation failure
     */
    private boolean openAdaptive(NativeAdaptivePractice.Plan plan, int speedIndex, boolean focus) {
        int index = -1;
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).id.equals(plan.piece)) {
                index = i;
                break;
            }
        }
        if (index < 0 || speedIndex < 0 || speedIndex >= NativePreferences.SPEEDS.length) return false;
        NativeScoreLibrary.Song song = songs.get(index);
        try {
            NativeScoreLibrary.Score score = NativeScoreLibrary.load(getContext(), song);
            if (score.sheetMusic == null) return false;
            String key = "one";
            if (plan.mode == PracticeMode.TWO_HANDS) key = "two";
            if (plan.mode == PracticeMode.ALL_NOTES) key = "full";
            NativeSheetMusic.Layout notation = NativeSheetMusic.adaptiveLayout(score.sheetMusic.layout(key), plan);
            NativeScoreLibrary.Score playable = score;
            if (focus) playable = NativeScoreLibrary.adaptiveExcerpt(score, plan);
            List<ScoreNote> targets = playable.targets;
            if (plan.mode == PracticeMode.TWO_HANDS) targets = playable.twoHands;
            if (plan.mode == PracticeMode.ALL_NOTES) targets = playable.listening;
            if (targets.isEmpty()) return false;
            cancelImport();
            keyboard.pause();
            activeScore = score;
            localPiece = null;
            selectedSong = index;
            clearPassage();
            selectedPhrase = -1;
            phrasePart = PracticePhrase.Part.RIGHT;
            adaptiveFocus = focus ? plan : null;
            adaptiveNotation = focus ? notation : null;
            adaptiveRetest = focus ? null : plan;
            preferences.song(song.id);
            preferences.speedIndex(speedIndex);
            preferences.input(plan.input);
            preferences.continuous(plan.continuous);
            keyboard.setScore(playable);
            keyboard.setPracticeMode(plan.mode);
            NativeSettings.refreshAdaptiveSettings(settingsContent, preferences);
            refreshPhraseControls();
            modePicker.setEnabled(true);
            setSettingsOpen(false);
            updateTrack(song.label, focus ? Translations.text("adaptive_bars", plan.lead, plan.target) : song.subtitle);
            return true;
        } catch (IOException | JSONException error) {
            return false;
        }
    }

    /** Explain when a saved practice suggestion can no longer be loaded. */
    private void showAdaptiveError() {
        PianoLesDialog.showMessage(getContext(), Translations.text("adaptive_start"), Translations.text("adaptive_unavailable"));
    }

    /** Clear generated exercise state after the learner chooses an independent lesson. */
    private void clearAdaptive() {
        adaptiveFocus = null;
        adaptiveNotation = null;
        adaptiveRetest = null;
        clearPassage();
    }

    /** Forget the bars chosen by the learner before opening another part of the piece. */
    private void clearPassage() {
        passage = null;
        passageNotation = null;
    }

    /** Pause playback and open the practice-data panel if it is not already visible. */
    private void showPracticeData() {
        showPracticeData(null);
    }

    /**
     * Open the report with an optional transition kept in view after a retest.
     * @param review transition that the learner just retested, or null for general history
     */
    private void showPracticeData(NativeAdaptivePractice.Plan review) {
        if (practiceData != null && practiceData.isShowing()) return;
        keyboard.pause();
        practiceData = new NativePracticeData(getContext(), chooseHistory, this::openAdaptive, review, importer);
        refreshPracticeProgress(practiceData);
    }

    /**
     * Read and summarize local records off the UI thread for the currently open panel.
     * @param panel opening of practice data that should receive the report
     */
    private void refreshPracticeProgress(NativePracticeData panel) {
        Context context = getContext().getApplicationContext();
        importer.execute(() -> {
            try {
                JSONArray attempts = PracticeHistoryTransfer.readAttempts(context);
                JSONArray records = preferences.exportBestScores(context);
                Set<String> awards = NativeBadges.reconcile(context, attempts, records);
                NativePracticeProgress.Report report = NativePracticeProgress.summarize(
                        attempts, records, songs, System.currentTimeMillis(), panel.review,
                        new JSONObject(NativeScoreLibrary.readAsset(context, NativePracticeLevel.RULES_ASSET)));
                post(() -> {
                    if (closed || !panel.isShowing()) return;
                    panel.showReport(report);
                    panel.showHistoricalBadges(awards);
                });
            } catch (IOException | JSONException error) {
                post(() -> {
                    if (!closed && panel.isShowing()) {
                        List<NativePracticeProgress.Row> unavailable = java.util.Collections.singletonList(
                                NativePracticeProgress.Row.message("progress_unavailable"));
                        panel.showProgress(unavailable);
                        panel.setRecords(unavailable);
                    }
                });
            }
        });
    }

    /** Show a document picker launch failure in the practice-data panel. */
    public void showPracticePickerError() {
        if (closed || practiceData == null || !practiceData.isShowing()) return;
        practiceData.showStatus(Translations.text("the_file_picker_could_not_be_opened"));
    }

    /**
     * Export or validate a document selected through the system picker off the UI thread.
     * @param uri document URI with temporary Android access
     * @param exporting whether to write the backup
     */
    public void transferPracticeHistory(Uri uri, boolean exporting) {
        if (closed) return;
        Context context = getContext().getApplicationContext();
        showPracticeData();
        NativePracticeData panel = practiceData;
        panel.setBusy(true);
        boolean includeMusic = panel.includeMusic();
        importer.execute(() -> {
            try {
                if (exporting) {
                    PracticeHistoryTransfer.Backup backup = PracticeHistoryTransfer.exportTo(context, uri, true, includeMusic);
                    int musicCount = backup.music == null ? 0 : backup.music.length();
                    String message = Translations.text("backup_export_summary",
                            backup.attempts.length(), backup.bestScores.length(), musicCount);
                    post(() -> showHistoryStatus(panel, message));
                } else {
                    PracticeHistoryTransfer.Backup backup = PracticeHistoryTransfer.read(context, uri);
                    post(() -> confirmPracticeHistoryImport(panel, backup));
                }
            } catch (IOException | JSONException | SecurityException error) {
                if (exporting) {
                    post(() -> showHistoryStatus(panel, Translations.text("export_failed")));
                } else {
                    post(() -> confirmPracticeHistoryImport(panel, null));
                }
            }
        });
    }

    /**
     * Show a separate PianoLes dialog with the backup preview or validation error.
     * @param panel opening that requested the selected file
     * @param backup validated attempts and records, or null when validation failed
     */
    private void confirmPracticeHistoryImport(NativePracticeData panel, PracticeHistoryTransfer.Backup backup) {
        if (!panel.isShowing()) return;
        panel.setBusy(false);
        practiceImport = new NativePracticeImport(getContext(), backup, this::mergePracticeHistory);
    }

    /**
     * Merge validated attempts and improve personal records on the worker.
     * @param panel import dialog that received the confirmation
     * @param backup validated file confirmed by the learner
     */
    private void mergePracticeHistory(NativePracticeImport panel, PracticeHistoryTransfer.Backup backup) {
        if (closed) return;
        Context context = getContext().getApplicationContext();
        panel.setBusy(true);
        importer.execute(() -> {
            try {
                int added = PracticeHistoryTransfer.merge(context, backup.attempts);
                int improved = preferences.mergeBestScores(backup.bestScores);
                if (backup.settings != null) {
                    org.json.JSONArray music = backup.music == null ? new org.json.JSONArray() : backup.music;
                    String selected = backup.settings.isNull("song") ? null : backup.settings.getString("song");
                    String song = FullAppBackup.restoreMusic(context, music, selected);
                    FullAppBackup.restoreSettings(context, backup.settings, song);
                    if (backup.lessonProgress != null) {
                        NativeIntroProgress.merge(context, backup.lessonProgress);
                    }
                    if (backup.badges != null) NativeBadges.merge(context, backup.badges);
                }
                String message = Translations.text("import_summary", added, backup.attempts.length() - added, improved);
                post(() -> {
                    if (closed) return;
                    refreshBestScore();
                    panel.showResult(message, true);
                    panel.afterDismiss(() -> {
                        if (closed) return;
                        if (backup.settings != null) ((Activity) getContext()).recreate();
                        else if (practiceData != null && practiceData.isShowing()) {
                            refreshPracticeProgress(practiceData);
                        }
                    });
                });
            } catch (IOException | JSONException | SecurityException error) {
                post(() -> panel.showResult(Translations.text("import_failed_try_again"), false));
            }
        });
    }

    /**
     * Report a worker outcome only in the opening of the panel that requested it.
     * @param panel requesting panel, which may have been dismissed while the worker ran
     * @param message localized outcome
     */
    private void showHistoryStatus(NativePracticeData panel, String message) {
        if (panel.isShowing()) panel.showStatus(message);
    }

    /**
     * Copy, validate and save a local recording or MIDI document on a worker.
     * @param uri selected local document URI
     */
    public void importRecording(Uri uri) {
        if (closed) return;
        cancelImport();
        keyboard.pause();
        PracticeMode requestedMode = keyboard.practiceMode();
        int generation = importGeneration;
        Context context = getContext();
        lessonSubtitle.setText(Translations.text("importing_music"));
        pendingImport = importer.submit(() -> {
            NativeLocalMusic.Piece piece = null;
            try {
                piece = NativeLocalMusic.stage(context, uri, documentTitle(context, uri));
                NativeScoreLibrary.Score score = decodeLocalPiece(context, piece);
                piece.resolveRecordId();
                piece.save(score.seconds);
                NativeLocalMusic.Piece saved = piece;
                post(() -> completeImport(generation, saved, score, requestedMode));
            } catch (IOException | JSONException | RuntimeException error) {
                if (piece != null) piece.discard();
                post(() -> importFailed(generation));
            }
        });
    }

    /**
     * Reopen a saved file without requiring the original document or provider permission.
     * @param piece app-private library entry
     * @param mode preferred practice arrangement
     */
    private void openLocalPiece(NativeLocalMusic.Piece piece, PracticeMode mode) {
        cancelImport();
        keyboard.pause();
        int generation = importGeneration;
        Context context = getContext();
        lessonSubtitle.setText(Translations.text("loading_piece"));
        pendingImport = importer.submit(() -> {
            try {
                NativeScoreLibrary.Score score = decodeLocalPiece(context, piece);
                piece.resolveRecordId();
                post(() -> completeImport(generation, piece, score, mode));
            } catch (IOException | RuntimeException error) {
                post(() -> importFailed(generation));
            }
        });
    }

    /**
     * Build practice data using the decoder selected by the saved MIME type.
     * @param context host context for native media access
     * @param piece app-private original and its format
     * @return parsed MIDI score or transcribed recording
     */
    private static NativeScoreLibrary.Score decodeLocalPiece(Context context, NativeLocalMusic.Piece piece) throws IOException {
        if (piece.isMidi()) {
            if (piece.original().length() > NativeMidiFile.MAX_BYTES) throw new IOException("MIDI is too large");
            return NativeMidiFile.read(Files.readAllBytes(piece.original().toPath()));
        }
        return NativeAudioImport.read(context, Uri.fromFile(piece.original()));
    }

    /** Reject stale decoder results after loading another file or song. */
    private void cancelImport() {
        importGeneration++;
        if (pendingImport != null) pendingImport.cancel(true);
        pendingImport = null;
        lessonSubtitle.setText(trackSubtitle);
    }

    /**
     * Read the name supplied by the document provider without accessing a raw file path.
     * @param context document context
     * @param uri selected local document
     * @return display title for the imported lesson
     */
    private static String documentTitle(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) {
                    int suffix = name.lastIndexOf('.');
                    if (suffix > 0 && suffix < name.length() - 1) return name.substring(0, suffix);
                    return name;
                }
            }
        } catch (RuntimeException ignored) {
            // A provider may allow reading audio without exposing metadata.
        }
        return Translations.text("my_recording");
    }

    /**
     * Install a validated library piece if the request still owns the selection.
     * @param generation decoder request generation
     * @param piece committed local library entry
     * @param score transcribed or parsed note data
     * @param mode preferred arrangement for MIDI
     */
    private void completeImport(int generation, NativeLocalMusic.Piece piece,
            NativeScoreLibrary.Score score, PracticeMode mode) {
        if (closed || generation != importGeneration) return;
        try {
            if (piece.isMidi()) {
                keyboard.setScore(score);
                keyboard.setPracticeMode(mode.forScore(false));
            } else {
                NativeRecording recording = new NativeRecording(getContext(), Uri.fromFile(piece.original()));
                keyboard.setRecording(score, recording);
                preferences.mode(PracticeMode.ONE_HAND);
            }
        } catch (IOException | RuntimeException error) {
            importFailed(generation);
            return;
        }
        pendingImport = null;
        activeScore = score;
        clearAdaptive();
        localPiece = piece;
        selectedPhrase = -1;
        phrasePart = PracticePhrase.Part.RIGHT;
        modePicker.setEnabled(piece.isMidi());
        preferences.song(piece.id());
        refreshPhraseControls();
        updateTrack(piece.title, Translations.text("my_music") + " · " + piece.type);
    }

    /**
     * Report a malformed or unrecognizable recording without replacing the lesson.
     * @param generation failing import's request generation
     */
    private void importFailed(int generation) {
        if (closed || generation != importGeneration) return;
        pendingImport = null;
        lessonSubtitle.setText(trackSubtitle);
        PianoLesDialog.showMessage(getContext(), Translations.text("import_failed"),
                Translations.text("this_file_could_not_be_read_or_saved"));
    }

    /**
     * Add a styled transport action to the shared portrait and landscape row.
     * @param label visible action label
     * @param primary whether the button is the lilac primary action
     * @param action handler called on the activity thread
     * @return native action button used for live feedback
     */
    private Button addButton(String label, boolean primary, Runnable action) {
        Button button = LessonStyle.button(getContext(), label, primary);
        button.setSingleLine();
        button.setOnClickListener(view -> action.run());
        addControl(button, new LayoutParams(-2, -2));
        return button;
    }

    /**
     * Add a square transport control with an accessible label and a centered vector.
     * @param resource initial icon resource
     * @param label initial description announced by accessibility services
     * @param action action to run when the control is pressed
     * @return button so its icon and description can follow playback state
     */
    private ImageButton addTransportButton(int resource, String label, Runnable action) {
        int buttonSize = dp(48);
        ImageButton button = LessonStyle.transportButton(getContext(), resource, label);
        button.setOnClickListener(view -> action.run());
        addControl(button, new LayoutParams(buttonSize, buttonSize));
        return button;
    }

    /**
     * Insert a button into the shared portrait and landscape control row.
     * @param button control to add
     * @param params control dimensions before applying spacing between buttons
     */
    private void addControl(View button, LayoutParams params) {
        if (controls.getChildCount() > 0) {
            params.setMarginStart(dp(7));
        }
        controls.addView(button, params);
    }

    /**
     * Pause the lesson and open the searchable catalog without discarding progress.
     * @param chooseAudio opens Android's local document picker
     */
    private void chooseScore(Runnable chooseAudio) {
        keyboard.pause();
        songPicker.setEnabled(false);
        Context context = getContext();
        importer.submit(() -> {
            List<NativeLocalMusic.Piece> pieces = NativeLocalMusic.list(context);
            for (NativeLocalMusic.Piece piece : pieces) piece.duration();
            post(() -> {
                if (closed) return;
                songPicker.setEnabled(true);
                NativeLibraryPicker.showSongs(context, songs, () -> localPiece == null ? selectedSong : -1,
                        keyboard.practiceMode() == PracticeMode.TWO_HANDS, this::selectScore,
                        pieces, () -> localPiece == null ? null : localPiece.id(),
                        piece -> openLocalPiece(piece, keyboard.practiceMode()),
                        this::removeLocalPiece, chooseAudio);
            });
        });
    }

    /**
     * Remove one private copy and restore a bundled lesson if it was in use.
     * @param piece library entry explicitly confirmed for removal
     * @return whether the private copy was removed
     */
    private boolean removeLocalPiece(NativeLocalMusic.Piece piece) {
        try {
            piece.delete();
            if (localPiece != null && localPiece.id().equals(piece.id())) {
                preferences.song(songs.get(selectedSong).id);
                selectScore(selectedSong);
            }
            return true;
        } catch (IOException error) {
            PianoLesDialog.showMessage(getContext(), Translations.text("removal_failed"),
                    Translations.text("piece_remove_error"));
            return false;
        }
    }

    /** Offer the practice arrangements available in the currently selected score. */
    private void chooseMode() {
        PracticeMode[] options = {PracticeMode.ONE_HAND, PracticeMode.ALL_NOTES};
        if (!activeScore.twoHands.isEmpty()) options = PracticeMode.values();
        PracticeMode[] available = options;
        CharSequence[] labels = new CharSequence[available.length];
        int checked = 0;
        for (int i = 0; i < available.length; i++) {
            labels[i] = modeLabel(available[i]);
            if (available[i] == keyboard.practiceMode()) checked = i;
        }
        keyboard.pause();
        PianoLesDialog.showChoices(getContext(), Translations.text("practice_with"),
                labels, checked, index -> {
                    if (passage != null && openPassage(passage, available[index])) return;
                    clearAdaptive();
                    selectedPhrase = -1;
                    phrasePart = PracticePhrase.Part.RIGHT;
                    keyboard.setScore(activeScore);
                    keyboard.setPracticeMode(available[index]);
                    refreshPhraseControls();
                    if (localPiece != null) {
                        updateTrack(localPiece.title, Translations.text("my_music") + " · " + localPiece.type);
                    } else {
                        NativeScoreLibrary.Song song = songs.get(selectedSong);
                        updateTrack(song.label, song.subtitle);
                    }
                });
    }

    /** Pause and offer the full piece, authored excerpts and their available hand steps. */
    private void choosePhrase() {
        keyboard.pause();
        Consumer<Boolean> fingering = null;
        if (activeScore.hasFingering()) fingering = this::applyPhraseFingering;
        NativePassagePicker passagePicker = null;
        if (hasSelectableBars()) {
            passagePicker = new NativePassagePicker(getContext(), NativePassage.bars(activeScore), passage);
        }
        int selected = passage == null ? selectedPhrase : NativeLibraryPicker.OWN_PASSAGE;
        NativeLibraryPicker.showPhrases(getContext(), activeScore.phrases, selected, phrasePart,
                !activeScore.twoHands.isEmpty(), this::confirmPhrase, !"off".equals(preferences.fingering()), fingering,
                passagePicker, this::confirmPassage);
    }

    /** @return whether the learner may choose bars; course exercises are assessed as a whole */
    private boolean hasSelectableBars() {
        return localPiece == null && songs.get(selectedSong).course == null && !NativePassage.bars(activeScore).isEmpty();
    }

    /**
     * Open newly chosen bars in the current hand mode, leaving an unchanged choice in place.
     * @param chosen bars and repeat setting from the picker
     * @return whether the bars contain notes for this hand mode
     */
    private boolean confirmPassage(NativePassage chosen) {
        return chosen.matches(passage) || openPassage(chosen, keyboard.practiceMode());
    }

    /**
     * Replace the lesson with the chosen bars, keeping the current one if they have no notes.
     * @param chosen bars and repeat setting
     * @param mode practice arrangement for these bars
     * @return whether the passage was opened
     */
    private boolean openPassage(NativePassage chosen, PracticeMode mode) {
        NativePassage.Excerpt excerpt = chosen.excerpt(activeScore, mode);
        if (excerpt == null) return false;
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        clearAdaptive();
        passage = chosen;
        passageNotation = excerpt.notation;
        selectedPhrase = -1;
        phrasePart = PracticePhrase.Part.RIGHT;
        keyboard.setScore(excerpt.score);
        keyboard.setPracticeMode(mode);
        keyboard.setRepeating(chosen.repeat);
        refreshPhraseControls();
        updateTrack(song.label, chosen.repeat ? Translations.text("passage_repeating") : song.subtitle);
        return true;
    }

    /**
     * Apply the confirmed switch without changing the part, tempo or practice mode.
     * @param enabled whether to show fingers during practice
     */
    private void applyPhraseFingering(boolean enabled) {
        String current = preferences.fingering();
        if (enabled == !"off".equals(current)) return;
        preferences.fingering(enabled ? "all" : "off");
        NativeSettings.refreshFingering(settingsContent, preferences, keyboard.hasFingering());
        keyboard.invalidate();
    }

    /**
     * Install the selected phrase and hand when the arrangement has changed.
     * @param index selected phrase index, or -1 for the whole piece
     * @param part selected hand step
     */
    private void confirmPhrase(int index, PracticePhrase.Part part) {
        if (adaptiveFocus == null && passage == null && selectedPhrase == index && phrasePart == part) return;
        clearAdaptive();
        selectedPhrase = index;
        phrasePart = part;
        applyPhraseSelection();
    }

    /** Replace the active track with the chosen excerpt or restore the full score. */
    private void applyPhraseSelection() {
        if (selectedPhrase < 0) {
            keyboard.setScore(activeScore);
        } else {
            PracticePhrase phrase = activeScore.phrases.get(selectedPhrase);
            NativeScoreLibrary.Score score = NativeScoreLibrary.excerpt(activeScore, phrase, phrasePart);
            if (score.targets.isEmpty()) {
                selectedPhrase = -1;
                keyboard.setScore(activeScore);
            } else {
                keyboard.setPhrase(score);
            }
        }
        refreshPhraseControls();
        NativeScoreLibrary.Song song = songs.get(selectedSong);
        if (selectedPhrase < 0) updateTrack(song.label, song.subtitle);
        else updateTrack(song.label, phraseInstruction(activeScore.phrases.get(selectedPhrase)));
    }

    /** Reflect the selected excerpt and whole-piece hand mode in their controls. */
    private void refreshPhraseControls() {
        boolean hasPhrases = adaptiveFocus != null || !activeScore.phrases.isEmpty() || hasSelectableBars();
        phrasePicker.setVisibility(hasPhrases ? VISIBLE : GONE);
        String title = Translations.text("whole_piece");
        if (selectedPhrase >= 0) title = activeScore.phrases.get(selectedPhrase).title;
        if (adaptiveFocus != null) title = Translations.text("adaptive_bars", adaptiveFocus.lead, adaptiveFocus.target);
        if (passage != null) title = passage.label(activeScore);
        setPickerText(phrasePicker, title, Translations.text("choose_a_practice_phrase"));
        modePicker.setText(modeLabel(keyboard.practiceMode()));
    }

    /**
     * Return the learning goal for the selected hand step.
     * @param phrase selected score excerpt
     * @return instruction displayed in the lesson heading
     */
    private String phraseInstruction(PracticePhrase phrase) {
        switch (phrasePart) {
            case LEFT: return Translations.text("phrase_bass_tip");
            case BOTH: return Translations.text("phrase_both_hands_tip");
            default: return phrase.goal;
        }
    }

    /**
     * Resolve the localized label for a practice arrangement.
     * @param mode practice arrangement
     * @return label for the dialog and current selection
     */
    private String modeLabel(PracticeMode mode) {
        switch (mode) {
            case TWO_HANDS: return Translations.text("2_hands");
            case ALL_NOTES: return Translations.text("all_notes");
            default: return Translations.text("1_hand");
        }
    }

    /**
     * Load a selected piece, retaining the previous lesson if reading fails.
     * @param index position in the catalog
     * @return whether the selected score was installed
     */
    private boolean selectScore(int index) {
        NativeScoreLibrary.Song song = songs.get(index);
        try {
            cancelImport();
            NativeScoreLibrary.Score score = NativeScoreLibrary.load(getContext(), song);
            clearAdaptive();
            activeScore = score;
            localPiece = null;
            selectedSong = index;
            keyboard.setScore(score);
            if (song.course != null) {
                PracticeMode mode = song.twoHands ? PracticeMode.TWO_HANDS : PracticeMode.ONE_HAND;
                // Chords need several notes per hand, which only the complete arrangement can ask for.
                if (song.allNotes) mode = PracticeMode.ALL_NOTES;
                keyboard.setPracticeMode(mode);
            }
            if (keyboard.practiceMode() != preferences.mode()) keyboard.setPracticeMode(keyboard.practiceMode());
            selectedPhrase = -1;
            phrasePart = PracticePhrase.Part.RIGHT;
            refreshPhraseControls();
            keyboard.setReadingCheck(readingCheck(), advancedReadingCheck());
            preferences.song(song.id);
            modePicker.setEnabled(true);
            updateTrack(song.label, song.subtitle);
            return true;
        } catch (IOException | JSONException error) {
            PianoLesDialog.showMessage(getContext(), Translations.text("could_not_load_the_piece"),
                    Translations.text("score_load_error"));
            return false;
        }
    }
}
