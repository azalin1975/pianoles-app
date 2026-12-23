import dutch from "../assets/languages/nl.json" with { type: "json" };
import { text } from "./translations.js";

/**
 * Format score duration for the Dutch user interface.
 * @param {number} seconds Original duration in seconds.
 * @returns {string} Rounded minutes and seconds.
 */
export function formatDuration(seconds) {
  const rounded = Math.round(seconds);
  return Math.floor(rounded / 60) + ":" + String(rounded % 60).padStart(2, "0");
}

/**
 * Read a bundled JSON score from the web origin.
 * @param {string} id Catalog identifier for the score file.
 * @returns {Promise<object>} Parsed score; rejects on missing or invalid data.
 */
export async function loadScore(id) {
  const directory = id.startsWith("intro-") ? "intro/" : "songs/";
  const response = await fetch(directory + id + ".json");
  if (!response.ok) throw new Error("Score unavailable");
  const score = await response.json();
  if (score.practicePhrases) {
    const prefix = "phrase_" + id.replaceAll("-", "_") + "_";
    for (const [index, phrase] of score.practicePhrases.entries()) {
      const key = prefix + (index + 1);
      phrase.title = localizePhraseField(phrase.title, key + "_title");
      phrase.goal = localizePhraseField(phrase.goal, key + "_goal");
    }
  }
  return score;
}

/**
 * Resolve known Dutch text from an older score, or translate a current key.
 * @param {string} value Literal Dutch text or a translation key.
 * @param {string} legacyKey Candidate key for the field at this catalog position.
 * @returns {string} Localized text, with unrecognised literals kept intact.
 */
function localizePhraseField(value, legacyKey) {
  return text(dutch[legacyKey] === value ? legacyKey : value);
}

/**
 * Return the complete pitch list for a target in any practice mode.
 * A left-only event already uses its left pitch as the primary MIDI pitch.
 */
export function targetPitches(target) {
  if (target.pitches) return target.pitches;
  if (target.left && target.right) return [target.left, target.right];
  return [target.midi];
}
