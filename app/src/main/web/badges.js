import lessons from "../assets/intro/lessons.json" with { type: "json" };
import badgeCatalog from "../assets/intro/badges.json" with { type: "json" };
import { readIntroProgress } from "./intro-progress.js";
import { practiceMilestones } from "./practice-milestones.js";
import { badgeEvidence } from "./practice-milestones.js";
import { text } from "./translations.js";

const STORAGE_KEY = "pianoles.earned-badges";
const BADGE_ID = /^[a-z0-9][a-z0-9-]{0,127}$/;
const MIN_SLOT_WIDTH = 96;
const MIN_SLOT_HEIGHT = 100;
const GRID_GAP = 8;

/**
 * Validate portable badge IDs, keeping unfamiliar IDs from newer app versions.
 * @param {unknown} badges JSON badge list
 * @returns {string[]} distinct valid IDs
 */
export function validateBadges(badges) {
  if (!Array.isArray(badges)) throw new Error("Invalid badge list");
  const distinct = new Set();
  for (const id of badges) {
    if (typeof id !== "string" || !BADGE_ID.test(id)) throw new Error("Invalid badge ID");
    distinct.add(id);
  }
  return [...distinct];
}

/**
 * Read portable IDs, including awards that this app version cannot yet verify.
 * @returns {string[]} stored badge IDs
 */
function savedBadges() {
  try {
    return validateBadges(JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "[]"));
  } catch {
    return [];
  }
}

/**
 * Award each course badge only after the learner completes its entire lesson prefix.
 * Checkpoint lessons record completion only after a successful assessment.
 * @param {object} progress saved lesson states indexed by lesson ID
 * @param {string[]} saved previously stored badge IDs, including future awards
 * @returns {string[]} eligible course awards and preserved awards outside this course
 */
export function eligibleBadges(progress, saved) {
  const earned = saved.filter(
    /** Keep awards that have no course requirement in this version. */
    id => !badgeCatalog.some(/** Match a course badge. */ badge => badge.throughLesson !== undefined && badge.id === id));
  for (const badge of badgeCatalog) {
    if (badge.throughLesson === undefined) continue;
    const required = lessons.slice((badge.fromLesson ?? 1) - 1, badge.throughLesson);
    if (required.every(/** A checkpoint is complete only after passing its exercise. */ lesson => progress[lesson.id]?.done)) {
      earned.push(badge.id);
    }
  }
  return earned;
}

/** @returns {string[]} badge awards eligible under current local lesson progress */
export function earnedBadges() {
  return eligibleBadges(readIntroProgress(), savedBadges());
}

/**
 * Find the highest course badge to display on the lesson overview.
 * @param {string[]} earned badge IDs eligible under current course progress
 * @returns {object|undefined} matching catalog entry, if any
 */
export function latestCourseBadge(earned) {
  for (let index = badgeCatalog.length - 1; index >= 0; index--) {
    const badge = badgeCatalog[index];
    if (badge.throughLesson !== undefined && earned.includes(badge.id)) return badge;
  }
  return undefined;
}

/**
 * Merge awards into local storage without removing existing earned IDs.
 * @param {string[]} badges validated awards from an exercise or backup
 */
export function mergeBadges(badges) {
  if (!badges.length) return;
  const saved = savedBadges();
  const merged = [...new Set([...saved, ...badges])];
  if (merged.length === saved.length) return;
  localStorage.setItem(STORAGE_KEY, JSON.stringify(merged));
}

/**
 * Reconcile historical evidence with previously earned awards.
 * @param {object[]} attempts completed and aborted local attempts
 * @param {Array} records portable personal records
 * @returns {string[]} earned course and practice badges
 */
export function reconcilePracticeBadges(attempts, records) {
  const milestones = practiceMilestones(attempts, records);
  try {
    mergeBadges(milestones);
  } catch {
    // The current evidence still lets the learner see each earned badge.
  }
  return [...new Set([...earnedBadges(), ...milestones])];
}

/**
 * Open the collection and fill the available viewport with badge slots.
 * @param {HTMLDialogElement} dialog full-screen badge collection
 * @param {HTMLElement} grid accessible list of badge slots
 * @param {function(): Promise<object>} loadAwards reconciles awards and returns their portable evidence
 */
export function openBadgeCollection(dialog, grid, loadAwards) {
  const viewport = grid.parentElement;
  const earned = new Set(earnedBadges());
  let evidence = new Map();
  let columns = 0;
  let rows = 0;

  /** Reflow the grid only when the number of rows or columns changes. */
  function resize() {
    const nextColumns = Math.max(1, Math.floor((viewport.clientWidth + GRID_GAP) / (MIN_SLOT_WIDTH + GRID_GAP)));
    const nextRows = Math.max(Math.ceil(badgeCatalog.length / nextColumns),
      Math.floor((viewport.clientHeight + GRID_GAP) / (MIN_SLOT_HEIGHT + GRID_GAP)));
    if (columns === nextColumns && rows === nextRows) return;
    columns = nextColumns;
    rows = nextRows;
    grid.style.setProperty("--badge-columns", columns);
    grid.style.setProperty("--badge-rows", rows);
    renderBadges(grid, columns * rows, earned, evidence);
  }

  const observer = new ResizeObserver(resize);
  dialog.showModal();
  resize();
  observer.observe(viewport);
  let open = true;
  loadAwards().then(
    /** Update the currently open grid after its history is read. */ ({ awards, attempts, records }) => {
      if (!open || !dialog.open) return;
      evidence = badgeEvidence(attempts, records);
      for (const id of awards) earned.add(id);
      renderBadges(grid, columns * rows, earned, evidence);
    },
    /** Keep saved badges visible when local history is unavailable. */ () => {}
  );
  dialog.addEventListener("close", /** Release observation while the collection is closed. */
    () => { open = false; observer.disconnect(); }, { once: true });
}

/**
 * Draw earned badges and anonymous slots for the rest of the collection.
 * @param {HTMLElement} grid accessible list to populate
 * @param {number} count number of slots that fit the available space
 * @param {Set<string>} earned earned badge IDs
 * @param {Map<string,string>} evidence unambiguous piece titles by badge ID
 */
function renderBadges(grid, count, earned, evidence) {
  grid.replaceChildren();
  for (let index = 0; index < count; index++) {
    const slot = document.createElement("li");
    slot.className = "badge-slot";
    const badge = badgeCatalog[index];
    if (badge && earned.has(badge.id)) {
      const keys = document.createElement("img");
      keys.src = "intro/" + badge.image + ".webp";
      keys.alt = "";
      slot.classList.add("badge-slot-earned");
      slot.style.setProperty("--earned-badge-color", badge.color);
      const button = document.createElement("button");
      button.type = "button";
      button.className = "badge-detail-button";
      button.setAttribute("aria-haspopup", "dialog");
      button.append(keys, text(badge.title));
      button.addEventListener("click", /** Open the award explanation for the selected badge. */
        () => showBadgeDetail(grid.closest("dialog"), badge, evidence.get(badge.id)));
      slot.append(button);
    } else {
      slot.setAttribute("aria-label", text("badge_future"));
    }
    grid.append(slot);
  }
}

/**
 * Show the criterion and any identifiable piece above the collection.
 * @param {HTMLDialogElement} collection current collection and focus owner
 * @param {object} badge bundled award definition
 * @param {string|undefined} piece title established by the available evidence
 */
function showBadgeDetail(collection, badge, piece) {
  const dialog = document.createElement("dialog");
  const heading = document.createElement("h2");
  const body = document.createElement("div");
  const description = document.createElement("p");
  const actions = document.createElement("form");
  const close = document.createElement("button");
  dialog.className = "information-dialog compact-information";
  dialog.setAttribute("aria-label", text(badge.title));
  heading.textContent = text(badge.title);
  body.className = "information-content";
  description.textContent = text("badge_detail_" + badge.id.replaceAll("-", "_"));
  body.append(description);
  if (piece) {
    const title = document.createElement("p");
    title.textContent = text("badge_piece", piece);
    body.append(title);
  }
  actions.method = "dialog";
  close.textContent = text("close");
  close.type = "submit";
  actions.append(close);
  dialog.append(heading, body, actions);
  collection.append(dialog);
  dialog.addEventListener("close", /** Remove the transient dialog after focus is restored. */
    () => dialog.remove(), { once: true });
  dialog.showModal();
}
