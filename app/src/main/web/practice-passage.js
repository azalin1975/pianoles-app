import { excerptScore } from "./adaptive-score.js";
import { text } from "./translations.js";

const WHOLE_PIECE_LAYOUTS = ["one", "two", "full"];
const ATTACK_FIELD = 7;

/**
 * List the bars a learner can choose from. All whole-piece arrangements share the same bars.
 * @param {object|undefined} score Loaded catalog score.
 * @returns {number[]} Printed bar numbers in score order, empty without notation.
 */
export function passageBars(score) {
  const measures = score?.sheetMusic?.layouts.one?.measures ?? [];
  return measures.map(/** Read the printed bar number. */ ([number]) => number);
}

/**
 * Find where the notes of a bar begin. Some performed attacks are rounded or
 * played up to a tenth of a second before their written barline. Cutting at the
 * barline would drop such a downbeat and add the downbeat of the bar that follows
 * the passage. Every arrangement is checked, so the melody, the accompaniment and
 * all hand modes are cut at the same moment.
 * @param {object} score Loaded catalog score with notation.
 * @param {number} index Zero-based bar index.
 * @returns {number} First onset or barline in score centiseconds, never before the piece starts.
 */
function barOnset(score, index) {
  const { layouts } = score.sheetMusic;
  let onset = Infinity;
  for (const key of WHOLE_PIECE_LAYOUTS) {
    const bar = layouts[key]?.measures[index];
    if (!bar) continue;
    const [, start, , symbols] = bar;
    onset = Math.min(onset, start);
    for (const symbol of symbols) {
      const attack = symbol[ATTACK_FIELD];
      if (attack >= 0) onset = Math.min(onset, attack);
    }
  }
  return Math.max(0, onset);
}

/**
 * Cut the chosen bars out of a piece without changing its hand mode.
 * @param {object} score Loaded catalog score with notation.
 * @param {object} notation Resolved whole-piece notation for the active hand mode.
 * @param {{first: number, last: number}} passage Inclusive zero-based bar range.
 * @returns {{score: object, notation: object, seconds: number}} Rebased score, notation and duration.
 * @throws {Error} If no track contains a note in the chosen bars.
 */
export function passageScore(score, notation, { first, last }) {
  const { measures } = notation;
  const end = last + 1 < measures.length ? barOnset(score, last + 1) : measures[last].end;
  return excerptScore(score, notation, measures.slice(first, last + 1), barOnset(score, first), end);
}

/**
 * Name a range of bars, using the singular form for a single bar.
 * @param {number} first Printed number of the first bar.
 * @param {number} last Printed number of the last bar.
 * @returns {string} Localized label.
 */
export function barRangeLabel(first, last) {
  return first === last ? text("passage_bar", first) : text("adaptive_bars", first, last);
}
