import { addButton, addText } from "./intro-elements.js";
import { text } from "./translations.js";

/**
 * Guide the learner through the assignments of one lesson step. The first pass follows
 * the authored order unless the step asks for a shuffle. Later passes are always shuffled.
 * @param {HTMLElement} parent lesson body
 * @param {object} step instruction with its rounds and shared settings
 * @param {function(HTMLElement, object, function(boolean): void): void} showRound renders one
 * assignment and reports whether the first answer was correct once it is solved
 * @param {function(): void} onComplete enables the next lesson step after every assignment
 */
export function addCourseRounds(parent, step, showRound, onComplete) {
  const area = document.createElement("div");
  const { rounds } = step;
  let order = step.shuffle ? shuffled(rounds) : rounds;
  let position = 0;
  let firstTime = 0;
  area.className = "intro-round";
  parent.append(area);

  /** Replace the previous assignment with the current one. */
  function show() {
    const round = order[position];
    const counter = document.createElement("p");
    area.replaceChildren();
    counter.className = "intro-step";
    counter.textContent = text("course_round", position + 1, order.length);
    area.append(counter);
    if (round.prompt) addText(area, "p", round.prompt, "intro-round-prompt");
    showRound(area, { ...step, ...round }, solved);
  }

  /**
   * Offer the next assignment, or summarize the pass and offer another one.
   * @param {boolean} clean whether the learner made no mistake in this assignment
   */
  function solved(clean) {
    if (clean) firstTime++;
    if (position < order.length - 1) {
      addAction("course_next_round", /** Continue with the following assignment. */ () => {
        position++;
        show();
        area.scrollIntoView({ block: "nearest" });
      });
      return;
    }
    const summary = document.createElement("p");
    summary.setAttribute("role", "status");
    summary.textContent = text("course_rounds_result", firstTime, order.length);
    area.append(summary);
    addAction("course_rounds_again", /** Practise the same assignments in another order. */ () => {
      order = shuffled(rounds);
      position = 0;
      firstTime = 0;
      show();
    });
    onComplete();
  }

  /**
   * Append an action below the feedback and bring it into view.
   * @param {string} key localized button title
   * @param {function(): void} run action to execute on a click
   */
  function addAction(key, run) {
    addButton(area, text(key), false, run).scrollIntoView({ block: "nearest" });
  }

  show();
}

/**
 * Copy the assignments in a random order without changing the lesson definition.
 * @param {object[]} rounds authored assignments
 * @returns {object[]} the same assignments in a new array
 */
function shuffled(rounds) {
  const result = [...rounds];
  for (let index = result.length - 1; index > 0; index--) {
    const other = Math.floor(Math.random() * (index + 1));
    [result[index], result[other]] = [result[other], result[index]];
  }
  return result;
}
