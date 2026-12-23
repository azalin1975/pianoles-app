import badgeCatalog from "../assets/intro/badges.json" with { type: "json" };
import { reconcilePracticeBadges, validateBadges } from "./badges.js";
import { practiceMilestones } from "./practice-milestones.js";
import { text } from "./translations.js";

const ANNOUNCED = "pianoles.announced-badges";
const announcedThisSession = new Set();
const STICKERS_PER_ROW = 4;

/**
 * Select known awards that have not yet appeared in a notice on this installation.
 * @param {string[]} ids candidate badge IDs
 * @param {boolean} historical whether to include only retrospectively evaluated practice awards
 * @returns {object[]} ordered badge definitions for rendering
 */
function unseen(ids, historical = false) {
  let saved = [];
  try {
    saved = validateBadges(JSON.parse(localStorage.getItem(ANNOUNCED) ?? "[]"));
  } catch {
    // Keep the session's announcements when local storage is unavailable.
  }
  const announced = new Set([...saved, ...announcedThisSession]);
  return badgeCatalog.filter(/** Reveal only eligible known awards. */ badge =>
    ids.includes(badge.id) && !announced.has(badge.id) && (!historical || badge.throughLesson === undefined));
}

/**
 * Remember awards only after their notice is visible.
 * @param {object[]} badges displayed badge definitions
 */
function remember(badges) {
  for (const badge of badges) announcedThisSession.add(badge.id);
  try {
    const prior = validateBadges(JSON.parse(localStorage.getItem(ANNOUNCED) ?? "[]"));
    localStorage.setItem(ANNOUNCED, JSON.stringify([...new Set([...prior, ...announcedThisSession])]));
  } catch {
    // Awards will still be announced once in this runtime.
  }
}

/**
 * Create the same illustrated label for result stickers and the retrospective notice.
 * @param {object} badge bundled badge definition
 * @returns {HTMLElement} illustrated badge with its localized short name
 */
function sticker(badge) {
  const tile = document.createElement("figure");
  const image = document.createElement("img");
  const caption = document.createElement("figcaption");
  tile.className = "award-sticker";
  tile.style.setProperty("--badge-color", badge.color);
  image.src = "intro/" + badge.image + ".webp";
  image.alt = "";
  caption.textContent = text(badge.title);
  tile.append(image, caption);
  return tile;
}

/**
 * Display only badges whose final condition was satisfied by the current result.
 * Older awards stay pending for the collective notice.
 * @param {HTMLDialogElement} dialog guided or at-tempo result dialog
 * @param {object} previous previously known badges and evidence for the finished attempt
 * @param {string[]} earnedAfterCourse course and saved awards after updating lesson progress
 */
export function showResultBadgeStickers(dialog, previous, earnedAfterCourse) {
  const ribbon = document.createElement("div");
  const displayed = [];
  const course = earnedAfterCourse.filter(/** Capture completed course milestones before asynchronous reads. */ id =>
    !previous.known.includes(id));
  dialog.querySelector(".result-awards")?.remove();
  dialog.classList.remove("with-award-stickers", "with-stacked-awards");
  ribbon.className = "result-awards";
  ribbon.setAttribute("aria-live", "polite");
  dialog.prepend(ribbon);

  /**
   * Render newly earned stickers in this opening of the result.
   * @param {object[]} badges unannounced badge definitions
   */
  function reveal(badges) {
    if (!ribbon.isConnected || !dialog.open || !badges.length) return;
    displayed.push(...badges);
    ribbon.classList.toggle("compact-awards", displayed.length >= STICKERS_PER_ROW);
    ribbon.replaceChildren();
    for (let start = 0; start < displayed.length; start += STICKERS_PER_ROW) {
      const row = document.createElement("div");
      row.className = "result-award-row";
      row.append(...displayed.slice(start, start + STICKERS_PER_ROW).map(sticker));
      ribbon.append(row);
    }
    dialog.classList.add("with-award-stickers");
    dialog.classList.toggle("with-stacked-awards", displayed.length > STICKERS_PER_ROW);
    remember(badges);
  }

  // The caller opens the dialog synchronously so that closing remains available
  // even when a large local history takes longer to read.
  queueMicrotask(/** Place course stickers as soon as the result is visible. */ () => reveal(unseen(course)));
  previous.evidence?.then(/** Compare historical eligibility with and without the finished row. */ ([attempts, records]) => {
    if (!attempts.some(/** Verify the finished attempt was recorded. */ row => row.id === previous.attemptId)) return;
    const past = attempts.filter(/** Exclude the attempt responsible for this result. */ row => row.id !== previous.attemptId);
    const earlier = new Set([...previous.known, ...practiceMilestones(past, records)]);
    const awards = reconcilePracticeBadges(attempts, records);
    const fresh = awards.filter(/** Keep only award changes caused by this exercise. */ id =>
      !earlier.has(id) && !course.includes(id));
    reveal(unseen(fresh));
  }, /** Keep the result available if history could not be read. */ () => {});
}

/**
 * Show one notice for all previously unannounced historical practice awards.
 * @param {HTMLDialogElement} dialog retrospective badge notice
 * @param {string[]} awards earned course and practice badge IDs
 */
export function showHistoricalBadgeNotice(dialog, awards) {
  if (dialog.open) return;
  const badges = unseen(awards, true);
  if (!badges.length) return;
  const key = badges.length === 1 ? "badge_awarded_single" : "badges_awarded_count";
  dialog.querySelector("h2").textContent = text(key, badges.length);
  dialog.querySelector(".historical-badge-list").replaceChildren(...badges.map(sticker));
  dialog.showModal();
  remember(badges);
}
