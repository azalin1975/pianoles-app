import { ON_TIME_SECONDS, TIMING_EPSILON, TimingSummary } from "./timing-summary.js";
import { targetPitches } from "./score-library.js";

const MATCH_SECONDS = 0.35;

/** Track fresh attacks against the written pitches of a continuous attempt. */
export class PerformanceAttempt {
  heldOnsets = new Map();
  #expected = [];
  #byPitch = new Map();
  #measured = new Map();
  #extra = [];
  #speed;
  #onTimeSeconds;
  #firstAttackTime;

  /**
   * Index the score by pitch so each strike can match at most one written onset.
   * @param {object[]} notes Ordered score events at the original tempo.
   * @param {number} speed Score seconds per real second.
   * @param {number} [onTimeSeconds] Symmetric allowance in real seconds for the selected level.
   */
  constructor(notes, speed, onTimeSeconds) {
    this.#speed = speed;
    this.#onTimeSeconds = onTimeSeconds ?? ON_TIME_SECONDS;
    this.#firstAttackTime = -(onTimeSeconds ?? 0) * speed;
    for (const note of notes) {
      for (const midi of new Set(targetPitches(note))) {
        const event = { time: note.time, midi, offset: null };
        this.#expected.push(event);
        if (!this.#byPitch.has(midi)) this.#byPitch.set(midi, { events: [], first: 0 });
        this.#byPitch.get(midi).events.push(event);
      }
    }
  }

  /**
   * Credit the nearest unmatched written onset of this pitch within the timing window.
   * @param {number} midi Struck MIDI pitch.
   * @param {number} position Current score position at the original tempo.
   */
  attack(midi, position) {
    this.heldOnsets.delete(midi);
    if (position < this.#firstAttackTime - TIMING_EPSILON) return;
    const track = this.#byPitch.get(midi);
    const window = MATCH_SECONDS * this.#speed;
    if (track) {
      while (track.first < track.events.length && track.events[track.first].time < position - window) {
        track.first++;
      }
      let nearest = -1;
      let distance = Infinity;
      for (let i = track.first; i < track.events.length; i++) {
        const event = track.events[i];
        if (event.time > position + window) break;
        const offset = Math.abs(position - event.time);
        if (offset < distance) {
          nearest = i;
          distance = offset;
        }
      }
      if (nearest >= 0) {
        const event = track.events[nearest];
        event.offset = (position - event.time) / this.#speed;
        if (Math.abs(event.offset) <= this.#onTimeSeconds + TIMING_EPSILON) this.heldOnsets.set(midi, event.time);
        track.first = nearest + 1;
        return;
      }
    }
    if (position < 0) return;
    this.#extra.push([Math.round(position * 1000), midi]);
  }

  /**
   * Measure pitches from nearby score events and detect fresh microphone attacks.
   * @param {object} input Active practice microphone session.
   * @param {object[]} notes Ordered score events.
   * @param {number} index First event at or past the current position.
   * @param {number} position Current score time in seconds.
   */
  sample(input, notes, index, position) {
    if (position < this.#firstAttackTime - TIMING_EPSILON || !input.readMicrophoneSamples()) return;
    const window = MATCH_SECONDS * this.#speed;
    const pitches = new Set();
    let first = index;
    while (first > 0 && notes[first - 1].time >= position - window) first--;
    for (let i = first; i < notes.length && notes[i].time <= position + window; i++) {
      for (const pitch of targetPitches(notes[i])) pitches.add(pitch);
    }
    for (const midi of this.#measured.keys()) pitches.add(midi);
    if (pitches.size < 2) {
      const { midi } = input.detectPitch();
      if (midi !== null && midi >= 21 && midi <= 108) pitches.add(midi);
    }
    const levels = input.detectChord([...pitches]);
    for (const [midi, level] of levels) {
      const previous = this.#measured.get(midi);
      if (previous === undefined || level > previous * 1.9) this.attack(midi, position);
    }
    for (const midi of this.heldOnsets.keys()) {
      if (!levels.has(midi)) this.heldOnsets.delete(midi);
    }
    this.#measured = levels;
  }

  /** @returns {boolean} Whether the learner played any note, including wrong or badly timed ones. */
  hasAttacks() {
    return this.#extra.length > 0 || this.#expected.some(/** Find a matched written onset. */ ({ offset }) => offset !== null);
  }

  /**
   * Calculate the final score using the proportion of written pitches played on time.
   * @returns {{points: number, maximum: number}} Timing credit and written pitch count.
   */
  score() {
    let points = 0;
    for (const { offset } of this.#expected) {
      if (offset !== null && Math.abs(offset) <= this.#onTimeSeconds + TIMING_EPSILON) points++;
    }
    return { points, maximum: this.#expected.length };
  }

  /**
   * Summarize timing and pitch errors with a few locations in the original score.
   * @param {boolean} microphone Whether detected attacks depend on microphone recognition.
   * @param {number} [position] Pause position, or infinity for a completed attempt.
   * @returns {string} Dutch feedback for the result dialog.
   */
  report(microphone, position = Infinity) {
    return this.#timing(position).report(this.#extra.length, microphone);
  }

  /**
   * Capture numeric timing observations without marking future notes missed.
   * @param {number} [position] Score position in seconds, or infinity for a finished attempt.
   * @returns {object} Counts and timing observations.
   */
  timingSnapshot(position = Infinity) {
    return this.#timing(position).snapshot(this.#extra.slice());
  }

  /**
   * Classify pitches that are already assessable at the given score position.
   * @param {number} position Score position in seconds at the original tempo.
   * @returns {TimingSummary} Timing of the played portion.
   */
  #timing(position) {
    const summary = new TimingSummary(this.#onTimeSeconds);
    for (const { time, midi, offset } of this.#expected) {
      if (time > position || (offset === null && time + MATCH_SECONDS * this.#speed >= position)) continue;
      summary.add(time, midi, offset);
    }
    return summary;
  }
}
