import { text } from "./translations.js";

const BLACK_PITCHES = new Set([1, 3, 6, 8, 10]);
const TAP_LENGTH = 70;
const SEQUENCE_STEP = 45;
const CHORD_LENGTH = 180;
const RESULT_DELAY = 60;

/**
 * Ask the learner to find one or more keys, such as the next step of a scale or the rest of a chord.
 * Every key sounds when it is pressed. Given keys and earlier answers can be replayed freely.
 * @param {HTMLElement} parent assignment container
 * @param {object} task lowest key, number of white keys, given and expected pitches, and feedback keys
 * @param {CourseAudio} audio plays the pressed key and the completed answer
 * @param {function(boolean): void} onSolved reports whether the assignment was solved without a mistake
 */
export function addCourseKeys(parent, task, audio, onSolved) {
  const keyboard = document.createElement("div");
  const feedback = document.createElement("p");
  const given = task.given ?? [];
  const names = text(task.flats ? "course_note_names_flat" : "course_note_names_sharp").split(" ");
  const found = new Set();
  let clean = true;
  let whites = 0;
  let blacks = 0;
  keyboard.className = "intro-c-keyboard";
  keyboard.style.setProperty("--white-keys", task.whites);
  feedback.setAttribute("role", "status");

  /**
   * Show the localized pitch name on a given or correctly chosen key.
   * @param {HTMLButtonElement} key keyboard button
   * @param {number} midi MIDI pitch of the key
   * @param {string} className highlight for a given key or an answer
   */
  function mark(key, midi, className) {
    key.textContent = names[midi % 12];
    key.setAttribute("aria-label", names[midi % 12]);
    key.classList.add(className);
  }

  /**
   * Check a key against the remaining answer and explain a mistake.
   * @param {HTMLButtonElement} key pressed keyboard button
   * @param {number} midi MIDI pitch of the key
   */
  function press(key, midi) {
    audio.play([[0, TAP_LENGTH, midi]]);
    if (found.size === task.answer.length || given.includes(midi) || found.has(midi)) return;
    const expected = task.ordered ? midi === task.answer[found.size] : task.answer.includes(midi);
    if (!expected) {
      clean = false;
      feedback.textContent = text(task.hints?.[midi] ?? task.retry);
      return;
    }
    found.add(midi);
    mark(key, midi, "intro-c-selected");
    if (found.size < task.answer.length) {
      feedback.textContent = text("course_keys_left", task.answer.length - found.size);
      return;
    }
    feedback.textContent = text(task.done ?? "intro_answer_right");
    audio.play([[0, RESULT_DELAY, midi], ...completedNotes(task)]);
    onSolved(clean);
  }

  parent.append(keyboard, feedback);
  for (let midi = task.low; whites < task.whites; midi++) {
    const black = BLACK_PITCHES.has(midi % 12);
    const key = document.createElement("button");
    key.type = "button";
    key.className = black ? "intro-c-black" : "intro-c-white";
    key.style.setProperty("--key", black ? whites - 1 : whites);
    if (black) blacks++;
    else whites++;
    key.setAttribute("aria-label", text(black ? "intro_c_black_key" : "intro_c_white_key", black ? blacks : whites));
    if (given.includes(midi)) mark(key, midi, "intro-c-example");
    key.addEventListener("click", /** Play the key and check the answer. */ () => press(key, midi));
    keyboard.append(key);
  }
}

/**
 * Arrange the full answer as a rising sequence, a chord, or nothing when the last key is enough.
 * @param {object} task given and expected pitches with the requested playback form
 * @returns {number[][]} onset and length in centiseconds, followed by the MIDI pitch
 */
function completedNotes(task) {
  const pitches = [...(task.given ?? []), ...task.answer];
  switch (task.play) {
    case "chord":
      return pitches.map(/** Start all chord notes together. */ midi => [RESULT_DELAY, CHORD_LENGTH, midi]);
    case "sequence":
      return pitches.map(
        /** Start each note after the previous one. */
        (midi, index) => [RESULT_DELAY + index * SEQUENCE_STEP, SEQUENCE_STEP, midi]);
    default:
      return [];
  }
}
