const STORAGE_KEY = "pianoles.intro-lessons";
const LESSON_ID = /^intro-[a-z0-9][a-z0-9-]{0,121}$/;
const MAX_STEP = 2147483647;

/**
 * Validate portable lesson progress, including lesson IDs from newer versions.
 * @param {unknown} entries object keyed by lesson ID
 * @returns {object} validated completion flags and optional zero-based steps
 */
export function validateIntroProgress(entries) {
  if (!entries || typeof entries !== "object" || Array.isArray(entries)) throw new Error("Invalid lesson progress");
  const progress = {};
  for (const [id, entry] of Object.entries(entries)) {
    if (!LESSON_ID.test(id) || !entry || typeof entry.done !== "boolean") {
      throw new Error("Invalid lesson progress entry");
    }
    const { done, step } = entry;
    if (step !== undefined && (!Number.isInteger(step) || step < 0 || step > MAX_STEP)) {
      throw new Error("Invalid lesson progress step");
    }
    progress[id] = step === undefined ? { done } : { done, step };
  }
  return progress;
}

/**
 * Read saved lesson progress, normalizing older entries that omit the completion flag.
 * @returns {object} portable progress from local storage, or an empty object if unavailable
 */
export function readIntroProgress() {
  const progress = {};
  try {
    const stored = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}");
    for (const [id, entry] of Object.entries(stored ?? {})) {
      if (!LESSON_ID.test(id) || !entry || typeof entry !== "object") continue;
      const step = entry.step;
      progress[id] = { done: entry.done === true };
      if (Number.isInteger(step) && step >= 0 && step <= MAX_STEP) progress[id].step = step;
    }
  } catch {
    // A missing or unreadable local course can start with empty progress.
  }
  return progress;
}

/**
 * Save one lesson without replacing progress on the other lessons.
 * @param {string} id stable lesson identifier
 * @param {object} entry current lesson position and optional completion
 * @returns {object} saved snapshot of the course
 */
export function saveIntroLesson(id, entry) {
  const progress = readIntroProgress();
  const done = progress[id]?.done === true || entry.done === true;
  progress[id] = { ...entry, done };
  localStorage.setItem(STORAGE_KEY, JSON.stringify(progress));
  return progress;
}

/**
 * Merge restored progress, keeping each completed lesson and furthest saved step.
 * @param {object} imported validated portable progress
 */
export function restoreIntroProgress(imported) {
  if (!Object.keys(imported).length) return;
  const progress = readIntroProgress();
  for (const [id, entry] of Object.entries(imported)) {
    const local = progress[id];
    const step = Math.max(local?.step ?? -1, entry.step ?? -1);
    progress[id] = { done: local?.done === true || entry.done };
    if (step >= 0) progress[id].step = step;
  }
  localStorage.setItem(STORAGE_KEY, JSON.stringify(progress));
}
