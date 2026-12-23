import { resumeLessonAudio } from "./audio-startup.js";
import { createMicrophoneCapture } from "./microphone.js";

/**
 * Own one lesson's practice input lifecycle. Both the capture layer and the
 * startup flow check the same generation so a canceled permission request
 * cannot attach input to a later session.
 */
export class PracticeSession {
  #generation = 0;
  #capture;

  /**
   * Create the session's capture pipeline without requesting permission.
   * @param {object} options Input dependencies supplied by the lesson controller.
   * @param {object|undefined} options.nativeMicrophone Optional native microphone bridge.
   * @param {function} options.readLesson Reads the current score and its input requirements.
   * @param {function} options.onUnavailable Handles loss of active native capture.
   */
  constructor({ nativeMicrophone, readLesson, onUnavailable }) {
    this.#capture = createMicrophoneCapture({
      nativeMicrophone,
      readLesson,
      onUnavailable,
      /** Report whether this permission attempt may still attach its stream. */
      isCurrentRequest: id => id === this.#generation
    });
  }

  /**
   * Resume audio and prepare the chosen input. Check visibility after
   * permission resolves because the permission UI can briefly hide the page.
   * @param {object} options Dependencies specific to this startup attempt.
   * @param {function(): AudioContext} options.getContext Returns the shared audio context.
   * @param {boolean} options.screenInput Whether microphone capture should be skipped.
   * @param {boolean} [options.continuous=false] Whether to detect attacks throughout a timed attempt.
   * @param {function(): Promise<void>} [options.openMidi] Opens the selected MIDI input.
   * @param {function(): boolean} options.isHidden Reads the lesson page visibility.
   * @returns {Promise<object>} Result with status and, on failure, the original error.
   */
  async prepare({ getContext, screenInput, continuous = false, openMidi, isHidden }) {
    const id = ++this.#generation;
    try {
      const audio = getContext();
      await Promise.all([resumeLessonAudio(audio), openMidi?.()]);
      if (id !== this.#generation) return { status: "cancelled" };

      if (!screenInput) await this.#capture.open(audio, id, continuous);
      if (id !== this.#generation) return { status: "cancelled" };

      if (isHidden()) {
        this.cancel();
        return { status: "hidden" };
      }
      return { status: "ready" };
    } catch (error) {
      if (id !== this.#generation) return { status: "cancelled" };

      this.cancel();
      return { status: "failed", error };
    }
  }

  /**
   * Invalidate pending startup before releasing the microphone. Late browser
   * streams are stopped by the capture layer without touching current input.
   */
  cancel() {
    this.#generation++;
    this.#capture.stop();
  }

  /**
   * Update PCM history before running detection on the active input.
   * @returns {boolean} Whether the capture provided samples.
   */
  readMicrophoneSamples() {
    return this.#capture.readMicrophoneSamples();
  }

  /**
   * Measure the current single-note input frame.
   * @returns {object} Detected MIDI pitch, if any, and RMS level.
   */
  detectPitch() {
    return this.#capture.detectPitch();
  }

  /**
   * Measure the two pitches expected in the current score event.
   * @param {number} left Left-hand MIDI pitch.
   * @param {number} right Right-hand MIDI pitch.
   * @returns {object} Recognized pitches and RMS level.
   */
  detectPair(left, right) {
    return this.#capture.detectPair(left, right);
  }

  /**
   * Measure the expected chord pitches in the current input frame.
   * @param {Iterable<number>} expected MIDI pitches to measure.
   * @returns {Map<number, number>} Detected pitches and their levels.
   */
  detectChord(expected) {
    return this.#capture.detectChord(expected);
  }
}
