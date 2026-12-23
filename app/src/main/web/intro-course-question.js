import { text } from "./translations.js";

/**
 * Add a short course question and optional offline audio comparisons.
 * @param {HTMLElement} parent lesson body
 * @param {object} question localized choices and the correct index
 * @param {function(boolean): void} onCorrect reports the correct answer and whether it was the first choice
 * @param {CourseAudio} [notes] plays examples that are written as notes instead of a recording
 * @returns {function(): void} stops the current example
 */
export function addCourseQuestion(parent, question, onCorrect, notes) {
  const feedback = document.createElement("p");
  const examples = question.examples ?? [];
  let audio;
  let clean = true;
  let answered = false;
  feedback.setAttribute("role", "status");

  /** Stop the previous example before leaving a step or starting another example. */
  function stop() {
    notes?.stop();
    audio?.pause();
    audio = undefined;
  }

  /**
   * Append a single action in the shared lesson style.
   * @param {string} key localized button title
   * @param {function(): void} handler callback invoked on click
   */
  function action(key, handler) {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = text(key);
    button.addEventListener("click", handler);
    parent.append(button);
  }

  /**
   * Name the listening button after its position in a comparison.
   * @param {number} index zero-based example
   * @returns {string} localized button title key
   */
  function exampleLabel(index) {
    if (examples.length === 1) return "course_listen";
    return index === 0 ? "intro_audio_a" : "intro_audio_b";
  }

  for (const [index, example] of examples.entries()) {
    action(exampleLabel(index), /** Play the selected comparison. */ () => {
      stop();
      if (Array.isArray(example)) {
        notes.play(example);
        return;
      }
      audio = new Audio("intro/" + example + ".wav");
      audio.play().catch(/** Leave the question visible if playback is unavailable. */ () => {});
    });
  }
  for (const [index, choice] of question.choices.entries()) {
    action(choice, /** Explain whether the chosen answer is correct. */ () => {
      const correct = index === question.correct;
      if (answered) return;
      if (question.rounds) answered = correct;
      feedback.textContent = text(correct ? "intro_answer_right" : question.retry ?? "intro_answer_retry");
      if (correct) onCorrect(clean);
      else clean = false;
    });
  }
  parent.append(feedback);
  return stop;
}
