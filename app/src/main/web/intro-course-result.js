import { BRONZE_MIN_PERCENT } from "./practice-score.js";

const DUET_STARTS_MS = [0, 4000];
const DUET_BEAT_WINDOW_MS = 200;
const DUET_HAND_GAP_MS = 200;

/**
 * Evaluate the course checkpoint separately from ordinary score percentages.
 * @param {object} course metadata for the active course score
 * @param {number} points earned timing or guided points
 * @param {number} maximum number of expected pitches
 * @param {object|undefined} timing completed timed-attempt observations
 * @param {boolean} directInput whether screen keys or MIDI recorded the attacks
 * @returns {boolean} whether the learner demonstrated the lesson's objective
 */
export function coursePassed(course, points, maximum, timing, directInput) {
  if (maximum <= 0 || 100 * points < BRONZE_MIN_PERCENT * maximum) return false;
  // The unassisted reading score is the assessment; guided rehearsal has no timed result.
  if (course.assessment === "sight") return Boolean(timing);
  if (course.assessment === "duet") {
    return directInput && duetEntries(timing).includes(true);
  }
  return !course.checks;
}

/**
 * Report each joint entry in score order for both completion and learner feedback.
 * @param {object|undefined} timing completed attempt observations
 * @returns {boolean[]} whether each of the two written entries was played together
 */
export function duetEntries(timing) {
  const attacks = timing?.attacks ?? [];
  return DUET_STARTS_MS.map(
    /** Evaluate both hands at one of the written entries. */ onset => jointAttack(attacks, onset));
}

/**
 * Verify that the bass and melody land together and close to the downbeat.
 * @param {number[][]} attacks timed attempts in score milliseconds, pitch and real offset milliseconds
 * @param {number} onset score position of the written chord in milliseconds
 * @returns {boolean} whether the required two pitches started on time and together
 */
function jointAttack(attacks, onset) {
  const pair = attacks.filter(/** Collect the two written notes on this downbeat. */ row => row[0] === onset);
  return pair.length === 2 && pair.every(
    /** Require each attack to land within the beginner timing window. */ row => row[2] != null && Math.abs(row[2]) <= DUET_BEAT_WINDOW_MS)
    && Math.abs(pair[0][2] - pair[1][2]) <= DUET_HAND_GAP_MS;
}
