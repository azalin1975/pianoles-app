import badgeCatalog from "../assets/intro/badges.json" with { type: "json" };
import { text } from "./translations.js";
import { SONG_GROUPS } from "./song-catalog.js";
import { additionalPracticeMilestones } from "./additional-practice-milestones.js";

const RULES = new Map(badgeCatalog.map(/** Index shared badge definitions. */ badge => [badge.id, badge]));
const CATALOG = new Map(SONG_GROUPS.flatMap(
  /** Collect the stable IDs of bundled catalog tracks. */ group => group.songs.map(
    /** Index one track by its stable identifier. */ song => [song.id, song])));

/**
 * Evaluate completed historical attempts and older portable records for practice awards.
 * @param {object[]} attempts versioned practice history
 * @param {Array} records portable [score key, points] records without timing or practice mode
 * @returns {string[]} earned practice badge identifiers
 */
export function practiceMilestones(attempts, records) {
  const earned = new Set();
  const scales = RULES.get("three-scales");
  const scaleScores = new Set();
  const passages = new Map();
  const beat = RULES.get("steady-beat");
  const original = RULES.get("original-tempo");
  const first = RULES.get("first-piece");

  /**
   * Check awards that need only a score from a complete catalog track.
   * @param {string} piece catalog identifier
   * @param {number} points earned points
   * @param {number} maximum available points
   */
  function checkCompleteScore(piece, points, maximum) {
    if (!CATALOG.has(piece) || !(maximum > 0)) return;
    if (scales.pieces.includes(piece)) {
      if (100 * points >= scales.percent * maximum) scaleScores.add(piece);
    } else if (100 * points >= first.percent * maximum) {
      earned.add(first.id);
    }
  }

  for (const [key, points] of records) {
    if (key.length === 4) checkCompleteScore(key[0], points, key[3]);
  }
  for (const row of attempts) {
    if (row.status !== "completed" || !(row.maximum > 0)) continue;
    const completeTrack = row.phraseIndex == null && !row.adaptive;
    if (completeTrack) checkCompleteScore(row.pieceId, row.points, row.maximum);
    if (row.mode === "continuous") {
      if (row.maximum >= beat.minimumNotes && 100 * row.timing?.onTime >= beat.percent * row.maximum) {
        earned.add(beat.id);
      }
      if (completeTrack && row.tempo === original.tempo && CATALOG.has(row.pieceId)
        && !scales.pieces.includes(row.pieceId) && 100 * row.points >= original.percent * row.maximum) {
        earned.add(original.id);
      }
    }
    const key = passageKey(row);
    if (key) {
      if (!passages.has(key)) passages.set(key, []);
      passages.get(key).push(row);
    }
  }
  if (scaleScores.size === scales.pieces.length) earned.add(scales.id);
  const passage = RULES.get("tricky-passage");
  for (const rows of passages.values()) {
    if (improved(rows, passage.window, passage.reductionPercent)) {
      earned.add(passage.id);
      break;
    }
  }
  return [...earned, ...additionalPracticeMilestones(attempts, records, CATALOG, RULES)];
}

/**
 * Group only comparable fragments, including measured adaptive excerpts.
 * @param {object} row completed practice attempt
 * @returns {string|undefined} stable comparison key, if the evidence identifies a fragment
 */
function passageKey(row) {
  if (!row.pieceId || !Number.isSafeInteger(row.timing?.missed) || row.timing.missed > row.maximum) return undefined;
  const measures = row.adaptive ? row.measures : null;
  if (row.adaptive && !measures?.length) return undefined;
  if (row.phraseIndex == null && !row.adaptive) return undefined;
  return JSON.stringify([row.pieceId, row.phraseIndex, row.handMode, row.tempo, row.mode, row.input,
    row.maximum, measures]);
}

/**
 * Compare adjacent windows of equally long attempts in chronological order.
 * @param {object[]} rows comparable completed attempts
 * @param {number} window number of attempts in each window
 * @param {number} reduction required reduction as a percentage of earlier misses
 * @returns {boolean} whether any pair of consecutive windows meets the reduction
 */
function improved(rows, window, reduction) {
  if (rows.length < 2 * window) return false;
  rows.sort(/** Sort equal timestamps by stable attempt ID. */ (a, b) =>
    a.startedAt - b.startedAt || (a.id > b.id) - (a.id < b.id));
  let earlier = 0;
  let later = 0;
  for (let index = 0; index < window; index++) {
    earlier += rows[index].timing.missed;
    later += rows[index + window].timing.missed;
  }
  const last = rows.length - 2 * window;
  for (let start = 0; start <= last; start++) {
    if (earlier > 0 && 100 * later <= (100 - reduction) * earlier) return true;
    if (start === last) break;
    const middle = rows[start + window].timing.missed;
    earlier += middle - rows[start].timing.missed;
    later += rows[start + 2 * window].timing.missed - middle;
  }
  return false;
}

/**
 * Identify badges whose available evidence points to a single piece.
 * Multi-piece awards have no one piece. If several pieces qualify, use the earliest
 * documented qualifying attempt only when every candidate has dated evidence.
 * @param {object[]} attempts portable practice history
 * @param {Array} records portable personal records
 * @returns {Map<string,string>} confirmed titles indexed by milestone ID
 */
export function badgeEvidence(attempts, records) {
  const sources = new Map();
  const candidates = new Map();
  for (const attempt of attempts) {
    if (!attempt.pieceId) continue;
    if (!sources.has(attempt.pieceId)) sources.set(attempt.pieceId, { attempts: [], records: [] });
    sources.get(attempt.pieceId).attempts.push(attempt);
  }
  for (const record of records) {
    const [key] = record;
    if (!sources.has(key[0])) sources.set(key[0], { attempts: [], records: [] });
    sources.get(key[0]).records.push(record);
  }
  for (const [piece, rows] of sources) {
    rows.attempts.sort(/** Follow the original attempt sequence for multi-attempt awards. */
      (a, b) => a.startedAt - b.startedAt || (a.id > b.id) - (a.id < b.id));
    const catalogTitle = CATALOG.get(piece)?.title;
    const title = catalogTitle ? text(catalogTitle) : rows.attempts.find(
      /** Retain the saved title of an imported piece. */ attempt => attempt.title)?.title;
    for (const badge of practiceMilestones(rows.attempts, rows.records)) {
      if (!candidates.has(badge)) candidates.set(badge, []);
      candidates.get(badge).push({ title, attempts: rows.attempts });
    }
  }
  const evidence = new Map();
  for (const [badge, pieces] of candidates) {
    if (pieces.length === 1) {
      evidence.set(badge, pieces[0].title);
      continue;
    }
    const dated = pieces.map(/** Resolve when each competing piece first qualified. */
      piece => ({ title: piece.title, time: firstQualifyingTime(piece.attempts, badge) }));
    if (dated.some(/** An undated record cannot be ordered reliably. */ piece => !Number.isSafeInteger(piece.time))) continue;
    dated.sort(/** Choose the earliest independently qualifying result. */ (a, b) => a.time - b.time);
    if (dated[0].time < dated[1].time) evidence.set(badge, dated[0].title);
  }
  return evidence;
}

/**
 * Find the recorded time at which this piece first satisfied a practice award.
 * Qualifying evidence is retained by every later prefix, which allows binary
 * search without rerunning the milestone evaluator for every recorded attempt.
 * @param {object[]} ordered attempts for one piece, oldest first
 * @param {string} badge milestone identifier
 * @returns {number|undefined} start time of the qualifying attempt
 */
function firstQualifyingTime(ordered, badge) {
  if (!practiceMilestones(ordered, []).includes(badge)) return undefined;
  let low = 0;
  let high = ordered.length - 1;
  while (low < high) {
    const middle = Math.floor((low + high) / 2);
    if (practiceMilestones(ordered.slice(0, middle + 1), []).includes(badge)) high = middle;
    else low = middle + 1;
  }
  return ordered[low].startedAt;
}
