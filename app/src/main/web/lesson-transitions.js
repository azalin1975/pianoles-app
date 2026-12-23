/**
 * Identify the listening states, including pause and completion.
 * @param {string} state Current lesson state.
 * @returns {boolean} Whether the lesson is in listening mode.
 */
export function isListeningMode(state) {
  return state === "listening" || state === "listenPaused" || state === "listened";
}

/**
 * Decide what the practice button should do before any audio or capture changes.
 * @param {string} state Current lesson state.
 * @param {boolean} disabled Whether the library is blocking the button.
 * @returns {"pause"|"ignore"|"restart"|"prepare"} Action for the controller.
 */
export function practiceAction(state, disabled) {
  if (state === "active") return "pause";
  if (disabled || state === "starting") return "ignore";
  if (state === "done" || isListeningMode(state)) return "restart";
  return "prepare";
}

/**
 * Decide what the listening button should do at the current score position.
 * @param {string} state Current lesson state.
 * @param {boolean} disabled Whether the library is blocking the button.
 * @returns {"ignore"|"pause"|"resume"|"restart"} Action for the controller.
 */
export function listeningAction(state, disabled) {
  if (disabled) return "ignore";
  if (state === "listening") return "pause";
  if (state === "listenPaused") return "resume";
  return "restart";
}

/**
 * Select the state and cleanup needed when pausing playback or leaving the app.
 * Temporary browser visibility changes leave permission prompts alive.
 * @param {string} state Current lesson state.
 * @param {boolean} leavingApp Whether the native shell reports actual suspension.
 * @returns {?{state: string, stopPlayback: boolean, stopCapture: boolean}} Pause plan or null.
 */
export function pauseTransition(state, leavingApp) {
  switch (state) {
    case "listening":
      return { state: "listenPaused", stopPlayback: true, stopCapture: false };
    case "active":
      return { state: "paused", stopPlayback: true, stopCapture: true };
    case "starting":
      if (leavingApp) return { state: "paused", stopPlayback: false, stopCapture: true };
      return null;
    default:
      return null;
  }
}
