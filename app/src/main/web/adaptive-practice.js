import { text } from "./translations.js";

const DAY_MS = 86400000;
const LOOKBACK = 21 * DAY_MS;
const SAMPLE_SIZE = 3;
const ON_TIME_MS = 100;
export const ADAPTIVE_TEMPOS = [.25, .5, 1, 1.5, 2, 2.5];

/**
 * Find a repeated error at the entrance to a measure in a comparable, chronological series.
 * The first two distinct target onsets capture the entrance without conflating the rest of the bar.
 * @param {object[]} rows Comparable completed attempts, oldest first.
 * @param {number} now Current epoch time in milliseconds.
 * @param {?number} [review] Destination bar to keep in view after an explicit retest.
 * @returns {?object} Selected transition, original settings and before/after observations.
 */
export function adaptivePlan(rows, now, review = null) {
  const latest = rows.at(-1);
  if (!latest || latest.adaptive || latest.phraseIndex !== null || !ADAPTIVE_TEMPOS.includes(latest.tempo)
      || !["one", "two", "all"].includes(latest.handMode)) return null;
  const recent = rows.filter(/** Only use recent complete timing observations. */ row =>
    row.updatedAt <= now && row.updatedAt > now - LOOKBACK && row.timing.attacks.length > 0).slice(-2 * SAMPLE_SIZE);
  if (recent.length < 2) return null;
  const cutoff = recent.length < 4 ? 0 : Math.floor(recent.length / 2);
  let best = null;
  for (let i = 1; i < latest.measures.length; i++) {
    const lead = latest.measures[i - 1];
    const target = latest.measures[i];
    if (review !== null && review !== target[0]) continue;
    if (lead[2] !== target[1] || lead[0] + 1 !== target[0] || lead[1] >= lead[2] || target[1] >= target[2]) continue;
    const before = summarizeEntrance(recent.slice(0, cutoff), target);
    const current = summarizeEntrance(recent.slice(cutoff), target);
    const repeated = Math.max(before.affected, current.affected);
    if ((review === null && repeated < 2) || !current.attempts) continue;
    const rank = [current.affected >= 2 ? 1 : 0, repeated, current.errors + before.errors];
    if (best && !higherRank(rank, best.rank)) continue;
    best = { lead, target, before, current, last: summarizeEntrance(recent.slice(-1), target), rank, source: latest };
  }
  return best;
}

/** Compare ranks lexicographically, preserving score order on ties. */
function higherRank(a, b) {
  const firstDifference = a.findIndex(/** Find the most important criterion that differs. */ (value, index) => value !== b[index]);
  return firstDifference >= 0 && a[firstDifference] > b[firstDifference];
}

/**
 * Count errors across the first two written attacks of each observed attempt.
 * @param {object[]} rows Completed runs of the same arrangement.
 * @param {number[]} measure Measure number and inclusive/exclusive boundaries in milliseconds.
 * @returns {object} Observed attempts, affected attempts, assessed notes and error counts.
 */
function summarizeEntrance(rows, [, start, end]) {
  const counts = { attempts: 0, affected: 0, assessed: 0, errors: 0 };
  for (const row of rows) {
    const attacks = row.timing.attacks.filter(/** Restrict this observation to the selected measure. */
      ([time]) => time >= start && time < end);
    const positions = [...new Set(attacks.map(/** Read onset time. */ ([time]) => time))].sort(
      /** Time order remains well defined for imported files. */ (a, b) => a - b).slice(0, 2);
    if (!positions.length) continue;
    let errors = 0;
    for (const [time, , offset] of attacks) {
      if (!positions.includes(time)) continue;
      counts.assessed++;
      if (offset === null || Math.abs(offset) > ON_TIME_MS) errors++;
    }
    counts.attempts++;
    if (errors) counts.affected++;
    counts.errors += errors;
  }
  return counts;
}

/** Append the proposed transition, comparable observations and both practice actions. */
export function renderAdaptivePlan(container, plan, launch) {
  if (!plan) return;
  const card = document.createElement("section");
  card.className = "adaptive-card";
  /** Append a localized card row or its heading. */
  function append(tag, label) {
    const node = document.createElement(tag);
    node.textContent = label;
    card.append(node);
    return node;
  }
  const { lead, target, before, current, source } = plan;
  const original = Math.round(source.tempo * 100) + "%";
  append("h3", text("adaptive_title", target[0]));
  if (current.affected >= 2) append("p", text("adaptive_evidence", current.affected, current.attempts));
  else if (before.affected >= 2) append("p", text("adaptive_earlier_evidence", before.affected, before.attempts));
  if (before.attempts >= 2 && current.attempts >= 2) {
    append("p", text("adaptive_comparison", original, before.errors, before.assessed, current.errors, current.assessed));
  }
  if (plan.last.assessed) append("p", text("adaptive_latest", plan.last.errors, plan.last.assessed));
  append("p", text("adaptive_guide", lead[0], target[0], original));
  if (source.input === "microphone") append("p", text("timing_microphone_note"));

  const label = append("label", text("adaptive_tempo"));
  const tempo = document.createElement("select");
  for (const value of ADAPTIVE_TEMPOS) {
    if (value > source.tempo) break;
    const option = document.createElement("option");
    option.value = String(value);
    option.textContent = Math.round(value * 100) + "%";
    tempo.append(option);
  }
  tempo.selectedIndex = Math.max(0, tempo.options.length - 2);
  label.append(tempo);
  const focus = append("button", text("adaptive_start"));
  const retest = append("button", text("adaptive_retest"));
  focus.className = "primary";
  focus.addEventListener("click", /** Open the two-measure exercise at the selected tempo. */
    () => launch(plan, Number(tempo.value), true, [focus, retest]));
  retest.addEventListener("click", /** Open the original exercise with comparable settings. */
    () => launch(plan, source.tempo, false, [focus, retest]));
  container.append(card);
}
