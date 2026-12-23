const NOTES_TO_CONFIRM = 3;
const VISIBLE_NOTES = 8;
const HINT_DELAY_SECONDS = 6;
const UNCLEAR_SECONDS = 1;
const MAXIMUM_FRAME_SECONDS = 0.1;
const AUDIBLE_RMS = 0.01;

/**
 * Track what one input check recognizes and decide which advice fits.
 * Times are seconds on any monotonic clock. NativeInputCheck.java applies the
 * same limits, so change both classes together.
 */
export class InputCheckProgress {
  #input;
  #count = 0;
  #lastActivity;
  #lastFrame;
  #unclearSeconds = 0;

  /**
   * Begin a check once the input is ready to deliver notes.
   * @param {string} input Either "microphone" or "midi".
   * @param {number} now Current time in seconds.
   */
  constructor(input, now) {
    this.#input = input;
    this.#lastActivity = now;
    this.#lastFrame = now;
    this.notes = [];
  }

  /**
   * Record one recognized attack and restart the wait for advice.
   * @param {number} midi Recognized MIDI pitch.
   * @param {number} now Current time in seconds.
   */
  addNote(midi, now) {
    this.notes = [...this.notes, midi].slice(-VISIBLE_NOTES);
    this.#count++;
    this.#lastActivity = now;
    this.#unclearSeconds = 0;
  }

  /**
   * Measure how long the microphone hears sound without a recognizable pitch.
   * Cap each step so a stalled page cannot count as a long unclear sound.
   * @param {boolean} recognized Whether this frame contains a pitch.
   * @param {number} rms Frame amplitude from 0 to 1.
   * @param {number} now Current time in seconds.
   */
  hearFrame(recognized, rms, now) {
    const elapsed = Math.min(MAXIMUM_FRAME_SECONDS, now - this.#lastFrame);
    this.#lastFrame = now;
    if (!recognized && rms >= AUDIBLE_RMS) this.#unclearSeconds += elapsed;
  }

  /**
   * Choose the translation key for the current instruction or advice.
   * @param {number} now Current time in seconds.
   * @returns {string} Shared translation key.
   */
  messageKey(now) {
    if (this.#count >= NOTES_TO_CONFIRM) return "input_check_ready_" + this.#input;
    if (now - this.#lastActivity >= HINT_DELAY_SECONDS) {
      if (this.#input === "midi") return "input_check_silent_midi";
      if (this.#unclearSeconds >= UNCLEAR_SECONDS) return "input_check_unclear";
      return "input_check_silent_microphone";
    }
    if (this.#count > 0) return "input_check_more";
    return "input_check_play_" + this.#input;
  }
}
