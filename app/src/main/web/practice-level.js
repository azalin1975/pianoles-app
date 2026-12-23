import rules from "../assets/practice-level-rules.json" with { type: "json" };
import { SONG_GROUPS } from "./song-catalog.js";
import { text } from "./translations.js";

const DAY_MS = 86400000;
const CATALOG = new Map();
for (const group of SONG_GROUPS) {
  for (const song of group.songs) CATALOG.set(song.id, { level: group.level, twoHands: song.twoHands });
}

/**
 * Check that a completed attempt has enough internally consistent timing data.
 * @param {object} row Stored practice attempt.
 * @param {object} limits Thresholds for one stage, with rates in whole percent.
 * @returns {boolean} Whether the attempt qualifies at this stage.
 */
function qualifies(row, limits) {
  const { assessed, onTime, early, late, missed, extra } = row.timing ?? {};
  if (!Number.isFinite(row.tempo) || row.tempo < limits.tempo || row.maximum <= 0) return false;
  for (const value of [assessed, onTime, early, late, missed, extra]) {
    if (!Number.isSafeInteger(value) || value < 0) return false;
  }
  if (assessed < limits.assessed || assessed !== onTime + early + late + missed) return false;
  return (assessed - missed) * 100 >= assessed * limits.accuracy
    && onTime * 100 >= assessed * limits.onTime
    && extra * 100 <= assessed * limits.extra;
}

/**
 * Prefer full performances over practice evidence, regardless of the active chart filter.
 * Repetition can add evidence across days but cannot substitute for distinct pieces.
 * A repeated result above a demonstrated level is returned separately.
 * Use UTC days so an imported history has the same result on either platform.
 * @param {object[]} attempts Entire saved history, before chart filtering.
 * @returns {?object} Selected catalog level and evidence stage, any higher practice, or null.
 */
export function estimatePracticeLevel(attempts) {
  const evidence = new Map();
  for (const row of attempts) {
    const song = CATALOG.get(row.pieceId);
    if (!song || row.status !== "completed" || !Number.isSafeInteger(row.startedAt) || row.startedAt < 0) continue;
    if (!qualifies(row, rules.developing)) continue;
    if (!evidence.has(song.level)) {
      evidence.set(song.level, { pieces: new Set(), days: new Set(), strongPieces: new Set(), strongDays: new Set() });
    }
    const group = evidence.get(song.level);
    const day = Math.floor(row.startedAt / DAY_MS);
    group.pieces.add(row.pieceId);
    group.days.add(day);
    const wholePerformance = row.mode === "continuous" && row.phraseIndex === null && !row.adaptive;
    const pianoInput = row.input === "midi" || row.input === "microphone";
    const bothHands = song.twoHands && (row.handMode === "two" || row.handMode === "all");
    if (wholePerformance && pianoInput && bothHands && qualifies(row, rules.mastered)) {
      group.strongPieces.add(row.pieceId);
      group.strongDays.add(day);
    }
  }

  let firstLevel = null;
  let practicedLevel = null;
  let firstNonExpert = null;
  let practicedNonExpert = null;
  const expertLevel = rules.levels.at(-1);
  for (const level of [...rules.levels].reverse()) {
    const group = evidence.get(level);
    if (!group) continue;
    if (group.strongPieces.size >= rules.mastered.pieces && group.strongDays.size >= rules.minimumDays) {
      return { level, stage: "performed", pieces: group.strongPieces.size, higherPractice: practicedLevel };
    }
    const repeated = group.pieces.size >= rules.developing.pieces && group.days.size >= rules.minimumDays;
    if (repeated && !practicedLevel) practicedLevel = level;
    firstLevel ??= level;
    if (level !== expertLevel) {
      firstNonExpert ??= level;
      if (repeated) practicedNonExpert ??= level;
    }
  }
  if (practicedLevel && practicedLevel !== expertLevel) return { level: practicedLevel, stage: "practiced" };
  if (practicedLevel === expertLevel) {
    // Expert requires full performances. Show the best other evidence and mention expert practice separately.
    if (practicedNonExpert) return { level: practicedNonExpert, stage: "practiced", higherPractice: expertLevel };
    if (firstNonExpert) return { level: firstNonExpert, stage: "first", higherPractice: expertLevel };
    return { level: null, stage: "expertPractice" };
  }
  if (firstLevel === expertLevel && !firstNonExpert) return { level: null, stage: "firstExpert" };
  return firstNonExpert ? { level: firstNonExpert, stage: "first" } : null;
}

/**
 * Add the global estimate and expandable explanation above the practice graph.
 * @param {HTMLElement} container Progress report content.
 * @param {object[]} attempts Entire local practice history.
 */
export function renderPracticeLevel(container, attempts) {
  const estimate = estimatePracticeLevel(attempts);
  const card = document.createElement("section");
  const heading = document.createElement("h3");
  const title = document.createElement("p");
  const explanation = document.createElement("p");
  const help = document.createElement("button");
  const helpText = document.createElement("p");
  card.className = "progress-card practice-level-card";
  heading.textContent = text("practice_level_title");
  title.className = "practice-level-value";
  if (estimate?.level) {
    title.textContent = text("practice_player_" + estimate.level);
    if (estimate.stage === "first") title.textContent = text("practice_level_first", title.textContent);
  } else {
    title.textContent = text("practice_level_insufficient");
  }
  switch (estimate?.stage) {
    case "performed":
      explanation.textContent = text("practice_level_performed", estimate.pieces);
      break;
    case "practiced":
      explanation.textContent = text("practice_level_practiced");
      break;
    case "first":
      explanation.textContent = text("practice_level_repeat");
      break;
    case "firstExpert":
      explanation.textContent = text("practice_level_first_expert");
      break;
    case "expertPractice":
      explanation.textContent = text("practice_level_expert_practice");
      break;
    default:
      explanation.textContent = text("practice_level_start");
  }
  card.append(heading, title, explanation);
  if (estimate?.higherPractice) {
    const higher = document.createElement("p");
    higher.textContent = estimate.higherPractice === rules.levels.at(-1)
      ? text("practice_level_expert_practice")
      : text("practice_level_higher", text(estimate.higherPractice));
    card.append(higher);
  }
  help.type = "button";
  help.className = "practice-level-help";
  help.textContent = text("practice_level_help");
  help.setAttribute("aria-expanded", "false");
  helpText.hidden = true;
  helpText.textContent = text("practice_level_help_text", rules.mastered.pieces, rules.minimumDays);
  help.addEventListener("click", /** Toggle the explanation and expose the expanded state to assistive technology. */ () => {
    helpText.hidden = !helpText.hidden;
    help.setAttribute("aria-expanded", String(!helpText.hidden));
  });
  card.append(help, helpText);
  container.append(card);
}
