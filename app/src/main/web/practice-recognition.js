import { chordFrameProgress } from "./practice-targets.js";

const STABLE_FRAMES = 2;
const MELODY_ATTACK_RATIO = 2;
const CHORD_ATTACK_RATIO = 1.9;

/**
 * Track microphone attacks across detector frames and score events.
 * This class works with detector output and leaves capture, timing and
 * messages to their respective owners.
 */
export class PracticeRecognition {
  #lastPitch = null;
  #lastMelodyPitches = new Set();
  #stablePitch = null;
  #stableFrames = 0;
  #previousRms = 0;
  #acceptedPair = null;
  #heldPitches = new Set();
  #chordFrames = 0;
  #lastChordLevels = new Map();

  /** Clear recognition history before accepting input from a new session. */
  reset() {
    this.#lastPitch = null;
    this.#lastMelodyPitches.clear();
    this.#stablePitch = null;
    this.#stableFrames = 0;
    this.#previousRms = 0;
    this.#acceptedPair = null;
    this.#heldPitches.clear();
    this.#chordFrames = 0;
    this.#lastChordLevels.clear();
  }

  /** Reset the chord frame count while retaining held pitches across score events. */
  advance() {
    this.#chordFrames = 0;
  }

  /**
   * Check a stabilized melody or two-hand detection against the active event.
   * An amplitude jump can make a repeated pair count as a fresh attack.
   * @param {object} frame Detected MIDI pitches and RMS amplitude.
   * @param {object} target Note or two-hand target from the score.
   * @param {boolean} inWindow Whether the event can accept an attack now.
   * @param {function(number): void} [onAttack] Receives a newly detected pitch.
   * @returns {?object} Detected pitches and whether to accept or retry the event.
   */
  matchMelody({ pitches, rms }, target, inWindow, onAttack) {
    const pair = Boolean(target.left && target.right);
    const signature = pitches.length ? pitches.join(",") : null;
    const newAttack = this.#previousRms > 0 && rms > this.#previousRms * MELODY_ATTACK_RATIO;
    if (onAttack) {
      for (const midi of pitches) {
        if (!this.#lastMelodyPitches.has(midi) || (newAttack && signature === this.#stablePitch)) onAttack(midi);
      }
      this.#lastMelodyPitches = new Set(pitches);
    }
    if (signature !== this.#stablePitch || (signature !== null && newAttack)) {
      if (signature === this.#acceptedPair && newAttack) this.#acceptedPair = null;
      this.#stablePitch = signature;
      this.#stableFrames = 0;
    }
    this.#previousRms = rms;
    this.#stableFrames++;
    if (this.#stableFrames !== STABLE_FRAMES) return null;

    const matched = pair ? pitches.length === 2 : pitches[0] === target.midi;
    if (!matched) this.#acceptedPair = null;
    if (signature === null && this.#lastPitch === null) return null;
    this.#lastPitch = signature;

    const accepted = inWindow && matched && (!pair || signature !== this.#acceptedPair);
    if (accepted) this.#acceptedPair = pair ? signature : null;
    return { pitches, accepted, retry: inWindow && !matched && pitches.length > 0 };
  }

  /**
   * Include pitches from the previous event so the detector can observe their release.
   * @param {number[]} pitches MIDI pitches required by the current event.
   * @returns {Set<number>} Pitches to measure in the next frame.
   */
  pitchesToMeasure(pitches) {
    return new Set([...pitches, ...this.#heldPitches]);
  }

  /**
   * Accept a chord after the required pitches coexist in two successive frames.
   * A prior pitch stays blocked until it disappears or its level rises sharply.
   * @param {number[]} pitches Required MIDI pitches.
   * @param {Map<number, number>} levels Detector output indexed by MIDI pitch.
   * @param {boolean} inWindow Whether to count frames toward the current event.
   * @param {function(number): void} [onAttack] Receives a newly detected pitch.
   * @returns {?object} Missing pitches and whether the chord was accepted.
   */
  matchChord(pitches, levels, inWindow, onAttack) {
    for (const midi of this.#heldPitches) {
      const level = levels.get(midi);
      const previousLevel = this.#lastChordLevels.get(midi) ?? level;
      if (!level || level > CHORD_ATTACK_RATIO * previousLevel) this.#heldPitches.delete(midi);
    }
    if (onAttack) {
      for (const midi of pitches) {
        const level = levels.get(midi);
        const previous = this.#lastChordLevels.get(midi);
        if (level && (!previous || level > CHORD_ATTACK_RATIO * previous)) onAttack(midi);
      }
    }
    this.#lastChordLevels = levels;
    if (!inWindow) return null;

    const { frames, missing } = chordFrameProgress(pitches, levels, this.#heldPitches, this.#chordFrames);
    this.#chordFrames = frames;
    const accepted = frames >= STABLE_FRAMES;
    if (accepted) {
      for (const midi of pitches) this.#heldPitches.add(midi);
    }
    return { missing, accepted };
  }
}
