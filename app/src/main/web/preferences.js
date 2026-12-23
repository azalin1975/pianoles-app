const preferencesKey = "pianoles.preferences";

/**
 * Read the saved settings or return defaults if storage is blocked or invalid.
 */
export function readPreferences() {
  try {
    const saved = JSON.parse(localStorage.getItem(preferencesKey));
    if (saved && typeof saved === "object" && !Array.isArray(saved)) return saved;
  } catch {
    // The app can still run when browser storage is unavailable.
  }
  return {};
}

/**
 * Persist the current settings where storage is available.
 * @param {object} preferences Settings to persist.
 * @returns {boolean} Whether the write completed successfully.
 */
export function savePreferences(preferences) {
  try {
    localStorage.setItem(preferencesKey, JSON.stringify(preferences));
    return true;
  } catch {
    return false;
  }
}
