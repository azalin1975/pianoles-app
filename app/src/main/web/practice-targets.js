/**
 * Count consecutive frames containing all pitches of the current chord.
 * A pitch still held from the preceding target cannot count as a new attack.
 *
 * @param {number[]} pitches MIDI pitches required together.
 * @param {Map} levels Pitches detected in the current analysis frame.
 * @param {Set} held Pitches already accepted and not released or struck again.
 * @param {number} previousFrames Number of complete consecutive frames so far.
 * @returns {{frames: number, missing: number[]}} Progress and pitches to show.
 */
export function chordFrameProgress(pitches, levels, held, previousFrames) {
  const missing = pitches.filter(
    /** Identify requested pitches that are absent or still held from the prior chord. */ midi => !levels.has(midi) || held.has(midi));
  if (missing.length) return { frames: 0, missing };
  return { frames: previousFrames + 1, missing };
}

/**
 * Check a screen-key chord in a single instant. Each required pitch must
 * still be pressed, belong to the current target and meet the minimum hold.
 * All times are measured in real seconds, independent of the lesson tempo.
 *
 * @param {number[]} pitches Required MIDI pitches.
 * @param {Iterable<object>} presses Active pointer presses.
 * @param {object} target The exact score event being attempted.
 * @param {number} now Current audio clock time.
 * @param {number} minimumHold Required overlap in seconds.
 * @returns {boolean} Whether the complete chord has been held long enough.
 */
export function screenTargetHeld(pitches, presses, target, now, minimumHold) {
  const held = new Set();
  for (const press of presses) {
    if (press.target === target && now - press.startedAt >= minimumHold) held.add(press.midi);
  }
  return pitches.every(/** Check whether the current target has an eligible press for this pitch. */ midi => held.has(midi));
}
