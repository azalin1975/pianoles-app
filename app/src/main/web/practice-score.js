import { text } from "./translations.js";
import { ON_TIME_SECONDS, TIMING_EPSILON, TimingSummary } from "./timing-summary.js";
import { targetPitches } from "./score-library.js";

export const BRONZE_MIN_PERCENT = 50;
export const EARLY_ATTACK_SECONDS = .150;
const LATE_ATTACK_SECONDS = .200;

/** Track timed pitch credit against the audio clock for one guided attempt. */
export class PracticeScore {
  heldOnsets = new Map();
  #credited = new Set();
  #onset = null;
  #pausedOffset = 0;
  #timing;
  #onTimeSeconds;
  #offsets = new Map();
  #guidedAttacks = [];
  #extra = [];
  points = 0;

  /**
   * Prepare guided scoring with an optional shared score and report window.
   * @param {number} [onTimeSeconds] Symmetric allowance for the selected level, in real seconds.
   */
  constructor(onTimeSeconds) {
    this.#onTimeSeconds = onTimeSeconds;
    this.#timing = new TimingSummary(onTimeSeconds);
  }

  /**
   * Arm the current target at its scheduled audio time or resume a held gate.
   * @param {number} now Current audio clock in seconds.
   * @param {number|undefined} onset Scheduled end of the segment leading to the target.
   */
  resume(now, onset) {
    this.#onset = onset ?? now - this.#pausedOffset;
  }

  /**
   * Freeze the timing of a waiting target while transport is paused.
   * @param {number} now Current audio clock in seconds.
   */
  pause(now) {
    if (this.#onset !== null) this.#pausedOffset = now - this.#onset;
    this.#onset = null;
  }

  /**
   * Credit one expected pitch for a fresh attack in the real-time window.
   * @param {number} midi Detected or touched pitch.
   * @param {object} target Current score event.
   * @param {number} now Attack time on the audio clock in seconds.
   * @param {number} [position] Score time in seconds for unmatched attacks.
   */
  attack(midi, target, now, position = target?.time) {
    this.heldOnsets.delete(midi);
    if (this.#onset === null) return;
    if (!target || !targetPitches(target).includes(midi)) {
      this.#extra.push([Math.round((position ?? 0) * 1000), midi]);
      return;
    }
    const offset = now - this.#onset;
    this.#guidedAttacks.push([Math.round(target.time * 1000), midi, Math.round(offset * 1000)]);
    if (Math.abs(offset) <= (this.#onTimeSeconds ?? ON_TIME_SECONDS) + TIMING_EPSILON) this.heldOnsets.set(midi, target.time);
    const previous = this.#offsets.get(midi);
    if (previous === undefined || Math.abs(offset) < Math.abs(previous)) this.#offsets.set(midi, offset);
    const early = this.#onTimeSeconds ?? EARLY_ATTACK_SECONDS;
    const late = this.#onTimeSeconds ?? LATE_ATTACK_SECONDS;
    if (offset < -early - TIMING_EPSILON || offset > late + TIMING_EPSILON) return;
    this.#credited.add(midi);
  }

  /**
   * Commit the target's points and timing observations.
   * @param {object} target Accepted event at its original score position.
   */
  advance(target) {
    for (const midi of new Set(targetPitches(target))) {
      this.#timing.add(target.time, midi, this.#offsets.get(midi) ?? null);
    }
    this.#offsets.clear();
    this.points += this.#credited.size;
    this.#credited.clear();
    this.#onset = null;
    this.#pausedOffset = 0;
  }
  /**
   * Format the timing analysis, optionally including an in-progress target at a pause.
   * @param {?object} target Current target, if its onset has been reached.
   * @param {boolean} microphone Whether detected attacks came from audio.
   * @returns {string} Localized timing analysis.
   */
  timingReport(target, microphone) {
    return this.#timing.report(this.#extra.length, microphone, this.#pendingTiming(target));
  }

  /**
   * Capture assessed notes and optional in-progress observations for history.
   * @param {?object} target Target already reached, if any.
   * @returns {object} Numeric timing data and individual matching attacks as
   * [target milliseconds, MIDI pitch, offset milliseconds] in detection order.
   */
  timingSnapshot(target) {
    const snapshot = this.#timing.snapshot(this.#extra.slice(), this.#pendingTiming(target));
    return { ...snapshot, guidedAttacks: this.#guidedAttacks.slice() };
  }

  /**
   * Assess recorded pitches at a gate without treating unplayed pitches as missed.
   * @param {?object} target Current target if its onset has been reached.
   * @returns {TimingSummary} Snapshot of the current gate.
   */
  #pendingTiming(target) {
    const pending = new TimingSummary(this.#onTimeSeconds);
    if (target) {
      for (const midi of new Set(targetPitches(target))) {
        const offset = this.#offsets.get(midi);
        if (offset !== undefined) pending.add(target.time, midi, offset);
      }
    }
    return pending;
  }

}

/**
 * Count one possible point per required pitch at each target.
 * @param {object} lesson Prepared practice events.
 * @returns {number} Maximum score for the lesson.
 */
export function practiceMaximum(lesson) {
  let maximum = 0;
  for (const target of lesson.notes) maximum += new Set(targetPitches(target)).size;
  return maximum;
}

/**
 * Format a score and resolve its medal for the record and the result dialog.
 * @param {number} points Earned points.
 * @param {number} maximum Positive number of possible points.
 * @returns {{score: string, icon: string, medal: string}} Score and optional medal details.
 */
export function describeScore(points, maximum) {
  const percent = Math.floor(100 * points / maximum);
  const score = points + "/" + maximum + " (" + percent + "%)";
  if (percent === 100) return { score, icon: "🥇", medal: text("gold") };
  if (percent >= 75) return { score, icon: "🥈", medal: text("silver") };
  if (percent >= BRONZE_MIN_PERCENT) return { score, icon: "🥉", medal: text("bronze") };
  return { score, icon: "", medal: "" };
}
