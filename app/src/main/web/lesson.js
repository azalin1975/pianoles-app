import { readIntroProgress } from "./intro-progress.js";
import { VisualBeatPulse } from "./visual-beat-pulse.js";
import { Metronome } from "./metronome.js";
import { MidiInput } from "./midi-input.js";
import { text } from "./translations.js";
import { bindSheetView } from "./sheet-music.js";
import { runLessonFrame } from "./lesson-frame.js";
import { isListeningMode, listeningAction, pauseTransition, practiceAction } from "./lesson-transitions.js";
import { resumeLessonAudio } from "./audio-startup.js";
import { noteName } from "./audio.js";
import { screenTargetHeld } from "./practice-targets.js";
import { attachKeyboardInput } from "./keyboard-input.js";
import { createKeyboardView } from "./keyboard.js";
import { EARLY_ATTACK_SECONDS, PracticeScore, practiceMaximum, describeScore } from "./practice-score.js";
import { PracticeRecognition } from "./practice-recognition.js";
import { earnedBadges } from "./badges.js";
import { showResultBadgeStickers } from "./badge-notices.js";
import { bindPracticeHistoryTransfer, exportBestScores } from "./practice-history-transfer.js";
import { PracticeHistory } from "./practice-history.js";
import { PracticeSession } from "./practice-session.js";
import { PlaybackSession } from "./playback.js";
import { readPreferences, savePreferences } from "./preferences.js";
import { targetPitches } from "./score-library.js";
import { bindLessonLibrary } from "./lesson-library.js";
import { bindIntroLessons } from "./intro-lessons.js";
import { coursePassed, duetEntries } from "./intro-course-result.js";
import { bindLessonTour } from "./lesson-tour.js";
import { bindLessonSettings } from "./lesson-settings.js";
import { bindInputCheck } from "./input-check.js";

import { PerformanceAttempt } from "./performance-attempt.js";

const COUNT_IN_SECONDS = 3;
const LEAD_SECONDS = 1.8;
const SCREEN_MINIMUM_HOLD_SECONDS = 0.045;
const PRACTICE_BUTTON_LABELS = {
  active: "pause",
  paused: "resume_practice",
  starting: "starting_practice",
  done: "play_again"
};

const LISTENING_BUTTON_LABELS = {
  listening: "pause_listening",
  listenPaused: "resume_listening"
};


/**
 * Initialize a PianoLes lesson controller and bind the bundled interface.
 * The controller coordinates score selection, practice and playback state.
 */
export function startLesson() {
  const ui = Object.fromEntries(Array.from(document.querySelectorAll("[id]"),
    /** Index a DOM element under its ID for controller bindings. */ element => [element.id, element]));
  const nativeMicrophone = window.PianoMicrophone;
  const midiInput = new MidiInput();
  const midiPresses = new Map();
  const mutedChannels = new Set();
  const preferences = readPreferences();
  const recognition = new PracticeRecognition();
  const history = new PracticeHistory(historySnapshot);
  let context;
  let lesson;
  let state = "idle";
  let index = 0;
  let position = -LEAD_SECONDS;
  let practiceLeadStart = position;
  let listeningAttempt;
  let frameFailureReported = false;
  let earlyMatch = false;
  let attemptScore = new PracticeScore();
  let maximumScore = 0;
  let performance;
  let practiceStarted = false;
  let countInLeft = 0;
  let countInEndsAt = null;
  let completedRounds = 0;
  let previousRound = "";
  if (!preferences.bestScores || typeof preferences.bestScores !== "object" || Array.isArray(preferences.bestScores)) {
    preferences.bestScores = {};
  }

  const practiceSession = new PracticeSession({
    nativeMicrophone,
    /** Return the current score for microphone setup. */
    readLesson: () => lesson,
    onUnavailable: handleMicrophoneFailure
  });

  const playback = new PlaybackSession({ getContext, effectiveVolume, guideVolume: ui.guideVolume, backingVolume: ui.backingVolume });
  const metronome = new Metronome(getContext, /** Share the metronome mixer bus. */ () => playback.volumeBus(ui.metronomeVolume));
  const visualBeat = new VisualBeatPulse(ui.visualBeatRing);
  const { setSettingsOpen, setFingering, setFingeringAvailable } = bindLessonSettings({
    ui, preferences, mutedChannels, refreshSheetFeedback,
    /** Pause the score and cancel any input startup while the reference is open. */
    pauseForReference: () => applyPauseTransition(true),
    /** Select MIDI only after the menu confirms that an instrument is available. */
    selectMidi: () => selectPracticeInput("midi"),
    /** Refresh the live bus after a slider or mute change. */
    updateVolume: slider => playback.updateVolume(slider)
  });

  const inputCheck = bindInputCheck({
    ui, nativeMicrophone, getContext, readInput: practiceInput,
    /** Stop playback and release the lesson's input before the check opens its own. */
    pauseLesson: () => applyPauseTransition(true)
  });

  const sheetView = bindSheetView(ui, preferences, usesDirectInput, refreshSheetFeedback);
  const keyboard = createKeyboardView({
    roll: ui.roll,
    lead: LEAD_SECONDS,
    noteLabels: ui.noteLabels,
    noteHighlight: ui.noteHighlight,
    keyboardFocus: ui.keyboardFocus,
    /** Provide the keyboard renderer with the current lesson frame. */
    getFrame: () => ({
      heldOnsets: (performance ?? attemptScore).heldOnsets,
      lesson, position, index, segment: playback.getSegment(), preview: isPreview(), practiceStarted,
      practiceLeadStart,
      readingCheck: lesson?.course?.assessment === "sight",
      hideKeyLabels: lesson?.course?.assessment === "sight" && lesson.course.lessonNumber > 10,
      fingeringMode: lesson?.course?.assessment !== "sight" && practiceStarted && state !== "done" && countInLeft <= 0 && !isPreview()
        ? preferences.fingering ?? "off" : "off",
      practicing: practiceStarted && !isPreview() && countInLeft <= 0,
      ...sheetView.read()
    }),
    /** Iterate the currently held screen contacts. */
    readPresses: readPracticePresses,
    /** Find the key under the mouse or hovering pen. */
    readHoveredKey: () => keyboardInput.readHoveredKey(),
    /** Report whether any screen contact is still held. */
    hasPressedKeys: () => midiPresses.size > 0 || keyboardInput.hasPressedKeys(),
    /** Read the accompaniment gain used for note opacity. */
    backingVolume: () => effectiveVolume(ui.backingVolume)
  });
  const keyboardInput = attachKeyboardInput({
    roll: ui.roll,
    keyboardNoteAt: keyboard.keyboardNoteAt,
    getContext,
    /** Route the virtual key voice through the practice mixer. */
    getDestination: () => playback.volumeBus(ui.guideVolume),
    /** Score pointer attacks only when screen keys are selected. */
    targetForScreenAttack: midi => usesMidi() ? null : targetForKeyAttack(midi),
    /** End feedback immediately when a screen contact lifts. */
    onRelease: midi => {
      if (usesDirectInput() && !usesMidi()) (performance ?? attemptScore).heldOnsets.delete(midi);
    },
    /** Block screen-key voices and attacks until the count-in reaches zero. */
    inputBlocked: () => countInEndsAt !== null || (usesMidi() && (state === "active" || state === "starting"))
  });

  /**
   * Read the selected playback multiplier relative to the original score.
   * @returns {number} A positive tempo multiplier from the settings menu.
   */
  function playbackSpeed() {
    return Number(ui.speed.value);
  }

  /**
   * Return the shared audio context, creating it lazily.
   * All playback sources and microphone analysers use its clock and sample rate.
   */
  function getContext() {
    const Context = window.AudioContext ?? window.webkitAudioContext;
    context ??= new Context();
    return context;
  }

  /**
   * Check whether the displayed lesson is in listening mode, including paused and finished playback.
   */
  function isPreview() {
    return isListeningMode(state);
  }

  /**
   * Refresh controls, progress, target hints and volume availability from lesson state.
   * @param {string} message Localized status shown to the learner.
   */
  function refresh(message) {
    const preview = isPreview();
    const notes = preview ? (lesson.playbackNotes ?? lesson.notes) : lesson.notes;
    const target = notes[index];
    ui.note.textContent = text("piece_complete");
    if (target) {
      if (preview && lesson.playbackNotes) {
        ui.note.textContent = text("full_performance");
      } else {
        ui.note.textContent = withoutPitchHints() ? "" : targetText(target);
      }
    }
    ui.legend.hidden = !lesson.twoHands;
    ui.backingLegend.hidden = !lesson.backingNotes?.length;
    ui.backingMute.disabled = !lesson.backingNotes?.length;
    ui.backingVolume.disabled = ui.backingMute.disabled || mutedChannels.has(ui.backingVolume);
    ui.progress.max = notes.length;
    ui.progress.value = index;
    ui.count.textContent = index + " / " + notes.length;
    ui.status.textContent = message;
    ui.countIn.hidden = countInEndsAt === null;
    if (!ui.countIn.hidden) ui.countInNumber.textContent = countInNumber();
    ui.play.textContent = text(PRACTICE_BUTTON_LABELS[state] ?? "start_practice");
    if (preferences.continuousPractice === true && state === "idle") ui.play.textContent = text("play_in_time");
    const listenLabel = text(LISTENING_BUTTON_LABELS[state] ?? "listen");
    ui.preview.setAttribute("aria-label", listenLabel);
    ui.preview.title = listenLabel;
    ui.previewIcon.setAttribute("href", state === "listening" ? "#icon-pause" : "#icon-play");
  }

  /** @returns {boolean} Whether pitch clues are hidden in either view. */
  function withoutPitchHints() {
    return lesson?.course?.assessment === "sight" || !ui.noteLabels.checked;
  }

  /**
   * Produce the guidance for a waiting or retried note without revealing its pitch in reading mode.
   * @param {object} target Current practice event.
   * @param {boolean} retry Whether this instruction follows a missed attempt.
   * @returns {string} Localized practice prompt.
   */
  function targetInstruction(target, retry = false) {
    if (withoutPitchHints()) return retry ? text("try_again") : text("play_the_indicated_note_or_chord");
    return text(retry ? "retry_target" : "play_target", targetText(target));
  }

  /** Update the existing prompt immediately when the view or its hints change. */
  function refreshSheetFeedback() {
    if (!lesson) return;
    let message = ui.status.textContent;
    const target = lesson.notes[index];
    if (target && (message === text("play_target", targetText(target))
        || message === text("play_the_indicated_note_or_chord"))) message = targetInstruction(target);
    else if (target && (message === text("retry_target", targetText(target)) || message === text("try_again"))) message = targetInstruction(target, true);
    else if (message === text("follow_the_falling_notes") || message === text("follow_the_sheet_music")) {
      message = sheetView.read().sheet ? text("follow_the_sheet_music") : text("follow_the_falling_notes");
    }
    refresh(message);
  }

  /**
   * Describe a practice target using note labels and, when applicable, the playing hand.
   * @param {object} target Score event holding one or more MIDI pitches.
   */
  function targetText(target) {
    if (target.pitches) return target.pitches.map(noteName).join(" + ");
    if (!lesson.twoHands) return noteName(target.midi);
    if (target.left && target.right) return text("two_hand_target", noteName(target.left), noteName(target.right));
    return text(target.left ? "left" : "right") + " " + noteName(target.midi);
  }

  /**
   * Stop native or browser capture and invalidate pending asynchronous start requests.
   * Also reset detector history so the next session starts with fresh samples.
   */
  function stopPracticeInput() {
    (performance ?? attemptScore).heldOnsets.clear();
    practiceSession.cancel();
    midiInput.close();
    midiPresses.clear();
    clearPracticeFeedback();
  }

  /** Reset pitch tracking and readouts after practice input has stopped. */
  function clearPracticeFeedback() {
    earlyMatch = false;
    recognition.reset();
    ui.heard.textContent = "";
  }

  /**
   * Return the current lesson to its lead-in and release its microphone and playback resources.
   */
  function reset() {
    history.finish();
    keyboardInput.releaseScreenKeys();
    keyboard.resetRange();
    listeningAttempt = undefined;
    playback.stopSegment();
    metronome.reset(lesson?.sheetMusic);
    stopPracticeInput();
    index = 0;
    position = -LEAD_SECONDS;
    practiceLeadStart = position;
    state = "idle";
    attemptScore = new PracticeScore(lesson?.onTimeSeconds);
    performance = undefined;
    practiceStarted = false;
    countInLeft = 0;
    countInEndsAt = null;
    completedRounds = 0;
    previousRound = "";
    if (ui.pauseResult.open) ui.pauseResult.close();
    if (ui.performanceResult.open) ui.performanceResult.close();
    if (ui.practiceResult.open) ui.practiceResult.close();
    refreshBestScore();
    refresh(text("ready_to_practise"));
  }

  /**
   * Play from the current lesson position to the requested boundary.
   * @param {number} end End position in seconds at the original tempo.
   */
  function playUntil(end) {
    try {
      playback.playUntil({
        end, position, lesson,
        speed: playbackSpeed(),
        practicing: state === "active",
        silence: Boolean(performance) && !usesDirectInput()
      });
      metronome.advance(position, playbackSpeed(), true, playback.getSegment());
      if (state === "active" && !performance && lesson.notes[index]) {
        attemptScore.resume(context.currentTime, playback.getSegment()?.endsAt);
      }
    } catch {
      handlePlaybackFailure();
    }
  }

  /** Preserve the current score position and pause playback after an audio error. */
  function handlePlaybackFailure() {
    pauseLesson();
    refresh(text("playback_failed"));
  }

  /**
   * Resolve a volume control to linear audio gain, applying its mute state.
   * @param {HTMLInputElement} slider Volume control expressed as a percentage.
   */
  function effectiveVolume(slider) {
    return mutedChannels.has(slider) ? 0 : Number(slider.value) / 100;
  }

  /**
   * Pause playback at the current score position and release practice capture.
   * This also handles page and native application lifecycle transitions.
   */
  function pauseLesson() {
    applyPauseTransition(false);
  }

  /**
   * Apply the chosen pause plan to audio, input and the current score position.
   * @param {boolean} leavingApp Whether to cancel an outstanding startup as well.
   */
  function applyPauseTransition(leavingApp) {
    const transition = pauseTransition(state, leavingApp);
    keyboardInput.releaseScreenKeys();
    if (!transition) return;

    metronome.cancel();
    listeningAttempt = undefined;
    if (countInEndsAt !== null) {
      countInLeft = Math.max(0, countInEndsAt - context.currentTime);
      countInEndsAt = null;
    }
    if (state === "active") {
      history.pause();
      attemptScore.pause(context.currentTime);
    }
    if (transition.stopPlayback) {
      position = playback.currentTime(position);
      playback.stopSegment();
    }
    if (transition.stopCapture) stopPracticeInput();
    state = transition.state;
    if (state === "listenPaused") refresh(text("listening_paused"));
    else refresh(text("paused"));
  }

  /**
   * Close transient interface state and pause the lesson when leaving the app.
   * The native shell calls this only when the app is actually left.
   */
  function suspendLesson() {
    if (!ui.lessonTour.open) setSettingsOpen(false);
    applyPauseTransition(true);
  }

  window.addEventListener("pagehide", /** Checkpoint a session when leaving the page. */ pauseLesson);
  window.pauseLesson = pauseLesson;
  window.suspendLesson = suspendLesson;
  document.addEventListener("visibilitychange", /** Suspend the lesson when the page is hidden. */ () => {
    // Native pickers and browser controls can hide the page briefly.
    if (document.hidden) pauseLesson();
  });
  window.addEventListener("pageshow", /** Close the drawer when restoring a page from the back-forward cache. */ event => {
    if (event.persisted && !ui.lessonTour.open) setSettingsOpen(false);
  });

  /**
   * Start or resume uninterrupted listening, or pause it if currently playing.
   */
  async function togglePreview() {
    if (lesson?.course?.assessment === "sight") return;
    const action = listeningAction(state, ui.preview.disabled);
    if (action === "ignore") return;
    if (action === "pause") {
      pauseLesson();
      return;
    }
    if (action === "restart") {
      reset();
      position = 0;
    }
    const attempt = Symbol();
    listeningAttempt = attempt;
    state = "listening";
    refresh(text("starting_audio"));
    try {
      await resumeLessonAudio(getContext());
    } catch {
      if (attempt !== listeningAttempt) return;
      listeningAttempt = undefined;
      state = "listenPaused";
      refresh(text("listening_start_error"));
      return;
    }
    if (attempt !== listeningAttempt) return;
    playUntil(lesson.duration);
    if (state === "listening") refresh(text("listening"));
  }

  /**
   * Start, resume or pause guided practice and manage the permission request.
   * Apply the session startup result to the score and the visible controls.
   */
  async function toggle() {
    const action = practiceAction(state, ui.play.disabled);
    if (action === "ignore") return;
    if (action === "pause") {
      pauseLesson();
      if (performance) ui.pauseSummary.textContent = performance.report(!usesDirectInput(), position);
      else {
        const next = lesson.notes[index];
        const target = next && next.time <= position ? next : null;
        ui.pauseSummary.textContent = attemptScore.timingReport(target, !usesDirectInput());
      }
      ui.pauseResult.showModal();
      return;
    }
    if (action === "restart") reset();
    const fallback = state;
    const screenInput = usesDirectInput();
    state = "starting";
    if (usesMidi()) refresh(text("midi_connecting"));
    else if (screenInput) refresh(text("preparing_on_screen_keys"));
    else refresh(text("allow_microphone_access_to_start"));

    const result = await practiceSession.prepare({
      getContext,
      screenInput,
      continuous: preferences.continuousPractice === true,
      openMidi: usesMidi() ? openMidi : undefined,
      /** Read visibility after the input permission flow completes. */
      isHidden: () => document.hidden
    });
    if (result.status === "cancelled") return;
    if (result.status !== "ready") {
      midiInput.close();
      midiPresses.clear();
      clearPracticeFeedback();
      state = fallback;
      if (result.status === "hidden") refresh(text("open_the_app_to_resume_practice"));
      else if (usesMidi() && result.error.message.startsWith("midi_")) refresh(text(result.error.message));
      else refresh(practiceStartError(result.error, screenInput));
      return;
    }

    if (!practiceStarted) prepareAttempt(ui.countInEnabled.checked);
    state = "active";
    if (countInLeft > 0) {
      countInEndsAt = context.currentTime + countInLeft;
      refresh(countInMessage());
      return;
    }
    startPracticePlayback();
  }

  /**
   * Prepare the lead-in and scoring for a new attempt once input is ready.
   * @param {boolean} countIn Whether to count down before the lead-in.
   */
  function prepareAttempt(countIn) {
    practiceStarted = true;
    if (!preferences.continuousPractice) metronome.alignGuidedTargets(lesson.notes);
    const beatCueEnabled = preferences.visualBeatPulse === true || !mutedChannels.has(ui.metronomeVolume);
    if (countIn) {
      countInLeft = beatCueEnabled ? metronome.pulseCountIn(COUNT_IN_SECONDS, position, playbackSpeed()) : COUNT_IN_SECONDS;
    } else if (beatCueEnabled) {
      position = metronome.leadInStart(LEAD_SECONDS);
    }
    practiceLeadStart = position;
    if (preferences.continuousPractice === true) performance = new PerformanceAttempt(lesson.notes, playbackSpeed(), lesson.onTimeSeconds);
  }

  /**
   * Start the next round of a repeating passage as a separate attempt. Input stays
   * open, and the usual lead-in gives the learner time to move back to the first notes.
   * @param {number} points Points earned in the round that just ended.
   * @param {number} maximum Points available in that round.
   */
  function repeatPassage(points, maximum) {
    const { score, icon, medal } = describeScore(points, maximum);
    playback.stopSegment();
    metronome.reset(lesson.sheetMusic);
    completedRounds++;
    previousRound = medal ? score + " · " + icon + " " + medal : score;
    // Accepted key presses refer to a target object. Fresh copies keep a key that is
    // still held from the previous round from answering the same target again.
    lesson.notes = lesson.notes.map(/** Copy one practice target. */ note => ({ ...note }));
    index = 0;
    position = -LEAD_SECONDS;
    earlyMatch = false;
    recognition.advance();
    ui.heard.textContent = "";
    attemptScore = new PracticeScore(lesson.onTimeSeconds);
    performance = undefined;
    prepareAttempt(false);
    refreshBestScore();
    startPracticePlayback();
  }

  /** Start or resume the score, retaining the roll lead-in before the first onset. */
  function startPracticePlayback() {
    const [pieceId, arrangement, phraseIndex, phraseHand] = lesson.practiceIdentity ?? lesson.legacyRecordKey ?? lesson.recordKey ?? [];
    const notation = lesson.sheetMusic;
    const measures = notation?.measures.map(
      /** Record [measure number, start ms, end ms] relative to the practiced excerpt. */
      ({ number, start, end }) => [number, start * 10, end * 10]);
    const handMode = { "1": "one", "2": "two", full: "all" }[arrangement] ?? phraseHand;
    history.resume({
      pieceId: pieceId ?? null, title: ui.title.textContent, handMode,
      phraseIndex: arrangement === "phrase" ? Number(phraseIndex) : null,
      tempo: playbackSpeed(), mode: performance ? "continuous" : "guided",
      input: practiceInput() === "keyboard" ? "screen" : practiceInput(), measures: measures ?? [],
      // Both kinds of bar excerpt are compared by their bars and never count as a whole piece.
      ...(lesson.adaptive || lesson.passage ? { adaptive: true } : {})
    });
    const target = lesson.notes[index];
    let message = sheetView.read().sheet ? text("follow_the_sheet_music") : text("follow_the_falling_notes");
    if (performance) {
      playUntil(lesson.duration);
      message = text("play_in_time");
    } else {
      playUntil(target?.time ?? lesson.duration);
      if (target && target.time <= position) message = targetInstruction(target);
    }
    if (state === "active") refresh(message);
  }

  /** Return a localized start error for the chosen input and device. */
  function practiceStartError(error, screenInput) {
    if (error.message === "audio-start-timeout" || screenInput) {
      return text("audio_start_error");
    }
    if (error.message === "denied" || error.name === "NotAllowedError") {
      return text("browser_microphone_permission");
    }
    return text("microphone_error_details");
  }

  /** Return the selected input, defaulting older preferences to the microphone. */
  function practiceInput() {
    return preferences.practiceInput ?? "microphone";
  }

  /** Return whether the learner plays a connected MIDI instrument. */
  function usesMidi() {
    return practiceInput() === "midi";
  }

  /** Return whether practice uses key attacks instead of microphone sampling. */
  function usesDirectInput() {
    return practiceInput() !== "microphone";
  }

  /** Read the held keys from the selected input for chord matching and display. */
  function readPracticePresses() {
    if (usesMidi()) return midiPresses.values();
    return keyboardInput.readPresses();
  }

  /** Open live MIDI for this attempt and pause if the selected port disappears. */
  function openMidi() {
    return midiInput.open(handleMidiNote, /** Pause on disconnection and watch for a replacement input. */ watchForReconnect => {
      applyPauseTransition(true);
      refresh(text("midi_disconnected"));
      watchForReconnect(/** Clear the notice while leaving practice paused. */ () => {
        if (state === "paused" && usesMidi()) refresh(text("paused"));
      });
    });
  }

  /**
   * Track a physical key by channel and pitch without synthesizing its sound.
   * @param {number} channel Zero-based MIDI channel.
   * @param {number} midi MIDI pitch.
   * @param {boolean} pressed Whether this is a note-on with positive velocity.
   */
  function handleMidiNote(channel, midi, pressed) {
    const key = channel * 128 + midi;
    midiPresses.delete(key);
    (performance ?? attemptScore).heldOnsets.delete(midi);
    if (!pressed || state !== "active" || countInEndsAt !== null) return;
    midiPresses.set(key, { midi, target: targetForKeyAttack(midi), startedAt: context.currentTime });
  }

  /**
   * Match the current target directly against held screen keys. A chord only
   * counts while all of its notes are held by independent pointers. Previously
   * accepted pointer presses cannot satisfy a later repeated note.
   *
   * @param {object} target The current score event in original-tempo seconds.
   * @returns {boolean} Whether to advance when the early attack reaches the line.
   */
  function matchScreenTarget(target) {
    if (!target) return false;
    const timeUntilTarget = target.time - position;
    if (timeUntilTarget > EARLY_ATTACK_SECONDS * playbackSpeed()) return false;
    const next = lesson.notes[index + 1];
    let minimumHold = SCREEN_MINIMUM_HOLD_SECONDS;
    if (next) {
      const gap = (next.time - target.time) / playbackSpeed();
      minimumHold = Math.min(minimumHold, Math.max(0.02, gap / 2));
    }
    if (!screenTargetHeld(targetPitches(target), readPracticePresses(), target, context.currentTime, minimumHold)) return false;
    if (position < target.time) return true;
    advance(target);
    return false;
  }

  /**
   * Evaluate fresh microphone input against the current target. Returns true
   * when an accepted early attack should advance at the segment boundary.
   */
  function listen() {
    if (!practiceSession.readMicrophoneSamples()) return;
    const target = lesson.notes[index];
    if (!target) {
      // Continue measuring releases through the tail of the final note.
      const held = attemptScore.heldOnsets;
      if (held.size) retainHeardNotes(practiceSession.detectChord(held.keys()).keys());
      return;
    }
    const inWindow = position >= target.time - EARLY_ATTACK_SECONDS * playbackSpeed();
    let accepted;
    if (lesson.full) accepted = evaluateChord(target, inWindow);
    else accepted = evaluateMelody(target, inWindow);
    if (!accepted) return;

    // Let the remainder of the current segment finish after an early attack.
    if (playback.getSegment() && position < target.time) return true;
    advance(target);
  }

  /**
   * Recognize a single note or two-hand pair and display its feedback.
   * @param {object} target Current score event containing the expected pitches.
   * @param {boolean} inWindow Whether the timing permits accepting the attack.
   * @returns {boolean} Whether recognition accepted the event.
   */
  function evaluateMelody(target, inWindow) {
    let frame;
    if (target.left && target.right) {
      frame = practiceSession.detectPair(target.left, target.right);
    } else {
      const { midi, rms } = practiceSession.detectPitch();
      frame = { pitches: midi === null ? [] : [midi], rms };
    }
    retainHeardNotes(frame.pitches);
    const result = recognition.matchMelody(frame, target, inWindow, scoreMicrophoneAttack);
    if (!result) return false;
    const { pitches, accepted, retry } = result;
    ui.heard.textContent = pitches.length ? text("heard_notes", pitches.map(noteName).join(" + ")) : "";
    if (retry) ui.status.textContent = targetInstruction(target, true);
    return accepted;
  }

  /**
   * Recognize the requested chord and display partial completion.
   * @param {object} target Current score event containing all required pitches.
   * @param {boolean} inWindow Whether the timing permits accepting the chord.
   * @returns {boolean} Whether recognition accepted the event.
   */
  function evaluateChord(target, inWindow) {
    const expected = recognition.pitchesToMeasure(target.pitches);
    const levels = practiceSession.detectChord(expected);
    retainHeardNotes(levels.keys());
    const result = recognition.matchChord(target.pitches, levels, inWindow, scoreMicrophoneAttack);
    if (!result) return false;
    const { missing, accepted } = result;
    const heardCount = target.pitches.length - missing.length;
    ui.heard.textContent = heardCount ? text("heard_count", heardCount, target.pitches.length) : "";
    if (heardCount && missing.length) ui.status.textContent = text("notes_remaining", missing.map(noteName).join(" + "));
    return accepted;
  }

  /** End guided feedback for pitches absent from the latest microphone sample. */
  function retainHeardNotes(pitches) {
    const heard = new Set(pitches);
    for (const midi of attemptScore.heldOnsets.keys()) {
      if (!heard.has(midi)) attemptScore.heldOnsets.delete(midi);
    }
  }

  /**
   * Time a detected microphone attack against the current target.
   * @param {number} midi Newly detected pitch.
   */
  function scoreMicrophoneAttack(midi) {
    attemptScore.attack(midi, lesson.notes[index], context.currentTime, position);
  }

  /**
   * Complete the accepted target and schedule playback up to the next target.
   * @param {object} target Accepted event holding its absolute score time.
   */
  function advance(target) {
    playback.stopSegment();
    position = target.time;
    attemptScore.advance(target);
    index++;
    recognition.advance();
    if (lesson.full) ui.heard.textContent = "";
    playUntil(lesson.notes[index]?.time ?? lesson.duration);
    if (state === "active") refresh(index < lesson.notes.length ? text("follow_the_falling_notes") : text("last_note_played"));
  }

  /** Update listening progress from the playback clock and stop when the score ends. */
  function updateListeningFrame() {
    const previous = index;
    const notes = lesson.playbackNotes ?? lesson.notes;
    position = playback.currentTime(position);
    while (index < notes.length && notes[index].time <= position) index++;
    if (position >= lesson.duration && lesson.passage?.repeat) {
      playback.stopSegment();
      metronome.reset(lesson.sheetMusic);
      index = 0;
      position = 0;
      playUntil(lesson.duration);
      if (state === "listening") refresh(text("listening"));
    } else if (position >= lesson.duration) {
      playback.stopSegment();
      state = "listened";
      refresh(text("finished_listening"));
    } else if (index !== previous) {
      refresh(text("listening"));
    }
  }

  /**
   * Convert the remaining lead-in from score time to a visible real-time countdown.
   * @returns {string} Current count-in announcement.
   */
  function countInMessage() {
    return text("count_in_progress", countInNumber());
  }

  /**
   * Read the number shown in the overlay and announced in the status line.
   * @returns {number} Whole real seconds remaining.
   */
  function countInNumber() {
    return Math.max(1, Math.ceil(countInEndsAt - context.currentTime));
  }

  /** Advance the attempt without waiting and show its timing report at the end. */
  function updatePerformanceFrame() {
    const previous = index;
    while (index < lesson.notes.length && lesson.notes[index].time <= position) index++;
    if (!usesDirectInput()) performance.sample(practiceSession, lesson.notes, index, position);
    if (index !== previous) refresh(text("play_in_time"));
    if (position < lesson.duration) return;
    const attemptId = history.finish(true);
    // A round without any played note ends the repetition, so an unattended
    // lesson does not keep filling the practice history with missed notes.
    if (lesson.passage?.repeat && performance.hasAttacks()) {
      const round = performance.score();
      repeatPassage(round.points, round.maximum);
      return;
    }
    playback.stopSegment();
    stopPracticeInput();
    state = "done";
    refresh(text("attempt_complete"));
    const { points, maximum } = performance.score();
    const awards = resultAwardsBeforeSave(attemptId);
    ui.performanceRecord.hidden = !savePracticeRecord(points);
    const timing = performance.timingSnapshot();
    const returnToCourse = prepareIntroResult(points, maximum, timing);
    const { score, icon, medal } = describeScore(points, maximum);
    ui.performanceMedal.hidden = !icon;
    ui.performanceMedal.textContent = icon;
    ui.performanceScore.textContent = score + " · " + playbackSpeed() + "x";
    if (medal) ui.performanceScore.textContent += " · " + medal;
    const report = performance.report(!usesDirectInput());
    ui.performanceSummary.textContent = lesson.course?.assessment === "duet"
      ? report + "\n\n" + duetSummary(timing) : report;
    ui.performanceAdaptive.hidden = !lesson.adaptive && !lesson.retest;
    ui.performanceAdaptive.textContent = text(lesson.adaptive ? "adaptive_retest" : "adaptive_view");
    if (returnToCourse) ui.performanceResult.addEventListener("close", returnToCourse, { once: true });
    showResultBadgeStickers(ui.performanceResult, awards, earnedBadges());
    ui.performanceResult.showModal();
  }

  /**
   * Add localized feedback for each joint entry in the final course assessment.
   * @param {object} timing completed timed-attempt observations
   * @returns {string} result lines, or an input instruction when attacks cannot be verified
   */
  function duetSummary(timing) {
    if (!usesDirectInput()) return text("intro_duet_direct_input");
    return duetEntries(timing).map(
      /** Name the written entry and report its verified outcome. */
      (passed, index) => text(passed ? "intro_duet_entry_passed" : "intro_duet_entry_retry", index + 1)
    ).join("\n");
  }

  /**
   * Advance a practice target once its onset and input match.
   * Hold the score at an unmatched onset while continuing to sample input.
   */
  function updatePracticeFrame() {
    const target = lesson.notes[index];
    position = playback.currentTime(position);

    if (performance) {
      updatePerformanceFrame();
      return;
    }
    const reached = target && position >= target.time;
    if (reached && earlyMatch) {
      earlyMatch = false;
      advance(target);
    } else {
      if (reached && playback.getSegment()) {
        playback.stopSegment();
        ui.status.textContent = targetInstruction(target);
      }
      if (!earlyMatch) {
        if (usesDirectInput()) earlyMatch = matchScreenTarget(target);
        else if (position >= -(lesson.onTimeSeconds ?? 0) * playbackSpeed()) earlyMatch = listen();
      }
    }
    if (index === lesson.notes.length && position >= lesson.duration) {
      const attemptId = history.finish(true);
      if (lesson.passage?.repeat) {
        repeatPassage(attemptScore.points, maximumScore);
        return;
      }
      playback.stopSegment();
      stopPracticeInput();
      state = "done";
      refresh(text("all_notes_played"));
      showPracticeResult(attemptId);
    }
  }

  /**
   * Synchronize playback, practice gates and rendering once per animation frame.
   * The audio clock is authoritative; waiting for a note stops score advancement.
   */
  function tick() {
    runLessonFrame(updateFrame, recoverFrame, scheduleFrame);
  }

  /** Update the score from the audio clock and render the resulting lesson. */
  function updateFrame() {
    try {
      playback.scheduleAudio();
    } catch {
      handlePlaybackFailure();
    }
    if (state === "listening") updateListeningFrame();
    else if (state === "active") {
      if (countInEndsAt === null) {
        updatePracticeFrame();
        history.checkpoint();
      }
      else if (context.currentTime >= countInEndsAt) {
        countInEndsAt = null;
        countInLeft = 0;
        startPracticePlayback();
      } else {
        const message = countInMessage();
        if (ui.status.textContent !== message) refresh(message);
      }
    }
    else earlyMatch = false;
    const listeningWithClock = state === "listening" && playback.getSegment();
    const pulseInitialCount = preferences.visualBeatPulse === true ? metronome.initialBeatCount : 0;
    const pulseRunning = Boolean(listeningWithClock || state === "active");
    const pulsePaused = state === "paused" || state === "listenPaused";
    const countInRemaining = countInEndsAt === null ? countInLeft : Math.max(0, countInEndsAt - context.currentTime);
    // Keep both beat cues in phase as the countdown hands off to the roll lead-in.
    const pulsePosition = countInRemaining > 0 ? position - countInRemaining * playbackSpeed() : position;
    if (pulseRunning) {
      const segment = countInEndsAt === null ? playback.getSegment() : { end: position, endsAt: countInEndsAt };
      metronome.advance(pulsePosition, playbackSpeed(), true, segment);
    }
    const beat = pulseInitialCount > 0 && (pulseRunning || pulsePaused) ? metronome.pulseBeatAt(pulsePosition) : null;
    visualBeat.paint(pulseInitialCount, beat, pulsePosition, pulseRunning, window.performance.now());
    if (lesson) keyboard.draw();
    frameFailureReported = false;
  }

  /**
   * Pause the lesson and report errors without logging the same failure every frame.
   * @param {Error} error Unexpected input or drawing failure.
   */
  function recoverFrame(error) {
    const wasPlaying = state === "active" || state === "listening";
    pauseLesson();
    if (frameFailureReported && !wasPlaying) return;
    frameFailureReported = true;
    console.error("PianoLes lesson frame failed", error);
    ui.status.textContent = text("the_lesson_was_interrupted_try_again");
  }

  /** Schedule the next update on the browser's animation clock. */
  function scheduleFrame() {
    requestAnimationFrame(tick);
  }

  /**
   * This pointer may satisfy only the target present at attack time. Early
   * presses outside the listening tolerance must be released and struck again.
   */
  function targetForKeyAttack(midi) {
    if (state !== "active" || !usesDirectInput()) return null;
    const attackPosition = playback.currentTime(position);
    if (countInEndsAt !== null) return null;
    if (performance) {
      performance.attack(midi, attackPosition);
      return null;
    }
    const target = lesson.notes[index];
    if (!target) return null;
    attemptScore.attack(midi, target, context.currentTime, attackPosition);
    if (target.time - attackPosition > EARLY_ATTACK_SECONDS * playbackSpeed()) return null;
    if (!targetPitches(target).includes(midi)) {
      ui.status.textContent = targetInstruction(target, true);
      return null;
    }
    return target;
  }

  /** Pause practice and explain why the microphone stopped delivering frames. */
  function handleMicrophoneFailure() {
    pauseLesson();
    refresh(text("microphone_stopped"));
  }

  /**
   * Replace the controller's active score or imported recording.
   * @param {object} nextLesson Prepared playback and practice data for the selection.
   */
  function setLesson(nextLesson) {
    history.finish();
    lesson = nextLesson;
    const id = lesson.recordKey?.[0];
    ui.preview.hidden = lesson.course?.assessment === "sight";
    ui.introReferenceActions.hidden = !intro.hasExercise(id);
    const reference = lesson.course?.lessonNumber ? lesson.course.steps[0].title
      : id === "intro-first-melody" ? "intro_review_fingers" : "intro_review_posture";
    ui.introReference.textContent = text(reference);
    setFingeringAvailable(Boolean(lesson.practiceNotes?.some(
      /** Check whether the active arrangement has any authored fingering markers. */
      note => note.finger && note.finger !== "0")));
    sheetView.setNotation(lesson.sheetMusic, lesson.course?.defaultSheet, lesson.course?.assessment === "sight");
    maximumScore = practiceMaximum(lesson);
  }

  /**
   * Capture results for the current local-history checkpoint.
   * @param {boolean} completed Whether the whole attempt was completed.
   * @returns {object} Score and numeric timing observations for the played portion.
   */
  function historySnapshot(completed) {
    const current = playback.currentTime(position);
    if (performance) {
      const { points, maximum } = performance.score();
      return { points, maximum, timing: performance.timingSnapshot(completed ? Infinity : current) };
    }
    const next = lesson.notes[index];
    const target = next && next.time <= current ? next : null;
    return { points: attemptScore.points, maximum: maximumScore, timing: attemptScore.timingSnapshot(target) };
  }

  /**
   * Identify a comparable catalog record for the current tempo and arrangement.
   * @returns {string|null} Storage key, or null for imported audio.
   */
  function recordKey() {
    if (!lesson.recordKey) return null;
    return JSON.stringify([...lesson.recordKey, playbackSpeed(), maximumScore]);
  }

  /**
   * Compare the portable record with any score saved before local files had content-derived IDs.
   * @param {string} key Current record key.
   * @returns {number} Highest saved score, or -1 for a new exercise.
   */
  function savedBestScore(key) {
    const saved = preferences.bestScores[key];
    let points = Number.isInteger(saved) ? saved : -1;
    if (lesson.legacyRecordKey) {
      const legacy = JSON.stringify([...lesson.legacyRecordKey, playbackSpeed(), maximumScore]);
      const legacyPoints = preferences.bestScores[legacy];
      if (Number.isInteger(legacyPoints)) points = Math.max(points, legacyPoints);
    }
    return points;
  }

  /** Refresh the visible best score, or the previous round of a repeating passage. */
  function refreshBestScore() {
    const key = recordKey();
    ui.bestScore.hidden = key === null && completedRounds === 0;
    if (key === null) {
      if (completedRounds > 0) ui.bestScore.textContent = text("passage_round", completedRounds + 1, previousRound);
      return;
    }
    const tempo = playbackSpeed() + "x";
    const points = savedBestScore(key);
    if (points < 0 || !Number.isInteger(points)) {
      ui.bestScore.textContent = text("no_score", tempo);
      return;
    }
    const { score, icon, medal } = describeScore(points, maximumScore);
    ui.bestScore.textContent = text("best_score", tempo, score);
    if (medal) ui.bestScore.textContent += " · " + icon + " " + medal;
  }

  /**
   * Save a completed score if it improves the record for this arrangement and tempo.
   * @param {number} points Points earned by the completed attempt.
   * @returns {boolean} Whether the attempt set a new record.
   */
  function savePracticeRecord(points) {
    const key = recordKey();
    if (maximumScore <= 0 || key === null || points <= savedBestScore(key)) return false;
    preferences.bestScores[key] = points;
    savePreferences(preferences);
    refreshBestScore();
    return true;
  }

  /**
   * Capture prior awards and personal records before the current result can change them.
   * @param {string|undefined} attemptId finished attempt in the history store
   * @returns {object} the immediately prior awards and asynchronous evidence for the result
   */
  function resultAwardsBeforeSave(attemptId) {
    const known = earnedBadges();
    const evidence = attemptId ? Promise.all([history.exportAttempts(), exportBestScores({ ...preferences.bestScores })]) : null;
    return { attemptId, known, evidence };
  }

  /**
   * Save a completed guided record and show the score, medal and newly earned stickers.
   * @param {string|undefined} attemptId finished guided attempt
   */
  function showPracticeResult(attemptId) {
    if (maximumScore <= 0) return;
    const points = attemptScore.points;
    const awards = resultAwardsBeforeSave(attemptId);
    const record = savePracticeRecord(points);
    const returnToCourse = prepareIntroResult(points, maximumScore);
    const { score, icon, medal } = describeScore(points, maximumScore);
    ui.resultMedal.textContent = icon;
    ui.resultMedal.hidden = !icon;
    ui.resultScore.textContent = score + " · " + playbackSpeed() + "x";
    if (medal) ui.resultScore.textContent += " · " + medal;
    ui.guidedSummary.textContent = attemptScore.timingReport(null, !usesDirectInput());
    ui.resultRecord.hidden = !record;
    ui.guidedAdaptive.hidden = !lesson.adaptive && !lesson.retest;
    ui.guidedAdaptive.textContent = text(lesson.adaptive ? "adaptive_retest" : "adaptive_view");
    if (returnToCourse) ui.practiceResult.addEventListener("close", returnToCourse, { once: true });
    showResultBadgeStickers(ui.practiceResult, awards, earnedBadges());
    ui.practiceResult.showModal();
  }

  /** Reflect the selected input on the accessible toggle buttons. */
  function refreshPracticeInput() {
    ui.microphoneInput.setAttribute("aria-pressed", String(practiceInput() === "microphone"));
    ui.screenInput.setAttribute("aria-pressed", String(practiceInput() === "keyboard"));
    ui.midiInput.setAttribute("aria-pressed", String(usesMidi()));
    inputCheck.refresh();
    sheetView.refresh();
  }

  /**
   * Select one practice input, persist it and stop any practice session using
   * the other input. Selecting the active button leaves the lesson untouched.
   *
   * @param {string} input One of "keyboard", "microphone" or "midi".
   */
  function selectPracticeInput(input) {
    if (input === practiceInput()) return;
    preferences.practiceInput = input;
    savePreferences(preferences);
    refreshPracticeInput();
    if (practiceStarted || state === "starting" || state === "paused") reset();
  }

  /**
   * Apply and persist the practice style and start a fresh attempt on the next play.
   * @param {boolean} continuous Whether to play at tempo without stopping.
   */
  function selectPracticeStyle(continuous) {
    const changed = continuous !== (preferences.continuousPractice === true);
    preferences.continuousPractice = continuous;
    ui.guidedPractice.setAttribute("aria-pressed", String(!continuous));
    ui.continuousPractice.setAttribute("aria-pressed", String(continuous));
    if (!changed) return;
    savePreferences(preferences);
    if (lesson) reset();
  }

  selectPracticeStyle(preferences.continuousPractice === true);
  ui.guidedPractice.addEventListener("click", /** Select guided practice. */ () => selectPracticeStyle(false));
  ui.continuousPractice.addEventListener("click", /** Select continuous practice. */ () => selectPracticeStyle(true));
  ui.play.addEventListener("click", toggle);
  ui.preview.addEventListener("click", togglePreview);
  ui.reset.addEventListener("click", reset);
  if (Array.from(ui.speed.options).some(
    /** Match a speed option against the persisted multiplier. */ option => option.value === preferences.speed)) {
    ui.speed.value = preferences.speed;
  }
  ui.speed.addEventListener("change",
    /** Persist tempo and reset guided attempts so each score uses a single tempo. */ () => {
    preferences.speed = ui.speed.value;
    savePreferences(preferences);
    if (!lesson) return;
    refreshBestScore();
    if (!isPreview()) {
      reset();
      return;
    }

    metronome.cancel();
    const end = playback.getSegment()?.end;
    position = playback.currentTime(position);
    playback.stopSegment();
    if (end !== undefined) playUntil(end);
  });
  refreshPracticeInput();
  ui.microphoneInput.addEventListener("click", /** Select microphone input for practice. */ () => selectPracticeInput("microphone"));
  ui.screenInput.addEventListener("click", /** Select screen input for practice. */ () => selectPracticeInput("keyboard"));
  const intro = bindIntroLessons(ui,
    /** Load the course score and start practice in the selected mode. */ async (id, continuous) => {
      selectPracticeStyle(continuous);
      if (await openIntroExercise(id)) {
        if (lesson.course?.assessment === "duet" && continuous && !usesDirectInput()) {
          intro.open("intro_duet_input");
          return;
        }
        await toggle();
      }
    },
    /** Load local history for course medals, including imported attempts. */ () => history.exportAttempts(), getContext);
  const { openAdaptive, openIntroExercise } = bindLessonLibrary({
    ui, preferences, getContext, setLesson, reset, pause: pauseLesson,
    /** Return the score currently owned by the lesson controller. */
    readLesson: () => lesson,
    setFingering
  });
  /** Apply the historical input and practice style so a retest remains comparable. */
  function startAdaptive(plan, tempo, focus) {
    return openAdaptive(plan, focus, /** Update normal settings to match this exercise. */ () => {
      preferences.speed = ui.speed.value = String(tempo);
      selectPracticeInput(plan.source.input === "screen" ? "keyboard" : plan.source.input);
      selectPracticeStyle(plan.source.mode === "continuous");
      savePreferences(preferences);
      setSettingsOpen(false);
    });
  }

  const openPracticeData = bindPracticeHistoryTransfer(ui, history, preferences, refreshBestScore, pauseLesson, startAdaptive);
  /** Continue from a focused result to a retest, or inspect a completed retest in the report. */
  async function followAdaptiveResult() {
    if (lesson.adaptive) {
      const plan = lesson.plan;
      if (!(await startAdaptive(plan, plan.source.tempo, false))) ui.status.textContent = text("adaptive_unavailable");
    } else {
      if (ui.performanceResult.open) ui.performanceResult.close();
      if (ui.practiceResult.open) ui.practiceResult.close();
      openPracticeData(lesson.retest);
    }
  }

  ui.guidedAdaptive.addEventListener("click", followAdaptiveResult);
  ui.performanceAdaptive.addEventListener("click", followAdaptiveResult);
  ui.openIntroLessons.addEventListener("click", openIntro);
  ui.introReference.addEventListener("click", /** Pause practice while showing the relevant reference. */ () => {
    suspendLesson();
    intro.showReference(lesson.recordKey[0]);
  });

  /** Pause playback and move from the current menu or result to the course overview. */
  function openIntro() {
    suspendLesson();
    setSettingsOpen(false);
    if (ui.practiceResult.open) ui.practiceResult.close();
    if (ui.performanceResult.open) ui.performanceResult.close();
    intro.open();
  }

  /**
   * Save completed course progress and defer navigation until the result is dismissed.
   * @param {number} points score computed by that mode
   * @param {number} maximum total score available
   * @param {object} [timing] completed timed-attempt observations
   * @returns {function(): void|undefined} action to run when the result closes
   */
  function prepareIntroResult(points, maximum, timing) {
    const course = lesson.course;
    if (!course) return undefined;
    if (course.preparation || (course.checks && !course.assessment) || (course.assessment === "duet" && !timing)) {
      return /** Return to the exercise choices after a rehearsal. */ () => intro.returnToPractice(course.courseId, !course.preparation);
    }
    const passed = coursePassed(course, points, maximum, timing, usesDirectInput());
    let message;
    if (!passed) message = describeScore(points, maximum).medal ? "intro_practice_retry" : "intro_bronze_required";
    if (passed && course.requireAllChecks) {
      intro.complete(course.id);
      const progress = readIntroProgress();
      if (course.checks.every(/** Confirm that the passed checks include each clef. */
        track => progress[track.id]?.done)) intro.complete(course.courseId);
    } else if (passed) {
      intro.complete(course.courseId);
    }
    return intro.finishAttempt(course, passed, message, timing);
  }

  bindLessonTour(ui, suspendLesson, setSettingsOpen);
  const tourStarted = ui.lessonTour.open;
  if (!tourStarted) intro.inviteIfUnseen(true);
  ui.lessonTour.addEventListener("close", /** Continue with the selected onboarding destination. */ () => {
    if (ui.lessonTour.returnValue === "lessons") intro.openFromTour();
    else if (tourStarted) intro.inviteIfUnseen(false);
  });
  requestAnimationFrame(tick);
}
