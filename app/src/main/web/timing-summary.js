import { text } from "./translations.js";
import { noteName } from "./audio.js";

export const ON_TIME_SECONDS = 0.1;
export const BEGINNER_ON_TIME_SECONDS = 0.15;
export const TIMING_EPSILON = 1e-9;
const MAX_EXAMPLES = 5;

/** Accumulate a bounded timing report shared by both practice styles. */
export class TimingSummary {
  #onTime = 0;
  #early = 0;
  #late = 0;
  #missed = 0;
  #examples = [];
  #attacks = [];

  #onTimeSeconds;

  /**
   * Set the inclusive timing tolerance for this report.
   * @param {number} [onTimeSeconds] Allowed early or late offset in real seconds.
   */
  constructor(onTimeSeconds = ON_TIME_SECONDS) {
    this.#onTimeSeconds = onTimeSeconds + TIMING_EPSILON;
  }

  /**
   * Record one assessed written pitch and retain its location if timing differed.
   * @param {number} time Onset in original-tempo seconds.
   * @param {number} midi Written MIDI pitch.
   * @param {?number} offset Attack offset in real seconds, or null if undetected.
   */
  add(time, midi, offset) {
    this.#attacks.push([Math.round(time * 1000), midi, offset === null ? null : Math.round(offset * 1000)]);
    let issue;
    if (offset === null) {
      this.#missed++;
      issue = text("timing_missed");
    } else if (offset < -this.#onTimeSeconds) {
      this.#early++;
      issue = text("timing_early", Math.round(-offset * 1000));
    } else if (offset > this.#onTimeSeconds) {
      this.#late++;
      issue = text("timing_late", Math.round(offset * 1000));
    } else {
      this.#onTime++;
      return;
    }
    if (this.#examples.length < MAX_EXAMPLES) this.#examples.push(time.toFixed(1) + " s: " + noteName(midi) + " " + issue);
  }

  /**
   * Return numeric observations for local history.
   * @param {number[][]} extraAttacks Unmatched attacks as [score milliseconds, MIDI pitch].
   * @param {TimingSummary} [pending] Observed pitches from a target still in progress.
   * @returns {object} Counts and [score milliseconds, MIDI pitch, timing offset milliseconds or null] rows.
   */
  snapshot(extraAttacks, pending = new TimingSummary()) {
    const onTime = this.#onTime + pending.#onTime;
    const early = this.#early + pending.#early;
    const late = this.#late + pending.#late;
    const missed = this.#missed + pending.#missed;
    return {
      onTime, early, late, missed, assessed: onTime + early + late + missed,
      extra: extraAttacks.length, extraAttacks,
      attacks: [...this.#attacks, ...pending.#attacks]
    };
  }

  /**
   * Format the common analysis, including any already assessed pending pitches.
   * @param {number} extra Attacks without a matching written pitch.
   * @param {boolean} microphone Whether the timing is based on microphone estimates.
   * @param {TimingSummary} [pending] Separate snapshot of the current in-progress target.
   * @returns {string} Localized counts and example locations.
   */
  report(extra, microphone, pending = new TimingSummary()) {
    const onTime = this.#onTime + pending.#onTime;
    const early = this.#early + pending.#early;
    const late = this.#late + pending.#late;
    const missed = this.#missed + pending.#missed;
    const assessed = onTime + early + late + missed;
    const examples = [...this.#examples, ...pending.#examples].slice(0, MAX_EXAMPLES);
    let summary = text("timing_totals", onTime, assessed, early, late, missed, extra);
    if (examples.length) summary += "\n\n" + examples.join("\n");
    if (microphone) summary += "\n\n" + text("timing_microphone_note");
    return summary;
  }
}
