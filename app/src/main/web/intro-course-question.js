import { text } from "./translations.js";

/**
 * Add a short course question and optional offline audio comparisons.
 * @param {HTMLElement} parent lesson body
 * @param {object} question localized choices and the correct index
 * @param {function(): void} onCorrect enables the next lesson step
 * @returns {function(): void} stops the current example
 */
export function addCourseQuestion(parent, question, onCorrect) {
  const feedback = document.createElement("p");
  let audio;
  feedback.setAttribute("role", "status");

  /** Stop the previous example before leaving a step or starting another example. */
  function stop() {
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

  for (const [index, example] of (question.examples ?? []).entries()) {
    action(index === 0 ? "intro_audio_a" : "intro_audio_b", /** Play the selected comparison. */ () => {
      stop();
      audio = new Audio("intro/" + example + ".wav");
      audio.play().catch(/** Leave the question visible if playback is unavailable. */ () => {});
    });
  }
  for (const [index, choice] of question.choices.entries()) {
    action(choice, /** Explain whether the chosen answer is correct. */ () => {
      const correct = index === question.correct;
      feedback.textContent = text(correct ? "intro_answer_right" : "intro_answer_retry");
      if (correct) onCorrect();
    });
  }
  parent.append(feedback);
  return stop;
}
