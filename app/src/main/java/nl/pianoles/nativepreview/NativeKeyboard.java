package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import nl.pianoles.MicrophoneBridge;

import java.util.function.IntConsumer;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** Render a native lesson canvas and associate each touch with its own piano voice. */
// Constructed in Java with its required lesson state or callbacks.
@android.annotation.SuppressLint("ViewConstructor")
final class NativeKeyboard extends View {
    private static final int[] WHITE_PITCHES = {0, 2, 4, 5, 7, 9, 11};
    private static final int MINIMUM_WHITE_KEYS = 10;
    private static final int MAXIMUM_WHITE_KEY_WIDTH_DP = 32;
    private static final int MAXIMUM_FOCUSED_WHITE_KEY_WIDTH_DP = 56;
    private static final int SOLO_CONTEXT_KEYS = 2;
    private static final int SOLO_OUTER_CONTEXT_KEYS = 1;
    private static final int MINIMUM_SPLIT_SOLO_WIDTH_DP = 560;
    private static final int PIANO_LOW = 21; // A0
    private static final int PIANO_HIGH = 108; // C8
    private static final int PIANO_WHITE_KEYS = 52;
    private static final int MAXIMUM_KEYBOARD_WIDTH_DP = PIANO_WHITE_KEYS * MAXIMUM_WHITE_KEY_WIDTH_DP;
    private static final int[] WHITE_INDEX = {0, 1, 1, 2, 2, 3, 4, 4, 5, 5, 6, 6};
    private static final String[] NAMES = {"C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"};
    private static final long MINIMUM_HOLD_MS = 45;
    private static final double COUNT_IN_SECONDS = 3;
    private static final double CHORD_WINDOW_SECONDS = 0.03;

    private final List<PlaybackVoice> voices = new ArrayList<>();
    private final NativePreferences preferences;
    private final NativePracticeHistory history;
    private Map<String, Object> historyLesson;
    private final NativeMicrophoneInput microphone;
    private final NativeMidiInput midiInput;
    private NativeRecording recording;
    private NativeScoreLibrary.Score score;
    private Set<ScoreNote> guides = Collections.emptySet();
    private List<ScoreNote> playbackNotes;
    private List<ScoreNote> notes;
    private PracticeTimeline timeline;
    private int fullLow;
    private int fullHigh;
    private int practiceLow;
    private int practiceHigh;
    private int low;
    private int keyCount;
    private int whiteKeys;
    private final PreviewAudio audio;
    private final NativeMetronome metronome = new NativeMetronome();
    private NativeVisualBeatPulse visualBeat;
    private final NativeFingering fingering = new NativeFingering();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final NativeNoteStyle noteStyle;
    private final NativeSheetRenderer sheetRenderer;
    private NativeSheetMusic.Layout sheet;
    private boolean sheetKeyboard;
    private boolean readingCheck;
    private boolean hideKeyLabels;
    private double sheetOrigin;
    private final Rect labelBounds = new Rect();
    private final SparseArray<Press> presses = new SparseArray<>();
    private boolean hovering;
    private float hoverX;
    private float hoverY;
    private boolean running;
    private boolean microphoneActive;
    private boolean practice = true;
    private boolean excerpt;
    private PracticeMode mode;
    private long lastFrame;
    private double countInLeft;
    private double practiceLeadStart = -PracticeTimeline.LEAD_SECONDS;
    private int playbackIndex;
    private NativeSheetMusic.Layout metronomeLayout;
    private ScoreAudioTrack scoreAudio;
    private boolean useFallback;
    private double lastAudiblePosition = Double.NEGATIVE_INFINITY;
    private boolean recordingStarted;
    private String errorMessage;
    private IntConsumer progressListener;
    private FeedbackListener feedbackListener;
    private int displayedProgress = -1;
    private int speedIndex;
    private int practiceMaximum;
    private int performanceMaximum;
    /** Delivers the finished at-tempo result and its persisted history identity. */
    interface PerformanceResultListener {
        /**
         * Handle the completed report.
         * @param attempt scored continuous run
         * @param microphone whether microphone input estimated attacks
         * @param attemptId saved run identifier, or null when unavailable
         */
        void accept(PerformanceAttempt attempt, boolean microphone, String attemptId);
    }

    private BiConsumer<PracticeTimeline, String> resultListener;
    private PerformanceResultListener performanceResultListener;
    private Consumer<String> pauseResultListener;
    private PerformanceAttempt performance;
    private boolean continuous;
    private String selectedInput;
    private boolean midiConnecting;
    private boolean practiceStarted;
    private boolean repeating;
    private int completedRounds;
    private int previousRoundPoints;
    private int previousRoundMaximum;
    private Runnable roundListener;

    /**
     * Create the piano surface for the bundled, ordered melody.
     * @param context activity context
     * @param score initial piece with both tracks
     * @param preferences persisted playback and input settings
     * @param bridge Android permission and capture lifecycle
     */
    NativeKeyboard(Context context, NativeScoreLibrary.Score score, NativePreferences preferences, MicrophoneBridge bridge) {
        super(context);
        this.preferences = preferences;
        history = new NativePracticeHistory(context, this::historySnapshot);
        microphone = new NativeMicrophoneInput(bridge);
        midiInput = new NativeMidiInput(context);
        audio = new PreviewAudio(context);
        noteStyle = new NativeNoteStyle(context);
        sheetRenderer = new NativeSheetRenderer(context);
        setScore(score);
        setContentDescription(Translations.text("falling_notes_and_piano_keys"));
    }

    /** Receive localized status as the native transport state changes. */
    interface FeedbackListener {
        /**
         * Update the web-style lesson feedback and transport labels.
         * @param note pitch or listening summary
         * @param message current lesson status
         * @param listen label for the listening button
         * @param play label for the practice button
         * @param count written-note progress count
         * @param error whether the status describes an error that should be announced
         */
        void update(String note, String message, String listen, String play, String count, boolean error);
    }

    /**
     * Connect the lesson surface to its status panel.
     * @param listener activity control observer
     */
    void setFeedbackListener(FeedbackListener listener) {
        feedbackListener = listener;
        reportFeedback();
    }

    /** Report the current note, active mode and meaningful transport actions. */
    private void reportFeedback() {
        if (feedbackListener == null) return;
        boolean complete = timeline.position() >= timeline.end();
        boolean started = practice ? practiceStarted : timeline.position() > 0;
        String listen = Translations.text("listen");
        String play = Translations.text("start_practice");
        String message = Translations.text("ready_to_practise");
        boolean hidePitchHints = readingCheck || !preferences.labels();
        String note = hidePitchHints && !complete ? "" : targetLabel();
        int completed = timeline.completedNotes();
        if (practice) {
            if (continuous) play = Translations.text("play_in_time");
            if (complete) {
                play = Translations.text("play_again");
                message = continuous ? Translations.text("attempt_complete") : Translations.text("all_notes_played");
            } else if (running) {
                play = Translations.text("pause");
                if (midiConnecting) {
                    message = Translations.text("midi_connecting");
                } else if (microphoneActive && "waiting".equals(microphone.status())) {
                    message = Translations.text("allow_microphone_access_to_start");
                } else if (countInLeft > 0) {
                    int remaining = countInRemaining();
                    message = Translations.text("count_in_progress", remaining);
                } else if (continuous) {
                    message = Translations.text("play_in_time");
                } else if (timeline.target() != null && timeline.position() >= timeline.target().onset()) {
                    message = hidePitchHints ? Translations.text("play_the_indicated_note_or_chord") : Translations.text("play_target", note);
                } else {
                    message = sheet == null ? Translations.text("follow_the_falling_notes") : Translations.text("follow_the_sheet_music");
                }
            } else if (started) {
                play = Translations.text("resume_practice");
                message = Translations.text("paused");
            }
        } else {
            note = complete ? Translations.text("piece_complete") : Translations.text("full_performance");
            completed = recording == null ? playbackIndex : timeline.listeningCount();
            if (complete) message = Translations.text("finished_listening");
            else if (running) {
                listen = Translations.text("pause_listening");
                message = Translations.text("listening");
            } else if (started) {
                listen = Translations.text("resume_listening");
                message = Translations.text("listening_paused");
            }
        }
        if (errorMessage != null) message = errorMessage;
        feedbackListener.update(note, message, listen, play, completed + " / " + notes.size(), errorMessage != null);
    }

    /** Return the pitch label for the current chord. */
    private String targetLabel() {
        Set<Integer> pitches = timeline.targetPitches();
        if (pitches.isEmpty()) return Translations.text("piece_complete");
        StringBuilder label = new StringBuilder();
        for (int pitch : pitches) {
            if (label.length() > 0) label.append(" + ");
            label.append(NAMES[pitch % 12]).append(pitch / 12 - 1);
        }
        return label.toString();
    }

    /**
     * Return the visible count-in number when practice is running and input is ready.
     * @return remaining whole seconds, or zero when the overlay should be hidden
     */
    int countInRemaining() {
        if (!running || !practice || countInLeft <= 0) return 0;
        if (midiConnecting || (microphoneActive && "waiting".equals(microphone.status()))) return 0;
        return (int) Math.ceil(countInLeft);
    }

    /**
     * Behave like the web transport's combined start, pause and resume actions.
     * @param guided whether the user selected the guided practice button
     */
    void toggle(boolean guided) {
        if (!running || practice != guided) {
            start(guided);
            return;
        }
        pause();
        if (!guided || pauseResultListener == null) return;
        if (performance != null) {
            pauseResultListener.accept(performance.report(preferences.microphone(), timeline.position()));
        } else {
            pauseResultListener.accept(timeline.timingReport(preferences.microphone()));
        }
    }

    /**
     * Attach the progress view to changes in score position.
     * @param listener consumer of progress from zero to one hundred
     */
    void setProgressListener(IntConsumer listener) {
        progressListener = listener;
        displayedProgress = -1;
        reportProgress();
    }

    /** Notify the controls only when the rounded progress percentage changes. */
    private void reportProgress() {
        if (progressListener == null) return;
        int percent = (int) Math.round(100 * Math.max(0, timeline.position()) / timeline.end());
        if (displayedProgress == percent) return;
        displayedProgress = percent;
        progressListener.accept(percent);
    }

    /**
     * Replace the loaded piece and rewind to its practice lead-in.
     * @param next selected score and its independent tracks
     */
    void setScore(NativeScoreLibrary.Score next) {
        replaceScore(next, null);
    }

    /**
     * Replace the lesson with transcribed notes and original audio playback.
     * @param imported extracted monophonic arrangement
     * @param original original recording player owned by this view
     */
    void setRecording(NativeScoreLibrary.Score imported, NativeRecording original) {
        replaceScore(imported, original);
    }

    /**
     * Install a full lesson and resolve its mode before configuring the timeline.
     * An unsupported mode falls back for this lesson while the saved choice remains available.
     * @param next score containing the tracks for the lesson
     * @param original original audio for an import, or null for a catalog score
     */
    private void replaceScore(NativeScoreLibrary.Score next, NativeRecording original) {
        readingCheck = false;
        hideKeyLabels = false;
        closeRecording();
        score = next;
        recording = original;
        excerpt = false;
        repeating = false;
        mode = PracticeMode.ONE_HAND;
        if (recording == null) mode = preferences.mode().forScore(!score.twoHands.isEmpty());
        reset(true);
    }

    /** Release a previously imported audio document before replacing the score. */
    private void closeRecording() {
        if (recording == null) return;
        recording.close();
        recording = null;
        recordingStarted = false;
    }

    /** Refresh labels and geometry after changing settings while paused. */
    void refreshSettings() {
        if (speedIndex != preferences.speedIndex() || continuous != preferences.continuous()
                || !preferences.input().equals(selectedInput)) {
            reset(practice);
            return;
        }
        updateRange();
        invalidate();
    }

    /**
     * Subscribe to a completed guided attempt.
     * @param listener receives the completed timeline and its timing analysis
     */
    void setResultListener(BiConsumer<PracticeTimeline, String> listener) {
        resultListener = listener;
    }

    /**
     * Subscribe to the analysis of a completed continuous attempt.
     * @param listener receives the completed attempt and whether a microphone was used
     */
    void setPerformanceResultListener(PerformanceResultListener listener) {
        performanceResultListener = listener;
    }

    /**
     * Subscribe to interim reports from an explicit practice pause.
     * @param listener receives the localized summary of the played portion
     */
    void setPauseResultListener(Consumer<String> listener) {
        pauseResultListener = listener;
    }

    /**
     * Repeat the loaded lesson until the learner pauses. Loading another score turns this off.
     * @param enabled whether to start again automatically at the end
     */
    void setRepeating(boolean enabled) {
        repeating = enabled;
    }

    /**
     * Subscribe to changes in the number of finished rounds, including a return to zero.
     * @param listener called on the UI thread after the current frame
     */
    void setRoundListener(Runnable listener) {
        roundListener = listener;
    }

    /** Return how many practice rounds were finished since the lesson was last reset. */
    int completedRounds() { return completedRounds; }

    /** Return the points earned in the previous practice round. */
    int previousRoundPoints() { return previousRoundPoints; }

    /** Return the points that were available in the previous practice round. */
    int previousRoundMaximum() { return previousRoundMaximum; }

    /** Return the possible points for the selected arrangement and practice style. */
    int practiceMaximum() { return continuous ? performanceMaximum : practiceMaximum; }

    /**
     * Load a phrase with its own target track, preserving the whole-score mode.
     * @param phraseScore prepared excerpt for the selected hand step
     */
    void setPhrase(NativeScoreLibrary.Score phraseScore) {
        score = phraseScore;
        excerpt = true;
        repeating = false;
        reset(true);
    }

    /**
     * Rewind guided practice using the requested note arrangement.
     * @param selected practice mode supported by the current score
     */
    void setPracticeMode(PracticeMode selected) {
        preferences.mode(selected);
        if (mode == selected) return;
        mode = selected;
        reset(true);
    }

    /** Return the currently selected practice arrangement. */
    PracticeMode practiceMode() {
        return mode;
    }

    /**
     * Report whether the current arrangement has a distinct accompaniment track.
     * @return true when the performed track contains notes outside the guide
     */
    boolean hasBackingNotes() {
        return playbackNotes.size() > guides.size();
    }

    /**
     * Start a mode, rewinding when switching between listening and practice.
     * @param guided whether the score waits for correct touches
     */
    void start(boolean guided) {
        if (running && practice == guided) return;
        if (practice != guided || timeline.position() >= timeline.end()) {
            reset(guided);
        }
        midiInput.stopWatchingForReconnect();
        errorMessage = null;
        microphoneActive = guided && preferences.microphone();
        if (microphoneActive) microphone.start();
        lastFrame = SystemClock.uptimeMillis();
        useFallback = false;
        running = true;
        if (guided && preferences.midi()) {
            midiConnecting = true;
            midiInput.open(this::onMidiNote, this::onMidiReady, this::onMidiFailure);
        } else if (guided) {
            preparePracticeAttempt(preferences.countIn());
        }
        invalidate();
    }

    /**
     * Initialize the score and lead-in once input is ready for a new attempt.
     * @param countIn whether to count down before the lead-in
     */
    private void preparePracticeAttempt(boolean countIn) {
        if (practiceStarted) return;
        practiceStarted = true;
        if (!continuous) metronome.alignGuidedTargets(notes);
        countInLeft = 0;
        boolean beatCueEnabled = preferences.visualBeatPulse() || !preferences.muted(NativePreferences.Channel.METRONOME);
        if (countIn) {
            countInLeft = COUNT_IN_SECONDS;
            if (beatCueEnabled) {
                countInLeft = metronome.pulseCountIn(COUNT_IN_SECONDS, timeline.position(), preferences.speed());
            }
        }
        practiceLeadStart = -PracticeTimeline.LEAD_SECONDS;
        if (countInLeft == 0) {
            if (beatCueEnabled) practiceLeadStart = metronome.leadInStart(PracticeTimeline.LEAD_SECONDS);
            timeline.startPracticeClock(practiceLeadStart);
        }
        if (continuous) performance = new PerformanceAttempt(notes, preferences.speed(), score.onTimeSeconds);
    }

    /** Begin advancing the practice clock after the USB MIDI port opens. */
    private void onMidiReady() {
        preparePracticeAttempt(preferences.countIn());
        midiConnecting = false;
        lastFrame = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Handle a live MIDI key change without playing a synthesized voice. */
    private void onMidiNote(int channel, int pitch, boolean pressed) {
        int key = -1 - (channel * 128 + pitch);
        release(key);
        if (pressed && running && practice && !midiConnecting && countInLeft == 0) {
            registerPress(key, pitch, true);
        }
        invalidate();
    }

    /**
     * Show the MIDI error in the lesson and watch for a new input after a disconnect.
     * @param key localized MIDI status key
     */
    private void onMidiFailure(String key) {
        fail(Translations.text(key));
        if ("midi_disconnected".equals(key)) midiInput.watchForReconnect(this::onMidiReconnected);
    }

    /** Remove the MIDI error while leaving the interrupted attempt paused. */
    private void onMidiReconnected() {
        errorMessage = null;
        invalidate();
    }

    /** Pause the clock and release any scheduled or held voices. */
    void pause() {
        history.pause();
        running = false;
        if (scoreAudio != null) {
            lastAudiblePosition = scoreAudio.position();
            scoreAudio.close();
        }
        scoreAudio = null;
        midiConnecting = false;
        midiInput.close();
        if (microphoneActive) microphone.stop();
        microphoneActive = false;
        if (recordingStarted) recording.pause();
        recordingStarted = false;
        releaseAll();
        if (timeline != null) timeline.heldOnsets.clear();
        if (performance != null) performance.heldOnsets.clear();
        stopPlaybackVoices();
        invalidate();
    }

    /** Return the selected practice track independently of the current transport state. */
    private List<ScoreNote> practiceTrack() {
        if (excerpt) return score.targets;
        if (mode == PracticeMode.TWO_HANDS) return score.twoHands;
        if (mode == PracticeMode.ALL_NOTES) return score.listening;
        return score.targets;
    }

    /** Report whether the chosen arrangement offers any authored fingering markers. */
    boolean hasFingering() {
        if (!excerpt && mode == PracticeMode.ALL_NOTES) return false;
        for (ScoreNote note : practiceTrack()) {
            if (NativeFingering.visible("all", note.finger()) > 0) return true;
        }
        return false;
    }

    /**
     * Rewind the score and discard all current audio.
     * @param guided whether to reset to the practice lead-in
     */
    void reset(boolean guided) {
        midiInput.stopWatchingForReconnect();
        history.finish(false);
        pause();
        errorMessage = null;
        practice = guided;
        continuous = preferences.continuous();
        selectedInput = preferences.input();
        practiceStarted = false;
        if (completedRounds > 0 && roundListener != null) post(roundListener);
        completedRounds = 0;
        metronome.load(metronomeLayout);
        lastAudiblePosition = Double.NEGATIVE_INFINITY;
        performance = null;
        countInLeft = 0;
        practiceLeadStart = -PracticeTimeline.LEAD_SECONDS;
        speedIndex = preferences.speedIndex();
        notes = guided ? practiceTrack() : score.listening;
        double duration = score.seconds;
        double chordWindow = 0;
        if (guided && !excerpt && mode == PracticeMode.ALL_NOTES) chordWindow = CHORD_WINDOW_SECONDS;
        playbackNotes = score.listening;
        List<ScoreNote> guideTargets = notes;
        if (!guided) {
            guideTargets = score.targets;
            if (!excerpt && mode == PracticeMode.TWO_HANDS && !score.twoHands.isEmpty()) guideTargets = score.twoHands;
        }
        if (mode == PracticeMode.ALL_NOTES && !excerpt) guideTargets = playbackNotes;
        guides = Accompaniment.guide(playbackNotes, guideTargets);
        timeline = new PracticeTimeline(notes, duration, chordWindow, score.onTimeSeconds);
        if (guided) {
            practiceMaximum = timeline.possiblePoints();
            // Guided full-score chords can group nearby repetitions. At tempo,
            // only identical pitches at the same onset count as one target.
            performanceMaximum = new PerformanceAttempt(notes, preferences.speed(), score.onTimeSeconds).maximum();
        }
        timeline.reset(guided);
        int minimum = 127;
        int maximum = 0;
        for (ScoreNote note : notes) {
            minimum = Math.min(minimum, note.midi());
            maximum = Math.max(maximum, note.midi());
        }
        // Include the adjacent white key if an edge pitch is black.
        practiceLow = isBlack(minimum) ? minimum - 1 : minimum;
        practiceHigh = isBlack(maximum) ? maximum + 1 : maximum;
        if (guided && (excerpt || mode != PracticeMode.ALL_NOTES) && recording == null) {
            for (ScoreNote note : playbackNotes) {
                minimum = Math.min(minimum, note.midi());
                maximum = Math.max(maximum, note.midi());
            }
        }
        fullLow = minimum / 12 * 12;
        fullHigh = Math.max(fullLow + 24, (maximum / 12 + 1) * 12) - 1;
        // Only actual notes may extend the keyboard beyond a standard piano.
        fullLow = Math.max(fullLow, Math.min(PIANO_LOW, isBlack(minimum) ? minimum - 1 : minimum));
        fullHigh = Math.min(fullHigh, Math.max(PIANO_HIGH, isBlack(maximum) ? maximum + 1 : maximum));
        updateRange();
        playbackIndex = 0;
        reportProgress();
        invalidate();
    }

    /**
     * Provide the selected lesson identity and score measure boundaries.
     * @param lesson metadata for the next attempt
     */
    void setHistoryLesson(Map<String, Object> lesson) {
        historyLesson = lesson;
    }

    /**
     * Capture current score and timing for app-private history.
     * @param completed whether the attempted exercise reached its end
     * @return score and timing for the played portion
     */
    private Map<String, Object> historySnapshot(boolean completed) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (performance != null) {
            double position = completed ? Double.POSITIVE_INFINITY : timeline.position();
            result.put("points", performance.points());
            result.put("maximum", performance.maximum());
            result.put("timing", performance.timingSnapshot(position));
        } else {
            result.put("points", timeline.points());
            result.put("maximum", timeline.possiblePoints());
            result.put("timing", timeline.timingSnapshot());
        }
        return result;
    }

    /** Release resources after the native screen has been closed. */
    void close() {
        midiInput.stopWatchingForReconnect();
        history.finish(false);
        pause();
        closeRecording();
        audio.close();
    }

    /**
     * Attach the companion dial so it can observe the lesson clock without audio.
     * @param pulse view next to the lesson feedback
     */
    void setVisualBeatPulse(NativeVisualBeatPulse pulse) {
        visualBeat = pulse;
    }

    /**
     * Use the same countdown and score position for the click and the visible beat.
     * Guided practice holds both cues at the next note gate.
     * @param position current score position in seconds
     */
    private void updateBeatCues(double position) {
        boolean inputWaiting = midiConnecting || (microphoneActive && "waiting".equals(microphone.status()));
        boolean withinLesson = position < timeline.end() && !inputWaiting && (!practice || practiceStarted);
        double pulsePosition = countInLeft > 0 ? position - countInLeft * preferences.speed() : position;
        if (running && withinLesson && useFallback) {
            metronome.advance(pulsePosition, preferences.speed(),
                    preferences.gain(NativePreferences.Channel.METRONOME), audio);
        }
        if (visualBeat == null) return;
        int initialCount = preferences.visualBeatPulse() ? metronome.initialBeatCount() : 0;
        ScoreBeat beat = initialCount > 0 && withinLesson ? metronome.pulseBeatAt(pulsePosition) : null;
        visualBeat.update(initialCount, beat, pulsePosition, running);
    }

    /**
     * Update score timing independently of whether the sheet or roll is visible.
     * @param notation resolved arrangement with measure timing, or null for imports
     */
    void setMetronomeLayout(NativeSheetMusic.Layout notation) {
        metronomeLayout = notation;
        metronome.load(notation);
        if (practiceStarted && !continuous) metronome.alignGuidedTargets(notes);
    }

    /**
     * Switch the display without resetting the active lesson or its clock.
     * @param notation notation to display, or null for the falling-note roll
     * @param showKeyboard whether to display the keyboard during microphone input
     * @param origin excerpt start in original score seconds
     */
    void setSheetDisplay(NativeSheetMusic.Layout notation, boolean showKeyboard, double origin) {
        sheet = notation;
        sheetKeyboard = showKeyboard;
        sheetOrigin = origin;
        setContentDescription(sheet == null ? Translations.text("falling_notes_and_piano_keys") : Translations.text("sheet_music_and_playback_position"));
        invalidate();
    }

    /**
     * Hide practice hints during a reading assessment.
     * @param enabled whether the current course score is an unseen melody
     * @param hideKeyLabels whether the assessment also hides names on the piano keys
     */
    void setReadingCheck(boolean enabled, boolean hideKeyLabels) {
        readingCheck = enabled;
        this.hideKeyLabels = hideKeyLabels;
        invalidate();
    }

    /** @return whether the piano keyboard is visible and accepts screen input */
    private boolean keyboardVisible() {
        return sheet == null || !preferences.microphone() || sheetKeyboard;
    }

    /**
     * Draw the score and keyboard, advancing time only while transport is active.
     * @param canvas Android drawing surface in view pixels
     */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (running) update();
        reportProgress();
        float boundary = boundary();
        double position = timeline.position();
        updateBeatCues(position);
        canvas.drawColor(Color.rgb(19, 22, 34));
        updateRange();
        if (sheet != null) {
            boolean practicing = practice && practiceStarted && countInLeft <= 0;
            boolean showCursor = !practice || practicing;
            sheetRenderer.draw(canvas, sheet, getWidth(), boundary, position, preferences.labels() && !readingCheck,
                    heldFeedback(), !practice && preferences.noteHighlight(), showCursor, practiceLeadStart, sheetOrigin * 100,
                    fingeringMode(), notes, !excerpt && mode == PracticeMode.ALL_NOTES);
        } else {
            drawFallingRoll(canvas, boundary, position);
        }
        if (!keyboardVisible()) {
            reportFeedback();
            if (running) postInvalidateOnAnimation();
            return;
        }
        int hoveredKey = -1;
        if (hovering) hoveredKey = hitKey(hoverX, hoverY - boundary);
        drawKeys(canvas, false, boundary, hoveredKey);
        drawKeys(canvas, true, boundary, hoveredKey);
        if (sheet == null) drawKeyFingers(canvas, boundary);
        reportFeedback();
        if (running) postInvalidateOnAnimation();
    }

    /**
     * Draw the original piano-roll grid and note tracks above the keys.
     * @param canvas drawing surface
     * @param boundary keyboard top
     * @param position score position in seconds
     */
    private void drawFallingRoll(Canvas canvas, float boundary, double position) {
        for (int octave = ((low + 11) / 12) * 12; octave < low + keyCount; octave += 12) {
            float x = left(octave);
            paint.setColor(0xff1c2030);
            canvas.drawRect(x, 0, x + width(octave), boundary, paint);
            paint.setColor(0xff46405d);
            canvas.drawLine(x, 0, x, boundary, paint);
        }
        paint.setColor(0xff2b2e42);
        for (int line = 1; line < 4; line++) {
            float y = boundary * line / 4;
            canvas.drawLine(0, y, getWidth(), y, paint);
        }
        if (practice && (excerpt || mode != PracticeMode.ALL_NOTES) && recording == null) {
            drawTrack(canvas, playbackNotes, boundary, position, true, null);
        }
        drawTrack(canvas, notes, boundary, position, false, heldFeedback());
        float lineTop = boundary - LessonStyle.dp(getContext(), 2);
        paint.setColor(0xff594e72);
        canvas.drawRect(0, lineTop, getWidth(), boundary, paint);
    }

    /** Return held on-time attacks in score seconds only during active practice. */
    private Map<Integer, Double> heldFeedback() {
        if (!running || !practice || !practiceStarted || countInLeft > 0 || !preferences.noteHighlight()) {
            return Collections.emptyMap();
        }
        return performance == null ? timeline.heldOnsets : performance.heldOnsets;
    }

    /**
     * Start the shared score stream once input is ready. Feed its playback head
     * back into the existing scoring clock. At a held target only wall time
     * advances, so late input still receives its actual timing offset.
     * @param elapsed wall seconds since the previous frame
     * @return elapsed transport seconds, including any countdown
     */
    private double audioElapsed(double elapsed) {
        double speed = preferences.speed();
        double position = timeline.position() - countInLeft * speed;
        ScoreNote target = timeline.target();
        double end = timeline.end();
        if (practice && performance == null && target != null) end = Math.min(end, target.onset());
        if (scoreAudio != null && scoreAudio.failed()) {
            scoreAudio.close();
            scoreAudio = null;
            useFallback = true;
        }
        if (useFallback) return elapsed;
        boolean starting = scoreAudio == null;
        if (starting) {
            boolean silent = practice && (recording != null || (!excerpt && mode == PracticeMode.ALL_NOTES)
                    || (performance != null && microphoneActive));
            List<ScoreNote> track = silent ? Collections.emptyList() : playbackNotes;
            List<ScoreBeat> beats = metronome.from(position);
            // Pausing exactly on a held target must not sound its click again.
            beats.removeIf(/** Skip clicks already heard before pausing. */ beat -> beat.time <= lastAudiblePosition);
            ScoreMixer mixer = new ScoreMixer(track, guides, beats, position, speed);
            scoreAudio = new ScoreAudioTrack(mixer, position, speed);
        }
        scoreAudio.configure(end, practice ? 0 : preferences.gain(false), preferences.gain(true),
                preferences.gain(NativePreferences.Channel.METRONOME));
        if (starting) scoreAudio.start();
        if (position >= end) return elapsed;
        double audible = scoreAudio.position();
        double seconds = Math.max(0, (audible - position) / speed);
        // Keep the score clamp reachable through the divide/multiply round trip.
        if (audible >= end) return seconds + 1e-9;
        return seconds;
    }

    /**
     * Advance transport and either score playback or held-key matching.
     * Use monotonic uptime for waiting and the audio playback head for the score.
     */
    private void update() {
        long now = SystemClock.uptimeMillis();
        double elapsed = (now - lastFrame) / 1000.0;
        lastFrame = now;
        if (!practice && recording != null) {
            updateRecording();
            return;
        }
        if (midiConnecting) return;
        if (microphoneActive) {
            String status = microphone.status();
            if ("waiting".equals(status)) return;
            if ("denied".equals(status) || "unavailable".equals(status) || "stopped".equals(status)) {
                fail(Translations.text("microphone_unavailable"));
                return;
            }
        }
        elapsed = audioElapsed(elapsed);
        if (countInLeft > 0) {
            double consumed = Math.min(countInLeft, elapsed);
            countInLeft -= consumed;
            if (countInLeft > 0) return;
            elapsed -= consumed;
            timeline.startPracticeClock(-PracticeTimeline.LEAD_SECONDS);
        }
        if (practice && historyLesson != null) {
            history.resume(historyLesson, preferences.speed(), continuous, selectedInput);
            history.checkpoint();
        }
        if (performance != null) {
            updatePerformance(elapsed);
            return;
        }
        timeline.advance(elapsed * preferences.speed(), practice);
        if (practice) {
            double microphoneStart = 0;
            if (score.onTimeSeconds != null) microphoneStart = -score.onTimeSeconds * preferences.speed();
            if (preferences.microphone() && timeline.position() >= microphoneStart) {
                microphone.update(timeline, preferences.speed());
            }
            ScoreNote target = timeline.target();
            if (!preferences.microphone() && target != null && timeline.position() >= target.onset() && presses.size() > 0) {
                Set<Integer> held = new HashSet<>();
                for (int i = 0; i < presses.size(); i++) {
                    Press press = presses.valueAt(i);
                    if (press.target == target && now - press.startedAt >= MINIMUM_HOLD_MS) held.add(press.midi);
                }
                timeline.accept(target, held);
            }
            boolean waiting = timeline.target() != null && timeline.position() >= timeline.target().onset();
            if (waiting) {
                stopPlaybackVoices();
            } else if (recording == null && (excerpt || mode != PracticeMode.ALL_NOTES)) {
                updatePlayback();
            }
        } else {
            updatePlayback();
        }
        if (timeline.position() >= timeline.end()) {
            boolean finishedPractice = practice && timeline.target() == null;
            String attemptId = finishedPractice ? history.finish(true) : null;
            if (repeating && (!practice || finishedPractice)) {
                repeatLesson(timeline.points(), timeline.possiblePoints());
                return;
            }
            pause();
            PracticeTimeline finished = timeline;
            if (practice && finished.target() == null && finished.possiblePoints() > 0 && resultListener != null) {
                post(() -> {
                    if (timeline == finished) resultListener.accept(finished, attemptId);
                });
            }
        }
    }

    /**
     * Advance freely, measure input and deliver the report after the final onset.
     * @param elapsed real seconds since the preceding animation frame
     */
    private void updatePerformance(double elapsed) {
        double speed = preferences.speed();
        Set<Integer> candidates = timeline.advancePerformance(elapsed * speed,
                PerformanceAttempt.MATCH_SECONDS * speed);
        double position = timeline.position();
        if (!performance.acceptsInputAt(position)) return;
        if (microphoneActive) {
            microphone.updatePerformance(performance, candidates, position);
        } else if (recording == null && (excerpt || mode != PracticeMode.ALL_NOTES)) {
            updatePlayback();
        }
        if (position < timeline.end()) return;
        PerformanceAttempt finished = performance;
        boolean usedMicrophone = microphoneActive;
        String attemptId = history.finish(true);
        // A round without any played note ends the repetition, so an unattended
        // lesson does not keep filling the practice history with missed notes.
        if (repeating && finished.hasAttacks()) {
            repeatLesson(finished.points(), finished.maximum());
            return;
        }
        pause();
        if (performanceResultListener != null) {
            post(() -> {
                if (performance == finished) performanceResultListener.accept(finished, usedMicrophone, attemptId);
            });
        }
    }

    /**
     * Start the next round as a separate attempt. Input stays open, and the usual
     * lead-in gives the learner time to move back to the first notes.
     * @param points points earned in the round that just ended
     * @param maximum points available in that round
     */
    private void repeatLesson(int points, int maximum) {
        if (scoreAudio != null) scoreAudio.close();
        scoreAudio = null;
        stopPlaybackVoices();
        // A key still held from the previous round must not answer the same target again.
        for (int i = 0; i < presses.size(); i++) presses.setValueAt(i, presses.valueAt(i).withoutTarget());
        timeline.reset(practice);
        metronome.load(metronomeLayout);
        lastAudiblePosition = Double.NEGATIVE_INFINITY;
        playbackIndex = 0;
        performance = null;
        practiceStarted = false;
        if (practice) {
            preparePracticeAttempt(false);
            completedRounds++;
            previousRoundPoints = points;
            previousRoundMaximum = maximum;
            if (roundListener != null) post(roundListener);
        }
        lastFrame = SystemClock.uptimeMillis();
    }

    /** Follow the player's actual source clock when listening to imported audio. */
    private void updateRecording() {
        try {
            if (recording.failed()) {
                fail(Translations.text("could_not_play_the_recording"));
                return;
            }
            if (!recordingStarted) {
                recordingStarted = recording.start(timeline.position(), (float) preferences.speed(), preferences.gain(false));
                if (!recordingStarted) return;
            }
            if (recording.ended()) {
                timeline.seek(timeline.end());
                pause();
            } else timeline.seek(recording.position());
        } catch (IllegalStateException | IllegalArgumentException error) {
            fail(Translations.text("could_not_play_the_recording"));
        }
    }

    /**
     * Pause playback and announce a localized error to the player.
     * @param message text describing why the lesson stopped
     */
    private void fail(String message) {
        pause();
        errorMessage = message;
        reportFeedback();
    }

    /** Apply the selected lesson bounds while leaving active touch targets in place. */
    private void updateRange() {
        if (presses.size() > 0) return;
        boolean focused = practice && preferences.focus();
        boolean soloRight = "treble".equals(score.soloClef);
        boolean soloLeft = "bass".equals(score.soloClef);
        boolean solo = soloRight || soloLeft;
        int rangeLow = focused ? practiceLow : fullLow;
        int rangeHigh = focused ? practiceHigh : fullHigh;
        int first = whiteKeyIndex(solo ? practiceLow : rangeLow);
        int requiredCount = whiteKeyIndex(solo ? practiceHigh : rangeHigh) - first + 1;
        int baseCount = whiteKeyIndex(rangeHigh) - whiteKeyIndex(rangeLow) + 1;
        float widthDp = getWidth() / getResources().getDisplayMetrics().density;
        boolean splitSolo = !focused || widthDp >= MINIMUM_SPLIT_SOLO_WIDTH_DP;
        int minimum = focused ? (int) Math.ceil(widthDp / MAXIMUM_FOCUSED_WHITE_KEY_WIDTH_DP)
                : Math.max(MINIMUM_WHITE_KEYS, (int) Math.ceil(widthDp / MAXIMUM_WHITE_KEY_WIDTH_DP));
        int contextCount = requiredCount;
        if (solo) contextCount = splitSolo ? requiredCount * 2 : requiredCount + SOLO_CONTEXT_KEYS;
        int lower = whiteKeyIndex(Math.min(PIANO_LOW, rangeLow));
        int upper = whiteKeyIndex(Math.max(PIANO_HIGH, rangeHigh));
        // Outside A0–C8, 52 white keys can span 89 pitches. Limit padding only.
        int limit = rangeLow < PIANO_LOW || rangeHigh > PIANO_HIGH ? PIANO_WHITE_KEYS - 1 : PIANO_WHITE_KEYS;
        int count = Math.max(baseCount, Math.min(limit, Math.max(minimum, contextCount)));
        int extra = count - requiredCount;
        int high = rangeHigh;
        low = rangeLow;
        whiteKeys = baseCount;
        if (solo || extra > 0) {
            // Place solo notes toward their playing hand. Clamping places any
            // remaining padding at the other edge when a MIDI limit is reached.
            int before = extra / 2;
            if (soloRight) before = extra - extra / 4;
            if (soloLeft) before = extra / 4;
            // Leave one outer context key in wide focus when it fits, with
            // the remaining context toward the middle to move the exercise outward.
            if (focused && splitSolo && soloRight) before = extra - SOLO_OUTER_CONTEXT_KEYS;
            if (focused && splitSolo && soloLeft) before = SOLO_OUTER_CONTEXT_KEYS;
            if (splitSolo && soloRight) before = Math.max(before, (count + 1) / 2);
            if (splitSolo && soloLeft) before = Math.min(before, count / 2 - requiredCount);
            // Keep both outer notes visible even when the solo spans more than half the piano.
            before = Math.max(0, Math.min(before, extra));
            int start = Math.max(lower, Math.min(first - before, upper - count + 1));
            low = whiteKeyPitch(start);
            high = whiteKeyPitch(start + count - 1);
            whiteKeys = count;
        }
        keyCount = high - low + 1;
    }

    /**
     * Draw bars with a light lower bevel so consecutive notes remain distinct.
     * @param canvas drawing surface
     * @param track onset-ordered note track
     * @param boundary keyboard top in pixels
     * @param position score time in seconds
     * @param backingOnly whether to draw only accompaniment events in this pass
     * @param held held onsets by pitch, or null for accompaniment
     */
    private void drawTrack(Canvas canvas, List<ScoreNote> track, float boundary, double position,
                           boolean backingOnly, Map<Integer, Double> held) {
        double pixelsPerSecond = boundary / PracticeTimeline.LEAD_SECONDS;
        float divider = Math.max(2, getResources().getDisplayMetrics().density * 2);
        int labelPadding = LessonStyle.dp(getContext(), 3);
        for (ScoreNote note : track) {
            if (note.onset() > position + PracticeTimeline.LEAD_SECONDS) break;
            if (note.onset() + note.duration() < position || !visible(note, backingOnly)) continue;
            double origin = boundary - (note.onset() - position) * pixelsPerSecond;
            float bottom = (float) Math.min(boundary, origin);
            double noteTop = origin - note.duration() * pixelsPerSecond;
            float top = (float) Math.max(0, noteTop);
            if (bottom <= top) continue;
            float x = left(note.midi());
            float keyWidth = width(note.midi());
            boolean backing = backingOnly || (!practice && !guides.contains(note));
            float opacity = backing ? .5f * preferences.gain(true) : 1;
            Double onset = held == null ? null : held.get(note.midi());
            boolean gold = onset != null && Math.abs(onset - note.onset()) <= .030001 && position >= note.onset();
            noteStyle.draw(canvas, x + 1, Math.max(1, keyWidth - 2), top, bottom,
                    noteTop, origin, note.leftHand(), backing, opacity, gold);
            float labelTop = top + labelPadding;
            float labelBottom = bottom - divider - labelPadding;
            if (!backing && preferences.labels() && labelBottom - labelTop >= LessonStyle.dp(getContext(), 8)) {
                paint.setColor(!gold && note.leftHand() ? Color.WHITE : 0xff180e29);
                drawPitchLabel(canvas, note.midi(), x, keyWidth, labelTop, labelBottom,
                        Math.min(18, keyWidth * .4f), true);
            }
        }

    }

    /**
     * Decide whether a note belongs in a visible keyboard lane and track pass.
     * @param note note to classify
     * @param backingOnly whether the pass excludes guide notes
     * @return whether the renderer should visit this note
     */
    private boolean visible(ScoreNote note, boolean backingOnly) {
        if (note.midi() < low || note.midi() >= low + keyCount) return false;
        if (backingOnly && guides.contains(note)) return false;
        if (backingOnly || (!practice && !guides.contains(note))) return preferences.gain(true) > 0;
        return true;
    }

    /** Start newly due score voices and stop voices whose written duration ended. */
    private void updatePlayback() {
        double position = timeline.position();
        if (scoreAudio != null) {
            while (playbackIndex < playbackNotes.size() && playbackNotes.get(playbackIndex).onset() <= position) {
                playbackIndex++;
            }
            return;
        }
        Iterator<PlaybackVoice> active = voices.iterator();
        while (active.hasNext()) {
            PlaybackVoice voice = active.next();
            if (voice.end > position) continue;
            audio.stop(voice.stream);
            active.remove();
        }
        while (playbackIndex < playbackNotes.size() && playbackNotes.get(playbackIndex).onset() <= position) {
            ScoreNote note = playbackNotes.get(playbackIndex++);
            double end = note.onset() + note.duration();
            if (end <= position) continue;
            boolean backing = !guides.contains(note);
            if (!backing && practice) continue;
            float gain = preferences.gain(backing) * Math.min(1, note.velocity() / 127.0f);
            if (gain == 0) continue;
            int stream = audio.play(note.midi(), gain);
            if (stream != 0) voices.add(new PlaybackVoice(stream, end, playbackIndex - 1));
        }
    }

    /**
     * Draw one layer of piano keys so accidentals overlap white keys.
     * @param canvas drawing surface
     * @param black whether to draw accidentals
     * @param boundary top of the key bed in view pixels
     * @param hoveredKey MIDI pitch under a hovering pointer, or -1
     */
    private void drawKeys(Canvas canvas, boolean black, float boundary, int hoveredKey) {
        int bottomPadding = LessonStyle.dp(getContext(), 8);
        for (int midi = low; midi < low + keyCount; midi++) {
            if (isBlack(midi) != black) continue;
            float left = left(midi);
            float keyWidth = width(midi);
            float bottom = boundary + keyHeight(midi);
            int color = black ? 0xff222537 : 0xfff3f1fa;
            if (midi == hoveredKey) color = black ? 0xff33374d : 0xffdedbe9;
            for (int i = 0; i < presses.size(); i++) {
                if (presses.valueAt(i).midi == midi) color = LessonStyle.ACCENT;
            }
            paint.setColor(color);
            canvas.drawRoundRect(left + 1, boundary, left + keyWidth - 1, bottom, 4, 4, paint);
            if (!hideKeyLabels && preferences.labels()) {
                paint.setColor(black && color != LessonStyle.ACCENT ? Color.WHITE : 0xff211535);
                drawPitchLabel(canvas, midi, left, keyWidth, boundary, bottom - bottomPadding,
                        Math.min(22, keyWidth * .45f), true);
            }
        }
    }

    /** Return the assistance level for practice arrangements with written suggestions. */
    private String fingeringMode() {
        if (readingCheck || !practice || !practiceStarted || countInLeft > 0 || timeline.position() >= timeline.end()) return "off";
        if (!excerpt && mode == PracticeMode.ALL_NOTES) return "off";
        return preferences.fingering();
    }

    /**
     * Mark the upcoming attack above the keyboard. Stagger black and white key
     * badges to avoid overlap while leaving the final approach to the hit line clear.
     * @param canvas view drawing surface
     * @param boundary top of the keyboard in pixels
     */
    private void drawKeyFingers(Canvas canvas, float boundary) {
        String mode = fingeringMode();
        if ("off".equals(mode)) return;
        float density = getResources().getDisplayMetrics().density;
        for (ScoreNote note : timeline.targetNotes()) {
            int midi = note.midi();
            int finger = NativeFingering.visible(mode, note.finger());
            if (finger == 0 || midi < low || midi >= low + keyCount) continue;
            float keyWidth = width(midi);
            float radius = Math.min(11 * density, keyWidth * .42f);
            float centerY = boundary - (isBlack(midi) ? 50 : 25) * density;
            if (centerY - radius < 0) continue;
            fingering.draw(canvas, finger, left(midi) + keyWidth / 2, centerY, radius, density, note.leftHand());
        }
    }

    /**
     * Center the visible glyphs within a key or note bar using their actual bounds.
     * @param canvas drawing surface
     * @param midi pitch to label
     * @param left lane origin in pixels
     * @param width lane width in pixels
     * @param top upper text limit in pixels
     * @param bottom lower text limit in pixels, after reserving edge padding
     * @param maxTextSize preferred maximum text size in pixels
     * @param alignBottom whether to keep the label near the bottom of the padded area
     */
    private void drawPitchLabel(Canvas canvas, int midi, float left, float width, float top,
                                float bottom, float maxTextSize, boolean alignBottom) {
        float padding = Math.min(LessonStyle.dp(getContext(), 3), width * .15f);
        float availableWidth = width - 2 * padding;
        float availableHeight = bottom - top;
        if (availableWidth <= 0 || availableHeight <= 0) return;
        String label = NAMES[midi % 12] + (midi / 12 - 1);
        paint.setTextSize(maxTextSize);
        paint.getTextBounds(label, 0, label.length(), labelBounds);
        if (labelBounds.isEmpty()) return;
        float scale = Math.min(availableWidth / labelBounds.width(), availableHeight / labelBounds.height());
        if (scale < 1) {
            paint.setTextSize(maxTextSize * scale);
            paint.getTextBounds(label, 0, label.length(), labelBounds);
        }
        float x = left + width / 2 - labelBounds.exactCenterX();
        float baseline = (top + bottom) / 2 - labelBounds.exactCenterY();
        if (alignBottom) baseline = bottom - labelBounds.bottom;
        canvas.drawText(label, x, baseline, paint);
    }

    /** Return the keyboard top edge in view pixels. */
    private float boundary() {
        if (!keyboardVisible()) return getHeight();
        android.content.res.Configuration configuration = getResources().getConfiguration();
        if (sheet != null && configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                && configuration.screenHeightDp <= 420) {
            return getHeight() - Math.min(LessonStyle.dp(getContext(), 52), Math.round(getHeight() * .25f));
        }
        return getHeight() - Math.min(LessonStyle.dp(getContext(), 91), Math.round(getHeight() * .39f));
    }

    /** Return whether this MIDI pitch uses an accidental key. */
    private boolean isBlack(int midi) {
        int pitch = midi % 12;
        return pitch == 1 || pitch == 3 || pitch == 6 || pitch == 8 || pitch == 10;
    }

    /** Return the key width in view pixels. */
    private float width(int midi) {
        return keyboardWidth() / whiteKeys * (isBlack(midi) ? 0.62f : 1);
    }

    /** Return the key height in view pixels. */
    private float keyHeight(int midi) {
        return (getHeight() - boundary()) * (isBlack(midi) ? 0.61f : 1);
    }

    /**
     * Count the white keys below a MIDI pitch to locate it on the keyboard.
     * @param midi pitch whose position is requested
     * @return number of white keys below the pitch
     */
    private int whiteKeyIndex(int midi) {
        return (midi / 12) * 7 + WHITE_INDEX[midi % 12];
    }

    /**
     * Convert a zero-based white key index from MIDI C−1 to its pitch.
     * @param index white key index
     * @return MIDI pitch of the indexed white key
     */
    private int whiteKeyPitch(int index) {
        return (index / 7) * 12 + WHITE_PITCHES[index % 7];
    }

    /** Return the centered piano width in pixels, excluding unused side margins. */
    private float keyboardWidth() {
        return Math.min(getWidth(), MAXIMUM_KEYBOARD_WIDTH_DP * getResources().getDisplayMetrics().density);
    }

    /** Return the left edge of the visible key in view pixels. */
    private float left(int midi) {
        int white = whiteKeyIndex(midi) - whiteKeyIndex(low);
        float offset = (getWidth() - keyboardWidth()) / 2 + white * keyboardWidth() / whiteKeys;
        return isBlack(midi) ? offset - width(midi) / 2 : offset;
    }

    /**
     * Darken the key under a mouse or hovering stylus without playing it.
     * Touch exploration and other accessibility events retain the default handling.
     * @param event hover event in view coordinates
     * @return true for a mouse or stylus hover handled by the keyboard
     */
    @Override
    public boolean onHoverEvent(MotionEvent event) {
        int tool = event.getToolType(0);
        if (tool != MotionEvent.TOOL_TYPE_MOUSE && tool != MotionEvent.TOOL_TYPE_STYLUS) {
            return super.onHoverEvent(event);
        }
        hovering = event.getActionMasked() != MotionEvent.ACTION_HOVER_EXIT;
        hoverX = event.getX();
        hoverY = event.getY();
        invalidate();
        return true;
    }

    /**
     * Dispatch independent pointer attacks and releases, including system cancellation.
     * @param event touch event carrying the changed pointer
     * @return true while the canvas owns the gesture
     */
    // A gesture carries multiple pitched attacks and releases, with no view-wide click action.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int index = event.getActionIndex();
        int pointer = event.getPointerId(index);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (event.getY(index) < boundary()) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                press(pointer, event.getX(index), event.getY(index));
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                press(pointer, event.getX(index), event.getY(index));
                break;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                release(pointer);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                release(pointer);
                break;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                for (int i = presses.size() - 1; i >= 0; i--) {
                    int key = presses.keyAt(i);
                    if (key >= 0) release(key);
                }
                break;
            default:
                break;
        }
        invalidate();
        return true;
    }

    /**
     * Play the touched key and associate it with the eligible practice target.
     * @param pointer Android pointer identifier
     * @param x horizontal touch position in view pixels
     * @param y vertical touch position in view pixels
     */
    private void press(int pointer, float x, float y) {
        release(pointer);
        if (running && practice && preferences.midi()) return;
        if (running && practice && countInLeft > 0) return;
        int midi = hitKey(x, y - boundary());
        if (midi < 0) return;
        registerPress(pointer, midi, false);
    }

    /**
     * Record a key attack against the eligible target or timed performance.
     * @param pointer nonnegative touch ID or negative MIDI channel/pitch ID
     * @param midi attacked MIDI pitch
     * @param external whether the instrument itself provides audio
     */
    private void registerPress(int pointer, int midi, boolean external) {
        ScoreNote target = null;
        ScoreNote next = timeline.target();
        long now = SystemClock.uptimeMillis();
        if (running && practice && !preferences.microphone() && performance != null) {
            double position = timeline.position() + (now - lastFrame) * preferences.speed() / 1000.0;
            performance.attack(midi, position);
        } else if (running && practice && !preferences.microphone() && next != null) {
            double speed = preferences.speed();
            double sinceFrame = (now - lastFrame) / 1000.0;
            double early = next.onset() - timeline.position() - sinceFrame * speed;
            timeline.scoreAttack(midi, sinceFrame, speed);
            if (early <= PracticeTimeline.EARLY_ATTACK_SECONDS * speed) {
                target = next;
            }
        }
        int voice = external ? 0 : audio.play(midi, .8f * preferences.gain(false));
        presses.put(pointer, new Press(midi, voice, target, now));
    }

    /**
     * Hit-test black keys before white keys in their overlapping area.
     * @param x horizontal position in view pixels
     * @param y vertical position relative to the keyboard top
     * @return MIDI pitch, or -1 outside the keys
     */
    private int hitKey(float x, float y) {
        if (y < 0) return -1;
        for (boolean black : new boolean[] {true, false}) {
            for (int midi = low; midi < low + keyCount; midi++) {
                if (isBlack(midi) == black && x >= left(midi) && x < left(midi) + width(midi) && y < keyHeight(midi)) return midi;
            }
        }
        return -1;
    }

    /** Release only the sound belonging to the given pointer. */
    private void release(int pointer) {
        Press press = presses.get(pointer);
        if (press == null) return;
        audio.stop(press.voice);
        presses.remove(pointer);
        timeline.heldOnsets.remove(press.midi);
        if (performance != null) performance.heldOnsets.remove(press.midi);
    }

    /** Release every active touch voice, including those canceled by Android. */
    private void releaseAll() {
        while (presses.size() > 0) release(presses.keyAt(0));
    }

    /** Stop listening voices and retain the earliest interrupted note for resume. */
    private void stopPlaybackVoices() {
        for (PlaybackVoice voice : voices) {
            audio.stop(voice.stream);
            if (timeline.position() < voice.end) playbackIndex = Math.min(playbackIndex, voice.index);
        }
        voices.clear();
    }

    /** Store one scheduled listening voice and its score end. */
    private static final class PlaybackVoice {
        final int stream;
        final double end;
        final int index;

        /**
         * Track a native stream until its score event has finished.
         * @param stream SoundPool stream identifier
         * @param end score position at which the voice ends, in seconds
         * @param index listening track event index
         */
        PlaybackVoice(int stream, double end, int index) {
            this.stream = stream;
            this.end = end;
            this.index = index;
        }
    }

    /** Store a unique touch voice and its original practice target. */
    private static final class Press {
        final int midi;
        final int voice;
        final ScoreNote target;
        final long startedAt;

        /**
         * Record a press for input matching and independent cleanup.
         * @param midi pressed MIDI pitch
         * @param voice SoundPool stream identifier
         * @param target target present at attack time, if eligible
         * @param startedAt monotonic attack time in milliseconds
         */
        Press(int midi, int voice, ScoreNote target, long startedAt) {
            this.midi = midi;
            this.voice = voice;
            this.target = target;
            this.startedAt = startedAt;
        }

        /** @return the same held key, no longer eligible for a practice target */
        Press withoutTarget() {
            return new Press(midi, voice, null, startedAt);
        }
    }
}
