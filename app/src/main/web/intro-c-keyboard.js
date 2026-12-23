import { text } from "./translations.js";

const WHITE_KEYS_PER_OCTAVE = 7;
const BLACK_KEYS = [0, 1, 3, 4, 5, 7, 8, 10, 11, 12];
const TARGET_PAIR = [7, 8];
const TARGET_C = 7;

/**
 * Show piano keys for the C discovery activity or a single written-note question.
 * @param {HTMLElement} parent lesson instructions container
 * @param {function(): void} onFound enables the action to proceed to the exercise
 * @param {number} [staffKey] white-key offset from middle C for a written-note question
 */
export function addIntroCKeyboard(parent, onFound, staffKey) {
  const keyboard = document.createElement("div");
  const feedback = document.createElement("p");
  const selected = new Set();
  const whiteKeys = staffKey === undefined ? 2 * WHITE_KEYS_PER_OCTAVE : WHITE_KEYS_PER_OCTAVE;
  const cName = text("intro_c_note");
  let found = false;
  keyboard.className = "intro-c-keyboard";
  keyboard.style.setProperty("--white-keys", whiteKeys);
  feedback.setAttribute("role", "status");
  if (staffKey === undefined) feedback.textContent = text("intro_c_find_pair");

  /**
   * Add an accessible key and apply the current stage's selection rules when pressed.
   * @param {number} position white-key index or the index to the left of a black key
   * @param {boolean} black whether this is an overlaid black key
   */
  function addKey(position, black) {
    const key = document.createElement("button");
    const example = staffKey === undefined && (black ? position < 2 : position === 0);
    key.type = "button";
    key.className = black ? "intro-c-black" : "intro-c-white";
    key.classList.toggle("intro-c-example", example);
    if (!black && example) key.textContent = cName;
    key.style.setProperty("--key", position);
    key.setAttribute("aria-label", text(black ? "intro_c_black_key" : "intro_c_white_key",
      (black ? BLACK_KEYS.indexOf(position) : position) + 1));
    if (!black && example) key.setAttribute("aria-label", cName);
    key.addEventListener("click", /** Give feedback and advance from the pair to the white key. */ () => {
      if (found) return;
      if (staffKey !== undefined) {
        found = !black && position === staffKey;
        feedback.textContent = text(found ? "intro_answer_right" : "intro_answer_retry");
        if (found) {
          key.classList.add("intro-c-selected");
          onFound();
        }
        return;
      }
      if (selected.size < TARGET_PAIR.length) {
        if (!black || !TARGET_PAIR.includes(position)) {
          feedback.textContent = text("intro_c_try_pair");
          return;
        }
        selected.add(position);
        key.classList.add("intro-c-selected");
        key.setAttribute("aria-pressed", "true");
        feedback.textContent = text(selected.size === TARGET_PAIR.length ? "intro_c_find_white" : "intro_c_find_pair");
        return;
      }
      if (black || position !== TARGET_C) {
        feedback.textContent = text("intro_c_try_white");
        return;
      }
      found = true;
      key.textContent = cName;
      key.setAttribute("aria-label", cName);
      key.classList.add("intro-c-selected");
      feedback.textContent = text("intro_c_found");
      onFound();
    });
    keyboard.append(key);
  }

  for (let position = 0; position < whiteKeys; position++) addKey(position, false);
  for (const position of BLACK_KEYS) {
    if (position < whiteKeys) addKey(position, true);
  }
  parent.append(keyboard, feedback);
}
