package nl.pianoles.nativepreview;

import nl.pianoles.AppLanguage;
import nl.pianoles.Translations;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import nl.pianoles.R;
import android.content.Context;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.function.Consumer;

/** Display persisted native options and app information. */
final class NativeSettings {
    static final String MUSIC_SYMBOLS = "music_symbols";
    static final String TOUR_TEMPO = "tourTempo";
    static final String TOUR_INPUT = "tourInput";
    static final String TOUR_PRACTICE = "tourPractice";
    private static final int LABEL_CONTROL_GAP_DP = 5;
    private static final int VOLUME_SECTION_EXTRA_GAP_DP = 8;
    private static final int SETTINGS_HELP_MAX_WIDTH_DP = 360;
    private static final int SETTINGS_HELP_EXTRA_MARGIN_DP = 24;
    private static final int SETTINGS_HELP_BUTTON_DP = 22;
    private static final int LESSONS_BUTTON_FILL = 0xff352b49;
    private static final int LESSONS_BUTTON_BORDER = 0xff55436b;
    private static final int LESSONS_BUTTON_OUTLINE = 0xffbca5ff;

    private static final String PRIVACY_SITE = "https://azalin1975.github.io/pianoles-public/";
    private static final String ALL_VISUAL_AIDS = "allVisualAids";
    private static final String FINGERING_HINT = "fingering_hint";
    private static final String FINGERING_STATUS = "fingeringStatus";
    private static final String[] FINGERING_MODES = {"off", "key", "all"};
    static final String TOUR_LESSONS = "tourLessons";
    private static final String ADAPTIVE_SPEED = "adaptiveSpeed";
    private static final String ADAPTIVE_MICROPHONE = "adaptiveMicrophone";
    private static final String ADAPTIVE_MIDI = "adaptiveMidi";
    private static final String INPUT_CHECK = "inputCheck";
    private static final String ADAPTIVE_SCREEN = "adaptiveScreen";
    private static final String ADAPTIVE_GUIDED = "adaptiveGuided";
    private static final String ADAPTIVE_CONTINUOUS = "adaptiveContinuous";

    /** Prevent construction of this view builder. */
    private NativeSettings() {}

    /**
     * Build the settings and information for the scrollable menu.
     * @param context activity context
     * @param preferences local settings store
     * @param lessonHost observes MIDI as long as the native lesson is attached
     * @param onChange refresh hook for the lesson surface and audio
     * @param onVisualChange redraws the lesson when a visual aid changes
     * @param mode whole-piece practice arrangement picker
     * @param displayModes lesson view controls and optional keyboard switch
     * @param startTour opens the introductory tour from settings
     * @param openMusicSymbols opens the reference and pauses practice
     * @param openIntro opens the separate beginner course
     * @param openInputCheck shows the notes recognized through the selected input
     * @return interactive controls without a modal dialog wrapper
     */
    static LinearLayout create(Activity context, NativePreferences preferences, View lessonHost, Runnable onChange, Runnable onVisualChange,
                               Button mode, View displayModes, Runnable startTour, Runnable openIntro, Runnable openMusicSymbols,
                               Runnable openInputCheck) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        Button speed = LessonStyle.button(context, NativePreferences.SPEED_PERCENT_LABELS[preferences.speedIndex()], false);
        speed.setTag(ADAPTIVE_SPEED);
        speed.setOnClickListener(view -> PianoLesDialog.showChoices(context, Translations.text("playback_speed"),
                NativePreferences.SPEED_PERCENT_LABELS, preferences.speedIndex(), index -> {
                    preferences.speedIndex(index);
                    speed.setText(NativePreferences.SPEED_PERCENT_LABELS[index]);
                    onChange.run();
                }));
        LinearLayout pickers = new InputRow(context);
        LinearLayout.LayoutParams firstPicker = new LinearLayout.LayoutParams(0, -2, 1);
        firstPicker.setMarginEnd(LessonStyle.dp(context, 6));
        String arrangementTitle = Translations.text("practice_with");
        View arrangementHeading = settingsHelpHeading(context, "practice_with", "settings_hint_arrangement");
        pickers.addView(field(context, arrangementTitle, mode, arrangementHeading), firstPicker);
        String speedTitle = Translations.text("playback_speed");
        TextView speedHeading = LessonStyle.label(context, speedTitle, 12.8f, LessonStyle.MUTED, true);
        speedHeading.setMinimumHeight(LessonStyle.dp(context, SETTINGS_HELP_BUTTON_DP));
        speedHeading.setGravity(Gravity.CENTER_VERTICAL);
        pickers.addView(field(context, speedTitle, speed, speedHeading), new LinearLayout.LayoutParams(0, -2, 1));
        pickers.setTag(TOUR_TEMPO);
        Button lessons = LessonStyle.button(context, Translations.text("intro_lessons"), false);
        GradientDrawable lessonsSurface = LessonStyle.surface(context, LESSONS_BUTTON_FILL, LESSONS_BUTTON_BORDER, 10);
        ColorStateList lessonsOutline = new ColorStateList(
                new int[][]{{android.R.attr.state_hovered}, {android.R.attr.state_focused}, {}},
                new int[]{LESSONS_BUTTON_OUTLINE, LESSONS_BUTTON_OUTLINE, LESSONS_BUTTON_BORDER});
        lessonsSurface.setStroke(LessonStyle.dp(context, 2), lessonsOutline);
        lessons.setBackground(new RippleDrawable(ColorStateList.valueOf(0x207f65ba), lessonsSurface, null));
        lessons.setTag(TOUR_LESSONS);
        LessonStyle.icon(lessons, R.drawable.native_icon_book_open, lessons.getCurrentTextColor());
        lessons.setOnClickListener(view -> openIntro.run());
        content.addView(lessons);
        content.addView(createLanguageField(context), spaced(context));
        content.addView(pickers, spaced(context));

        LinearLayout inputSection = new LinearLayout(context);
        inputSection.setOrientation(LinearLayout.VERTICAL);
        inputSection.addView(settingsHelpHeading(context, "practice_input", "settings_hint_input"));
        PracticeInputRow inputs = new PracticeInputRow(context);
        Button microphone = LessonStyle.button(context, Translations.text("microphone"), false);
        microphone.setTag(ADAPTIVE_MICROPHONE);
        Button screen = LessonStyle.button(context, Translations.text("on_screen_keys"), false);
        screen.setTag(ADAPTIVE_SCREEN);
        LessonStyle.icon(microphone, R.drawable.native_icon_microphone, LessonStyle.TEXT);
        LessonStyle.icon(screen, R.drawable.native_icon_keyboard, LessonStyle.TEXT);
        Button midi = LessonStyle.button(context, Translations.text("midi"), false);
        midi.setTag(ADAPTIVE_MIDI);
        LessonStyle.icon(midi, R.drawable.native_icon_keyboard, LessonStyle.TEXT);
        NativeMidiInput midiAvailability = new NativeMidiInput(context);
        TextView midiStatus = LessonStyle.label(context, "", 13, LessonStyle.MUTED, false);
        midiStatus.setVisibility(View.GONE);
        midiStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button inputCheck = LessonStyle.button(context, Translations.text("input_check"), false);
        inputCheck.setTag(INPUT_CHECK);
        inputCheck.setOnClickListener(view -> openInputCheck.run());
        refreshInputCheck(inputCheck, preferences);
        Consumer<String> selectInput = value -> {
            if (value.equals(preferences.input())) return;
            preferences.input(value);
            updateInputButtons(preferences, microphone, screen, midi);
            refreshInputCheck(inputCheck, preferences);
            onChange.run();
        };
        lessonHost.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            private Boolean available;

            /** Observe USB inputs for the lesson, including while the menu is closed. */
            @Override
            public void onViewAttachedToWindow(View view) {
                midiStatus.setTag(midiAvailability.observeAvailability(key -> {
                    if (!view.isAttachedToWindow()) return;
                    boolean wasMissing = Boolean.FALSE.equals(available);
                    available = key == null;
                    midi.setEnabled(available);
                    midi.setAlpha(available ? 1f : .55f);
                    boolean missing = "midi_not_detected".equals(key);
                    midiStatus.setBackground(missing ? LessonStyle.surface(context, 0xff36284b, 0, 10) : null);
                    midiStatus.setTextColor(missing ? 0xffeadcff : LessonStyle.MUTED);
                    int horizontal = missing ? LessonStyle.dp(context, 10) : 0;
                    int vertical = missing ? LessonStyle.dp(context, 8) : 0;
                    midiStatus.setPadding(horizontal, vertical, horizontal, vertical);
                    midiStatus.setText(available ? "" : Translations.text(key));
                    midiStatus.setVisibility(available ? View.GONE : View.VISIBLE);
                    if (wasMissing && available) selectInput.accept("midi");
                }));
            }

            /** Release the observer when the lesson is removed from the activity. */
            @Override
            public void onViewDetachedFromWindow(View view) {
                available = null;
                clearMidiStatus(midiStatus);
            }
        });
        updateInputButtons(preferences, microphone, screen, midi);
        microphone.setOnClickListener(view -> selectInput.accept("microphone"));
        screen.setOnClickListener(view -> selectInput.accept("screen"));
        midi.setOnClickListener(view -> selectInput.accept("midi"));
        inputs.addButtons(microphone, screen, midi);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, -2);
        inputParams.topMargin = LessonStyle.dp(context, LABEL_CONTROL_GAP_DP);
        inputs.setTag(TOUR_INPUT);
        inputSection.addView(inputs, inputParams);
        inputSection.addView(midiStatus, spaced(context));
        inputSection.addView(inputCheck, spaced(context));
        content.addView(inputSection, spaced(context));
        addPracticeStyle(content, preferences, onChange);
        content.addView(displayModes, spaced(context));
        addVisualAids(content, preferences, onVisualChange);
        LinearLayout volume = new LinearLayout(context);
        volume.setOrientation(LinearLayout.VERTICAL);
        addVolume(volume, Translations.text("accompaniment"), NativePreferences.Channel.BACKING, preferences, onChange);
        addVolume(volume, Translations.text("your_part"), NativePreferences.Channel.GUIDE, preferences, onChange);
        addVolume(volume, Translations.text("metronome"), NativePreferences.Channel.METRONOME, preferences, onChange);
        LinearLayout.LayoutParams volumeSpacing = spaced(context);
        volumeSpacing.topMargin += LessonStyle.dp(context, VOLUME_SECTION_EXTRA_GAP_DP);
        content.addView(volume, volumeSpacing);

        addInformation(content, startTour, openMusicSymbols);

        refreshFingering(content, preferences, false);
        return content;
    }

    /**
     * Remove the current availability message and release its device observer.
     * @param status inline status beneath the input choices
     */
    private static void clearMidiStatus(TextView status) {
        Runnable stop = (Runnable) status.getTag();
        if (stop != null) stop.run();
        status.setTag(null);
        status.setText("");
        status.setVisibility(View.GONE);
    }

    /**
     * Offer the check only for inputs that depend on a microphone or a connected keyboard.
     * @param action button that opens the check
     * @param preferences current input choice
     */
    private static void refreshInputCheck(View action, NativePreferences preferences) {
        boolean available = preferences.microphone() || preferences.midi();
        action.setVisibility(available ? View.VISIBLE : View.GONE);
    }

    /**
     * Reflect a programmatically applied historical input, tempo and practice style.
     * @param controls the existing settings tree
     * @param preferences settings already applied to the lesson
     */
    static void refreshAdaptiveSettings(View controls, NativePreferences preferences) {
        Button speed = controls.findViewWithTag(ADAPTIVE_SPEED);
        speed.setText(NativePreferences.SPEED_PERCENT_LABELS[preferences.speedIndex()]);
        updateInputButtons(preferences, controls.findViewWithTag(ADAPTIVE_MICROPHONE),
                controls.findViewWithTag(ADAPTIVE_SCREEN), controls.findViewWithTag(ADAPTIVE_MIDI));
        refreshInputCheck(controls.findViewWithTag(INPUT_CHECK), preferences);
        updateButtonPair(controls.findViewWithTag(ADAPTIVE_GUIDED),
                controls.findViewWithTag(ADAPTIVE_CONTINUOUS), !preferences.continuous());
    }

    /**
     * Reflect a visibility change from the menu or the phrase picker.
     * @param controls subtree containing the fingering options
     * @param preferences saved visibility selection
     * @param available whether the selected practice track has finger markers
     */
    static void refreshFingering(View controls, NativePreferences preferences, boolean available) {
        String active = preferences.fingering();
        for (String mode : FINGERING_MODES) {
            Button button = controls.findViewWithTag("fingering_" + mode);
            button.setEnabled(available);
            button.setAlpha(available ? 1f : .55f);
            updateInputButton(button, available && mode.equals(active));
        }
        View hint = controls.findViewWithTag(FINGERING_HINT);
        hint.setVisibility(available ? View.VISIBLE : View.GONE);
        View status = controls.findViewWithTag(FINGERING_STATUS);
        status.setVisibility(available ? View.GONE : View.VISIBLE);
        refreshAllVisualAids(controls, preferences, available);
    }

    /**
     * Add the vertically ordered controls for the information dialogs.
     * @param content settings column containing the language picker
     * @param startTour opens the introductory tour from settings
     */
    private static void addInformation(LinearLayout content, Runnable startTour, Runnable openMusicSymbols) {
        Context context = content.getContext();
        Button sources = LessonStyle.button(context, Translations.text("music_sources"), false);
        Button practiceMethod = LessonStyle.button(context, Translations.text("about_the_practice_method"), false);
        Button tour = LessonStyle.button(context, Translations.text("getting_started_with_pianoles"), false);
        Button about = LessonStyle.button(context, Translations.text("about"), false);
        sources.setOnClickListener(view -> showInformation(context, Translations.text("music_sources"),
                createMusicSources(context), false));
        practiceMethod.setOnClickListener(view -> showInformation(context, Translations.text("about_the_practice_method"),
                createPracticeBackground(context), false));
        tour.setOnClickListener(view -> startTour.run());
        about.setOnClickListener(view -> showInformation(context, Translations.text("about"), createAbout(context), true));
        content.addView(sources, spaced(context));
        content.addView(practiceMethod, spaced(context));
        content.addView(tour, spaced(context));
        Button symbols = LessonStyle.button(context, Translations.text(MUSIC_SYMBOLS), false);
        symbols.setOnClickListener(view -> openMusicSymbols.run());
        content.addView(symbols, spaced(context));
        content.addView(about, spaced(context));
    }

    /**
     * Open the shared, bundled attribution without a network request.
     * @param context activity context used to load the Android asset
     * @return readable credits and source links, or an error message if the asset is missing
     */
    private static TextView createMusicSources(Context context) {
        TextView credits = LessonStyle.label(context, "", 14, LessonStyle.TEXT, false);
        StringBuilder html = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("music-sources.html"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) html.append(line).append('\n');
        } catch (IOException error) {
            credits.setText(Translations.text("music_sources_could_not_be_loaded"));
            return credits;
        }
        credits.setText(Html.fromHtml(Translations.translateCredits(html.toString()), Html.FROM_HTML_MODE_LEGACY));
        credits.setLinkTextColor(LessonStyle.OVERLAY_BORDER);
        credits.setMovementMethod(LinkMovementMethod.getInstance());
        return credits;
    }

    /**
     * Render the practice theory and its research citations in a scrollable dialog.
     * @param context activity context used to resolve the localized content
     * @return styled text with clickable citation links
     */
    private static TextView createPracticeBackground(Context context) {
        TextView method = LessonStyle.label(context, "", 14, LessonStyle.TEXT, false);
        method.setText(Html.fromHtml(Translations.text("practice_background"), Html.FROM_HTML_MODE_LEGACY));
        method.setLinkTextColor(LessonStyle.OVERLAY_BORDER);
        method.setMovementMethod(LinkMovementMethod.getInstance());
        return method;
    }

    /**
     * Build About with the current year, credits and privacy notice.
     * @param context activity context
     * @return vertical panel for display inside the information dialog
     */
    private static LinearLayout createAbout(Context context) {
        int year = Calendar.getInstance().get(Calendar.YEAR);
        LinearLayout about = new LinearLayout(context);
        about.setOrientation(LinearLayout.VERTICAL);
        String version = context.getString(R.string.pianoles_version);
        String buildId = context.getString(R.string.pianoles_build_id);
        if ("unknown".equals(buildId)) buildId = Translations.text("unknown_build");
        about.addView(LessonStyle.label(context, "PianoLes v" + version + " · " + Translations.text("build_id") + " " + buildId,
                14, LessonStyle.TEXT, true));
        about.addView(LessonStyle.label(context, Translations.text("about_idea_credit"), 14, LessonStyle.TEXT, false), spaced(context));
        about.addView(LessonStyle.label(context, "© " + year + " · Alex van Niel", 14, LessonStyle.TEXT, false), spaced(context));
        about.addView(LessonStyle.label(context, Translations.text("written_with_ai_assistance"), 14, LessonStyle.TEXT, false), spaced(context));
        TextView iconCredit = LessonStyle.label(context, "", 14, LessonStyle.TEXT, false);
        iconCredit.setText(Html.fromHtml(Translations.text("license_icon_credit"), Html.FROM_HTML_MODE_LEGACY));
        iconCredit.setLinkTextColor(LessonStyle.OVERLAY_BORDER);
        iconCredit.setMovementMethod(LinkMovementMethod.getInstance());
        about.addView(iconCredit, spaced(context));
        TextView notationCredit = LessonStyle.label(context, "", 14, LessonStyle.TEXT, false);
        notationCredit.setText(Html.fromHtml(Translations.text("license_notation_credit"), Html.FROM_HTML_MODE_LEGACY));
        notationCredit.setLinkTextColor(LessonStyle.OVERLAY_BORDER);
        notationCredit.setMovementMethod(LinkMovementMethod.getInstance());
        about.addView(notationCredit, spaced(context));
        addDivider(about);
        addAboutPrivacy(about);
        return about;
    }

    /**
     * Append the localized privacy headings, paragraphs and full-policy link.
     * @param about scrollable About content
     */
    private static void addAboutPrivacy(LinearLayout about) {
        Context context = about.getContext();
        String language = Translations.locale().getLanguage();
        String path = "nl".equals(language) ? "privacy/" : language + "/privacy/";
        for (String section : Translations.text("privacy_notice").split("\n\n")) {
            String[] parts = section.split("\n", 2);
            TextView heading = LessonStyle.label(context, parts[0], 14, LessonStyle.TEXT, true);
            if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            about.addView(heading, spaced(context));
            about.addView(LessonStyle.label(context, parts[1], 14, LessonStyle.TEXT, false), spaced(context));
        }
        TextView policy = LessonStyle.label(context, "", 14, LessonStyle.TEXT, false);
        policy.setText(Html.fromHtml("<a href=\"" + PRIVACY_SITE + path + "\">"
                + Html.escapeHtml(Translations.text("privacy_policy_link")) + "</a>", Html.FROM_HTML_MODE_LEGACY));
        policy.setLinkTextColor(LessonStyle.OVERLAY_BORDER);
        policy.setMovementMethod(LinkMovementMethod.getInstance());
        about.addView(policy, spaced(context));
    }

    /**
     * Open a modal in the count-in palette with a fixed header and OK button.
     * @param context activity context owning the dialog
     * @param title localized heading
     * @param content information to scroll when it exceeds the available area
     * @param compact whether to fit the panel to its content within the available height
     * @return the displayed dialog, for callers that update its content or manage its lifecycle
     */
    static Dialog showInformation(Context context, String title, View content, boolean compact) {
        return showInformation(context, title, content, compact, Gravity.START, "OK");
    }

    /**
     * Open a scrollable PianoLes modal with a heading and a fixed dismissal action.
     * @param context activity context owning the dialog
     * @param title localized heading
     * @param content information to scroll when it exceeds the available area
     * @param compact whether to fit the panel to its content within the available height
     * @param headingGravity horizontal alignment of the heading
     * @param closeLabel localized text of the dismissal action
     * @return the displayed dialog for lifecycle management
     */
    static Dialog showInformation(Context context, String title, View content, boolean compact,
                                  int headingGravity, String closeLabel) {
        PianoLesDialog dialog = new PianoLesDialog(context, title, content, compact, headingGravity);
        dialog.addAction(closeLabel, false, null);
        dialog.show();
        return dialog;
    }

    /**
     * Group the separate visual aids and their master switch beneath the display settings.
     * @param panel settings column
     * @param preferences saved aid settings
     * @param onChange refresh hook for the lesson view
     */
    private static void addVisualAids(LinearLayout panel, NativePreferences preferences, Runnable onChange) {
        Context context = panel.getContext();
        LinearLayout card = new LinearLayout(context);
        View[] controls = new View[5];
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LessonStyle.surface(context, LessonStyle.PANEL, LessonStyle.LINE, 12));
        int horizontal = LessonStyle.dp(context, 12);
        int vertical = LessonStyle.dp(context, 10);
        card.setPadding(horizontal, vertical, horizontal, vertical);
        TextView heading = LessonStyle.label(context, Translations.text("visual_aids"), 14, LessonStyle.TEXT, true);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        card.addView(heading);
        LinearLayout masterRow = createSwitch(context, Translations.text("visual_aids_all"), false, enabled -> {
            Switch master = allVisualAidsSwitch(card);
            if (Boolean.TRUE.equals(master.getTag())) return;
            preferences.allVisualAids(enabled);
            master.setTag(true);
            for (View control : controls) ((Switch) ((LinearLayout) control).getChildAt(0)).setChecked(enabled);
            master.setTag(false);
            refreshFingering(card, preferences, fingeringAvailable(card));
            onChange.run();
        });
        masterRow.setTag(ALL_VISUAL_AIDS);
        card.addView(masterRow);
        View divider = new View(context);
        divider.setBackgroundColor(LessonStyle.LINE);
        card.addView(divider, new LinearLayout.LayoutParams(-1, LessonStyle.dp(context, 1)));

        controls[0] = visualAid(card, "count_in_before_practice", preferences.countIn(), preferences::countIn, preferences, onChange);
        View countInWithHelp = withSettingsHelp(controls[0], "count_in_before_practice", "settings_hint_count_in");
        ((LinearLayout.LayoutParams) controls[0].getLayoutParams()).weight = 1;
        controls[1] = visualAid(card, "visual_beat_pulse", preferences.visualBeatPulse(), preferences::visualBeatPulse, preferences, onChange);
        controls[2] = visualAid(card, "visual_aid_note_names", preferences.labels(), preferences::labels, preferences, onChange);
        controls[3] = visualAid(card, "visual_aid_note_highlight", preferences.noteHighlight(), preferences::noteHighlight, preferences, onChange);
        controls[4] = visualAid(card, "focus_on_practice_notes", preferences.focus(), preferences::focus, preferences, onChange);
        for (int index = 0; index < controls.length; index += 2) {
            LinearLayout row = new LinearLayout(context);
            LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, -2, 1);
            first.setMarginEnd(LessonStyle.dp(context, 6));
            row.addView(index == 0 ? countInWithHelp : controls[index], first);
            if (index + 1 < controls.length) row.addView(controls[index + 1], new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(row);
        }
        addFingeringChoices(card, preferences, onChange);
        panel.addView(card, spaced(context));
    }

    /**
     * Create one independent switch and reflect its new state in the master switch.
     * @param card parent aid settings card
     * @param label translation key for the switch
     * @param initial current visibility
     * @param save stores the new visibility
     * @param preferences saved aid settings
     * @param onChange refresh hook for the lesson view
     * @return the labelled switch row
     */
    private static View visualAid(LinearLayout card, String label, boolean initial, Consumer<Boolean> save,
                                  NativePreferences preferences, Runnable onChange) {
        return createSwitch(card.getContext(), Translations.text(label), initial, enabled -> {
            Switch master = allVisualAidsSwitch(card);
            if (Boolean.TRUE.equals(master.getTag())) return;
            save.accept(enabled);
            refreshAllVisualAids(card, preferences, fingeringAvailable(card));
            onChange.run();
        });
    }

    /** Return the master switch from its labelled row in the settings subtree. */
    private static Switch allVisualAidsSwitch(View controls) {
        LinearLayout row = controls.findViewWithTag(ALL_VISUAL_AIDS);
        return (Switch) row.getChildAt(0);
    }

    /** Return whether the current practice arrangement offers fingering. */
    private static boolean fingeringAvailable(View card) {
        return card.findViewWithTag(FINGERING_STATUS).getVisibility() == View.GONE;
    }

    /**
     * Reflect individual aid settings without applying the master switch's action.
     * @param controls subtree containing the aid card
     * @param preferences saved aid settings
     * @param fingeringAvailable whether the selected arrangement has finger markers
     */
    private static void refreshAllVisualAids(View controls, NativePreferences preferences, boolean fingeringAvailable) {
        Switch master = allVisualAidsSwitch(controls);
        boolean enabled = preferences.countIn() && preferences.labels() && preferences.noteHighlight()
                && preferences.focus() && preferences.visualBeatPulse()
                && (!fingeringAvailable || !"off".equals(preferences.fingering()));
        master.setTag(true);
        master.setChecked(enabled);
        master.setTag(false);
    }

    /**
     * Offer three visibility levels without changing input, tempo or practice mode.
     * @param panel settings column
     * @param preferences persisted assistance level
     * @param onChange refreshes the practice view
     */
    private static void addFingeringChoices(LinearLayout panel, NativePreferences preferences, Runnable onChange) {
        Context context = panel.getContext();
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(context);
        section.addView(settingsHelpHeading(context, "fingering_practice", FINGERING_HINT));
        for (int index = 0; index < FINGERING_MODES.length; index++) {
            String mode = FINGERING_MODES[index];
            Button button = LessonStyle.button(context, Translations.text("fingering_" + mode), false);
            button.setTextSize(13);
            button.setPadding(LessonStyle.dp(context, 5), 0, LessonStyle.dp(context, 5), 0);
            button.setTag("fingering_" + mode);
            float weight = 2.2f;
            if ("off".equals(mode)) weight = .65f;
            if ("all".equals(mode)) weight = 1.2f;
            button.setMinHeight(LessonStyle.dp(context, 44));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, weight);
            if (index + 1 < FINGERING_MODES.length) params.setMarginEnd(LessonStyle.dp(context, 6));
            row.addView(button, params);
            button.setOnClickListener(view -> {
                preferences.fingering(mode);
                refreshFingering(panel, preferences, true);
                onChange.run();
            });
        }
        section.addView(row, spaced(context));
        TextView hint = LessonStyle.label(context, Translations.text("fingering_unavailable"), 12,
                LessonStyle.MUTED, false);
        hint.setTag(FINGERING_STATUS);
        section.addView(hint, spaced(context));
        panel.addView(section, spaced(context));
    }

    /**
     * Add exclusive practice style choices with contextual help in the header.
     * @param panel settings column
     * @param preferences persisted practice options
     * @param onChange resets practice when the selected style changes
     */
    private static void addPracticeStyle(LinearLayout panel, NativePreferences preferences, Runnable onChange) {
        Context context = panel.getContext();
        LinearLayout row = new LinearLayout(context);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = LessonStyle.dp(context, LABEL_CONTROL_GAP_DP);
        Button guided = LessonStyle.button(context, Translations.text("guided_practice"), false);
        guided.setTag(ADAPTIVE_GUIDED);
        Button continuous = LessonStyle.button(context, Translations.text("play_at_tempo"), false);
        continuous.setTag(ADAPTIVE_CONTINUOUS);
        updateButtonPair(guided, continuous, !preferences.continuous());
        guided.setOnClickListener(view -> {
            if (!preferences.continuous()) return;
            preferences.continuous(false);
            updateButtonPair(guided, continuous, true);
            onChange.run();
        });
        continuous.setOnClickListener(view -> {
            if (preferences.continuous()) return;
            preferences.continuous(true);
            updateButtonPair(guided, continuous, false);
            onChange.run();
        });
        addStyleChoice(row, guided, true);
        addStyleChoice(row, continuous, false);
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.addView(settingsHelpHeading(context, "practice_mode", "settings_hint_practice"));
        row.setTag(TOUR_PRACTICE);
        section.addView(row, rowParams);
        panel.addView(section, spaced(context));
    }

    /**
     * Place a practice style button in one fixed-width column.
     * @param row horizontal container shared by both modes
     * @param button accessible practice style action
     * @param first whether to add a margin between the two choices
     */
    private static void addStyleChoice(LinearLayout row, Button button, boolean first) {
        Context context = row.getContext();
        button.setTextSize(13);
        button.setPadding(LessonStyle.dp(context, 5), 0, LessonStyle.dp(context, 5), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LessonStyle.dp(context, 48), 1);
        if (first) params.setMarginEnd(LessonStyle.dp(context, 6));
        row.addView(button, params);
    }

    /**
     * Place contextual help beside a heading or standalone control.
     * @param content heading or control to display before the question mark
     * @param titleKey translation key of the related setting
     * @param messageKey explanation key for that setting
     * @return row with a circular question mark immediately after the content
     */
    static LinearLayout withSettingsHelp(View content, String titleKey, String messageKey) {
        Context context = content.getContext();
        String title = Translations.text(titleKey);
        String label = Translations.text("settings_help_label", title);
        LinearLayout section = new LinearLayout(context);
        section.setGravity(Gravity.CENTER_VERTICAL);
        section.setMinimumHeight(LessonStyle.dp(context, SETTINGS_HELP_BUTTON_DP));
        section.addView(content, new LinearLayout.LayoutParams(-2, -2));
        ImageButton button = LessonStyle.transportButton(context, R.drawable.native_icon_question, label);
        button.setTag(messageKey);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x207f65ba),
                LessonStyle.surface(context, 0xff42435b, 0, SETTINGS_HELP_BUTTON_DP / 2), null));
        button.setImageTintList(ColorStateList.valueOf(0xffe0ccff));
        button.setAlpha(.75f);
        int size = LessonStyle.dp(context, SETTINGS_HELP_BUTTON_DP);
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(size, size);
        placement.setMarginStart(LessonStyle.dp(context, LABEL_CONTROL_GAP_DP));
        section.addView(button, placement);
        button.setOnClickListener(view -> {
            TextView body = LessonStyle.label(context, Translations.text(messageKey), 14, LessonStyle.TEXT, false);
            body.setLineSpacing(LessonStyle.dp(context, 3), 1);
            PianoLesDialog dialog = new PianoLesDialog(context, title, body, true, Gravity.START);
            int width = context.getResources().getConfiguration().screenWidthDp;
            if (width > 56) dialog.setResponsiveWidth(width - SETTINGS_HELP_EXTRA_MARGIN_DP, SETTINGS_HELP_MAX_WIDTH_DP);
            dialog.addAction(Translations.text("close"), false, null);
            dialog.show();
        });
        return section;
    }

    /**
     * Build a settings caption with its own adjacent help action.
     * @param context context for the caption style
     * @param titleKey localized caption key
     * @param messageKey localized help message key
     * @return caption and help button in the same row
     */
    static LinearLayout settingsHelpHeading(Context context, String titleKey, String messageKey) {
        TextView heading = LessonStyle.label(context, Translations.text(titleKey), 12.8f, LessonStyle.MUTED, true);
        return withSettingsHelp(heading, titleKey, messageKey);
    }

    /** Arrange the three input buttons in one row or put MIDI below the other two. */
    private static final class PracticeInputRow extends LinearLayout {
        private static final int MIDI_WRAP_WIDTH_DP = 320;
        private static final int GAP_DP = 6;
        private final LinearLayout firstRow;

        /**
         * Create the input group with a shared row for microphone and screen input.
         * @param context lesson context
         */
        PracticeInputRow(Context context) {
            super(context);
            firstRow = new LinearLayout(context);
        }

        /**
         * Attach the input buttons in reading and accessibility order.
         * @param microphone microphone input button
         * @param screen screen input button
         * @param midi USB MIDI input button
         */
        void addButtons(Button microphone, Button screen, Button midi) {
            LayoutParams microphoneParams = new LayoutParams(0, -1, 1f);
            microphoneParams.setMarginEnd(LessonStyle.dp(getContext(), GAP_DP));
            firstRow.addView(microphone, microphoneParams);
            firstRow.addView(screen, new LayoutParams(0, -1, 1.4f));
            addView(firstRow, new LayoutParams(0, -2, 2.4f));
            addView(midi, new LayoutParams(0, -2, .7f));
        }

        /**
         * Match the web breakpoint using the available control width in dp.
         * @param widthSpec parent width constraint
         * @param heightSpec parent height constraint
         */
        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            boolean wrapMidi = MeasureSpec.getSize(widthSpec) < LessonStyle.dp(getContext(), MIDI_WRAP_WIDTH_DP);
            int gap = LessonStyle.dp(getContext(), GAP_DP);
            setOrientation(wrapMidi ? VERTICAL : HORIZONTAL);
            LayoutParams firstParams = (LayoutParams) firstRow.getLayoutParams();
            LayoutParams midiParams = (LayoutParams) getChildAt(1).getLayoutParams();
            firstParams.width = wrapMidi ? -1 : 0;
            firstParams.weight = wrapMidi ? 0f : 2.4f;
            firstParams.setMarginEnd(wrapMidi ? 0 : gap);
            midiParams.width = wrapMidi ? -1 : 0;
            midiParams.weight = wrapMidi ? 0f : .7f;
            midiParams.topMargin = wrapMidi ? gap : 0;
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Keep paired controls equal in width and stack them in a narrow sidebar. */
    private static final class InputRow extends LinearLayout {
        /**
         * Create a row whose children can also use full-width stacked layout.
         * @param context activity context
         */
        InputRow(Context context) { super(context); }

        /**
         * Switch layouts before measuring children, matching the web grid threshold.
         * @param widthSpec parent width constraint
         * @param heightSpec parent height constraint
         */
        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            boolean stack = MeasureSpec.getSize(widthSpec) < LessonStyle.dp(getContext(), 276);
            int orientation = stack ? VERTICAL : HORIZONTAL;
            if (getOrientation() != orientation) {
                setOrientation(orientation);
                for (int i = 0; i < getChildCount(); i++) {
                    LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
                    params.width = stack ? -1 : 0;
                    params.weight = stack ? 0 : 1;
                    params.setMarginEnd(!stack && i == 0 ? LessonStyle.dp(getContext(), 6) : 0);
                    params.topMargin = stack && i > 0 ? LessonStyle.dp(getContext(), 6) : 0;
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /**
     * Create the app language picker with an explicit system-language choice.
     * @param activity lesson host recreated when a different language is selected
     * @return labeled language control
     */
    private static LinearLayout createLanguageField(Activity activity) {
        List<String> choices = new ArrayList<>();
        choices.add("system");
        choices.addAll(Translations.SUPPORTED_LANGUAGES);
        String[] labels = new String[choices.size()];
        labels[0] = Translations.text("system_language");
        for (int index = 1; index < choices.size(); index++) {
            labels[index] = Translations.text("language_" + choices.get(index));
        }
        String title = Translations.text("language");
        int initial = Math.max(0, choices.indexOf(AppLanguage.preference(activity)));
        Button picker = LessonStyle.button(activity, labels[initial], false);
        picker.setOnClickListener(view -> {
            int current = choices.indexOf(AppLanguage.preference(activity));
            PianoLesDialog.showChoices(activity, title, labels, Math.max(0, current), index -> {
                picker.setText(labels[index]);
                AppLanguage.select(activity, choices.get(index));
            });
        });
        return field(activity, title, picker);
    }

    /**
     * Wrap a picker in the same label/control stack as the web settings.
     * @param context activity context
     * @param title field label
     * @param picker native button that opens the picker
     * @return labeled field
     */
    static LinearLayout field(Context context, String title, Button picker) {
        return field(context, title, picker, LessonStyle.label(context, title, 12.8f, LessonStyle.MUTED, true));
    }

    /**
     * Wrap a picker beneath its prepared heading while preserving its accessible value.
     * @param context activity context
     * @param title plain caption for assistive technology
     * @param picker the selection control
     * @param heading prepared caption, optionally with contextual help
     * @return labeled field
     */
    private static LinearLayout field(Context context, String title, Button picker, View heading) {
        LinearLayout field = new LinearLayout(context);
        field.setOrientation(LinearLayout.VERTICAL);
        field.addView(heading);
        picker.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            /**
             * Announce the field and the current value, including after a selection changes.
             * @param host picker view represented by the node
             * @param info accessibility node returned to the screen reader
             */
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setContentDescription(title + ": " + picker.getText());
            }
        });
        picker.setSingleLine(true);
        picker.setEllipsize(android.text.TextUtils.TruncateAt.END);
        picker.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        picker.setMinimumHeight(LessonStyle.dp(context, 43));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, LessonStyle.dp(context, 43));
        params.topMargin = LessonStyle.dp(context, 5);
        field.addView(picker, params);
        return field;
    }

    /**
     * Create vertical spacing for optional panel information.
     * @param context activity context for resolving density
     * @return full-width parameters with an upper gap
     */
    private static LinearLayout.LayoutParams spaced(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = LessonStyle.dp(context, 12);
        return params;
    }

    /**
     * Add a full-width, one-dp divider above the next group of settings.
     * @param content settings column to receive the divider
     */
    private static void addDivider(LinearLayout content) {
        Context context = content.getContext();
        View divider = new View(context);
        LinearLayout.LayoutParams params = spaced(context);
        params.height = LessonStyle.dp(context, 1);
        divider.setBackgroundColor(LessonStyle.OVERLAY_BORDER);
        content.addView(divider, params);
    }

    /**
     * Synchronize the input buttons’ visual and accessibility selection.
     * @param preferences local settings store
     * @param microphone microphone input button
     * @param screen screen-key input button
     * @param midi USB MIDI input button
     */
    private static void updateInputButtons(NativePreferences preferences, Button microphone, Button screen, Button midi) {
        updateInputButton(microphone, preferences.microphone());
        updateInputButton(screen, "screen".equals(preferences.input()));
        updateInputButton(midi, preferences.midi());
    }

    /** Reflect one input button's selection in its appearance and accessibility state. */
    private static void updateInputButton(Button button, boolean selected) {
        button.setSelected(selected);
        LessonStyle.setButtonState(button, false, selected);
    }

    /**
     * Reflect which of two mutually exclusive options is selected.
     * @param first first option
     * @param second second option
     * @param firstSelected whether the first option is active
     */
    private static void updateButtonPair(Button first, Button second, boolean firstSelected) {
        first.setSelected(firstSelected);
        second.setSelected(!firstSelected);
        LessonStyle.setButtonState(first, false, firstSelected);
        LessonStyle.setButtonState(second, false, !firstSelected);
    }

    /**
     * Create a labeled switch that can be placed alone or beside another option.
     * @param context context for the control and its label
     * @param label localized description
     * @param initial current value
     * @param change handler updating the stored option
     * @return clickable switch row with a wrapping label
     */
    static LinearLayout createSwitch(Context context, String label, boolean initial, Consumer<Boolean> change) {
        Switch control = new Switch(context);
        control.setContentDescription(label);
        control.setThumbTintList(ColorStateList.valueOf(LessonStyle.TEXT));
        control.setTrackTintList(new ColorStateList(
                new int[][] {new int[] {android.R.attr.state_checked}, new int[0]},
                new int[] {LessonStyle.PRIMARY, LessonStyle.LINE}));
        control.setChecked(initial);
        control.setOnCheckedChangeListener((button, checked) -> change.accept(checked));
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(LessonStyle.dp(context, 48));
        row.addView(control);
        TextView text = LessonStyle.label(context, label, 13, LessonStyle.TEXT, false);
        text.setPadding(LessonStyle.dp(context, 9), 0, 0, 0);
        row.addView(text);
        row.setOnClickListener(view -> control.toggle());
        // The entire row is touchable. Expose one named, checkable node through the switch.
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return row;
    }

    /**
     * Add a channel label above a row with its slider and mute button.
     * @param panel parent layout
     * @param label localized channel label
     * @param channel mixer channel associated with the row
     * @param preferences local settings store
     * @param onChange refresh hook
     */
    private static void addVolume(LinearLayout panel, String label, NativePreferences.Channel channel,
                                  NativePreferences preferences, Runnable onChange) {
        Context context = panel.getContext();
        LinearLayout volumeRow = new LinearLayout(context);
        volumeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = LessonStyle.label(context, volumeLabel(label, preferences.volume(channel)), 12.8f, LessonStyle.MUTED, true);
        if (channel == NativePreferences.Channel.BACKING) panel.addView(withSettingsHelp(title, "settings_volume", "settings_hint_volume"));
        else panel.addView(title);
        Button mute = LessonStyle.button(context, "", false);
        String muteLabel = Translations.text(channel.muteLabel);
        mute.setContentDescription(muteLabel);
        mute.setTooltipText(muteLabel);
        mute.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            /**
             * Expose the mute toggle's current state alongside its stable action name.
             * @param host mute button represented by the node
             * @param info accessibility node returned to the screen reader
             */
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                setAccessibilityChecked(info, host.isSelected());
                info.setSelected(false);
            }
        });
        SeekBar slider = new SeekBar(context);
        slider.setContentDescription(label);
        slider.setMax(100);
        ColorStateList sliderColors = new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{0xff858589, LessonStyle.PRIMARY});
        slider.setProgressTintList(sliderColors);
        slider.setThumbTintList(sliderColors);
        boolean initiallyMuted = preferences.muted(channel);
        slider.setEnabled(!initiallyMuted);
        updateMute(mute, initiallyMuted);
        mute.setOnClickListener(view -> {
            boolean muted = !preferences.muted(channel);
            preferences.muted(channel, muted);
            slider.setEnabled(!muted);
            updateMute(mute, muted);
            onChange.run();
        });
        slider.setProgress(preferences.volume(channel));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            /** Persist user drags and update the visible percentage. */
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                title.setText(volumeLabel(label, progress));
                preferences.volume(channel, progress);
                onChange.run();
            }

            /** No additional work is needed when dragging begins. */
            @Override public void onStartTrackingTouch(SeekBar bar) {}

            /** The current value was already persisted during the drag. */
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(0, -2, 1);
        sliderParams.setMarginEnd(LessonStyle.dp(context, 8));
        volumeRow.addView(slider, sliderParams);
        volumeRow.addView(mute, new LinearLayout.LayoutParams(LessonStyle.dp(context, 48), -2));
        panel.addView(volumeRow);
    }

    /**
     * Display the normal or muted speaker icon and expose its selected state.
     * @param button channel mute button
     * @param muted whether the channel volume is currently muted
     */
    private static void updateMute(Button button, boolean muted) {
        button.setSelected(muted);
        LessonStyle.setButtonState(button, false, muted);
        LessonStyle.icon(button, muted ? R.drawable.native_icon_volume_xmark : R.drawable.native_icon_volume_high,
                muted ? 0xffff7777 : Color.WHITE);
    }

    /**
     * Format the channel volume using the selected app language.
     * @param label localized channel name
     * @param percent volume on the slider's 0–100 scale
     * @return localized channel label with its percentage
     */
    private static String volumeLabel(String label, int percent) {
        String value = NumberFormat.getPercentInstance(Translations.locale()).format(percent / 100.0);
        return Translations.text("settings_volume_value", label, value);
    }

    /**
     * Publish a binary mute state using the checked-state API available on this device.
     * @param info node exposed to accessibility services
     * @param checked whether the audio channel is muted
     */
    @SuppressWarnings("deprecation")
    private static void setAccessibilityChecked(AccessibilityNodeInfo info, boolean checked) {
        if (Build.VERSION.SDK_INT >= 36) {
            info.setChecked(checked ? AccessibilityNodeInfo.CHECKED_STATE_TRUE : AccessibilityNodeInfo.CHECKED_STATE_FALSE);
        } else {
            info.setChecked(checked);
        }
    }

}
