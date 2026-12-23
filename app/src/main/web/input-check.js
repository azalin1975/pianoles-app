import { noteName } from "./audio.js";
import { InputCheckProgress } from "./input-check-progress.js";
import { MidiInput } from "./midi-input.js";
import { PracticeRecognition } from "./practice-recognition.js";
import { PracticeSession } from "./practice-session.js";
import { text } from "./translations.js";

const MILLISECONDS_PER_SECOND = 1000;

/** Read the monotonic page clock in seconds. */
function currentSeconds() {
  return performance.now() / MILLISECONDS_PER_SECOND;
}

/**
 * Translate a startup failure into advice that applies outside a lesson.
 * @param {Error} error Failure reported while opening the input.
 * @returns {string} Shared translation key.
 */
function startErrorKey(error) {
  if (error.message === "midi_no_device") return "midi_not_detected";
  if (error.message.startsWith("midi_")) return error.message;
  if (error.message === "audio-start-timeout") return "audio_start_error";
  if (error.message === "denied" || error.name === "NotAllowedError") return "browser_microphone_permission";
  return "microphone_error_details";
}

/**
 * Bind the dialog that shows which notes the selected input delivers.
 * The check owns its capture and MIDI port, records nothing and leaves scores
 * and practice history untouched.
 * @param {object} options Lesson dependencies.
 * @param {object} options.ui Page elements indexed by ID.
 * @param {object|undefined} options.nativeMicrophone Optional native microphone bridge.
 * @param {function(): AudioContext} options.getContext Returns the shared audio context.
 * @param {function(): string} options.readInput Returns the selected practice input.
 * @param {function(): void} options.pauseLesson Releases the lesson's own input and playback.
 * @returns {{refresh: function(): void}} Synchronizes the check with the selected input.
 */
export function bindInputCheck({ ui, nativeMicrophone, getContext, readInput, pauseLesson }) {
  const recognition = new PracticeRecognition();
  const midiInput = new MidiInput();
  const capture = new PracticeSession({
    nativeMicrophone,
    /** Request only the single-note detector, independent of the open piece. */
    readLesson: () => ({}),
    /** Offer a new attempt when native capture stops. */
    onUnavailable: () => fail("microphone_error_details")
  });
  let progress;
  let attempt = 0;

  /**
   * Update the live status only when its text changes, to avoid repeated announcements.
   * @param {string} key Shared translation key.
   */
  function showStatus(key) {
    const message = text(key);
    if (ui.inputCheckStatus.textContent !== message) ui.inputCheckStatus.textContent = message;
  }

  /** Render the latest note prominently, followed by the recent sequence. */
  function showNotes() {
    const names = (progress?.notes ?? []).map(noteName);
    ui.inputCheckNote.textContent = names.at(-1) ?? "–";
    ui.inputCheckNotes.textContent = names.length ? text("heard_notes", names.join(" · ")) : "";
  }

  /** Release the input and invalidate pending startup and animation callbacks. */
  function stop() {
    attempt++;
    progress = undefined;
    capture.cancel();
    midiInput.close();
  }

  /**
   * Stop the attempt while leaving its reason and a retry action visible.
   * @param {string} key Shared translation key.
   */
  function fail(key) {
    stop();
    showStatus(key);
    ui.inputCheckRetry.hidden = false;
  }

  /**
   * Record a recognized attack and show it immediately.
   * @param {number} midi Recognized MIDI pitch.
   */
  function addNote(midi) {
    if (!progress) return;
    progress.addNote(midi, currentSeconds());
    showNotes();
  }

  /** Sample the microphone with the recognition rules used for single notes in practice. */
  function readMicrophone() {
    if (!capture.readMicrophoneSamples()) return;
    const { midi, rms } = capture.detectPitch();
    const pitches = midi === null ? [] : [midi];
    progress.hearFrame(midi !== null, rms, currentSeconds());
    const result = recognition.matchMelody({ pitches, rms }, {}, false);
    if (result?.pitches.length) addNote(result.pitches[0]);
  }

  /**
   * Refresh the advice until this attempt ends.
   * @param {number} id Attempt that scheduled the frame.
   * @param {string} input Input used by the attempt.
   */
  function update(id, input) {
    if (id !== attempt) return;
    if (input === "microphone") readMicrophone();
    // Reading can end the attempt when native capture has stopped.
    if (id !== attempt) return;
    showStatus(progress.messageKey(currentSeconds()));
    requestAnimationFrame(/** Continue this attempt on the next frame. */ () => update(id, input));
  }

  /** Open MIDI and restart the check when an unplugged keyboard returns. */
  function openMidi() {
    return midiInput.open(
      /** Show each key press and ignore its release. */ (_channel, midi, pressed) => {
        if (pressed) addNote(midi);
      },
      /** Explain the lost connection before watching for the keyboard. */ watchForReconnect => {
        fail("midi_disconnected");
        watchForReconnect(start);
      });
  }

  /** Open the selected input and begin a fresh check. */
  async function start() {
    const input = readInput();
    const midi = input === "midi";
    stop();
    recognition.reset();
    const id = attempt;
    ui.inputCheckRetry.hidden = true;
    ui.inputCheckInput.textContent = text(midi ? "midi" : "microphone");
    showNotes();
    showStatus(midi ? "midi_connecting" : "allow_microphone_access_to_start");
    const result = await capture.prepare({
      getContext,
      screenInput: midi,
      openMidi: midi ? openMidi : undefined,
      /** Read visibility after a permission prompt closes. */
      isHidden: () => document.hidden
    });
    if (id !== attempt || result.status === "cancelled") return;
    if (result.status !== "ready") {
      fail(result.status === "hidden" ? "open_the_app_to_resume_practice" : startErrorKey(result.error));
      return;
    }
    progress = new InputCheckProgress(input, currentSeconds());
    update(id, input);
  }

  /** Match the action and any running check to a changed input choice. */
  function refresh() {
    const available = readInput() !== "keyboard";
    ui.openInputCheck.hidden = !available;
    if (!ui.inputCheck.open) return;
    if (available) start();
    else ui.inputCheck.close();
  }

  /** Close a running check when the page is hidden; permission prompts may hide it during startup. */
  function closeWhenHidden() {
    if (document.hidden && progress) ui.inputCheck.close();
  }

  ui.openInputCheck.addEventListener("click", /** Pause the lesson and start listening. */ () => {
    pauseLesson();
    ui.inputCheck.showModal();
    start();
  });
  ui.inputCheckRetry.addEventListener("click", /** Repeat a failed attempt and keep keyboard focus in the dialog. */ () => {
    ui.inputCheckClose.focus();
    start();
  });
  ui.inputCheck.addEventListener("close", stop);
  document.addEventListener("visibilitychange", closeWhenHidden);
  window.addEventListener("pagehide", /** Release the input when leaving the page. */ () => ui.inputCheck.close());
  return { refresh };
}
