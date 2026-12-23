import lessons from "../assets/intro/lessons.json" with { type: "json" };
import { earnedBadges, latestCourseBadge } from "./badges.js";
import { addIntroCKeyboard } from "./intro-c-keyboard.js";
import { makePickerIcon } from "./library-picker.js";
import { describeScore } from "./practice-score.js";
import { readIntroProgress, saveIntroLesson } from "./intro-progress.js";
import { text } from "./translations.js";
import { addCourseQuestion } from "./intro-course-question.js";

const MAX_FAILURES = 3;
const FAILURE_KEY = "pianoles.intro-failures.";
const REHEARSAL_KEY = "pianoles.intro-rehearsed.";
const READING_NOTICE_SEEN = "pianoles.reading-course-notice-seen";
const CLOSED_LESSON_KEY = "pianoles.intro-closed-lesson";
const INVITATION_SEEN = "pianoles.intro-invitation-seen";
export const INTRO_EXERCISES = lessons.flatMap(
  /** Keep the overview number for each playable exercise, check, and preparation. */ (lesson, index) => {
    if (!lesson.seconds) return [];
    const song = { ...lesson, author: "PianoLes", level: "level_beginner", courseId: lesson.id, courseNumber: index + 1 };
    return [{ ...song, assessment: lesson.checks ? undefined : lesson.assessment },
      ...(lesson.checks ?? []).map(
        /** Reuse the lesson metadata for each separate reading melody. */ check => ({ ...song, ...check })),
      ...(lesson.preparations ?? []).map(
        /** Load a separate preparation without treating it as the final assessment. */ track =>
          ({ ...song, ...track, preparation: true, assessment: undefined, twoHands: track.twoHands === true }))];
  }
);

/**
 * Attach the shared introduction slides to the web lesson transport.
 * @param {object} ui indexed application elements
 * @param {function(string, boolean): void} openExercise loads and starts an exercise in the requested mode
 * @param {function(): Promise<object[]>} readAttempts loads completed and aborted local history rows
 * @returns {object} course overview and completion API for practice results
 */
export function bindIntroLessons(ui, openExercise, readAttempts) {
  const { introLessons: dialog, introTitle: title, introBody: body, introActions: footer } = ui;
  const failures = new Map();
  const rehearsedLessons = new Set();
  let progress = readIntroProgress();
  let readingAttempt = 0;
  let stopExample;
  let activeLesson;
  let closedLesson;
  try {
    closedLesson = localStorage.getItem(CLOSED_LESSON_KEY);
  } catch {
    // The current session can still remember a closed lesson.
  }
  ui.introStepClose.addEventListener("click", /** Leave this lesson at its saved instruction. */ () => {
    rememberClosedLesson(activeLesson);
    dialog.close();
  });
  dialog.addEventListener("close", /** Stop examples on modal dismissal. */ () => stopExample?.());

  /**
   * Open the course overview in the current locale.
   * @param {string} [message] localized attempt feedback key
   */
  function open(message) {
    overview(message);
    if (!dialog.open) dialog.showModal();
    title.focus();
  }

  /**
   * Record a completed final exercise and prepare a review prompt after repeated failures.
   * @param {object} course metadata for the active exercise
   * @param {boolean} passed whether the exercise met the checkpoint requirements
   * @param {string|undefined} message ordinary failure feedback
   * @param {object|undefined} timing completed at-tempo observations
   * @returns {function(): void} navigation to run after the score is dismissed
   */
  function finishAttempt(course, passed, message, timing) {
    const id = course.courseId;
    const key = FAILURE_KEY + id;
    let previous = failures.get(id) ?? 0;
    try {
      previous = Number(localStorage.getItem(key)) || 0;
    } catch {
      // Continue counting within the session when storage is disabled.
    }
    const count = passed ? 0 : Math.min(MAX_FAILURES, previous + 1);
    failures.set(id, count);
    try {
      if (count) localStorage.setItem(key, String(count));
      else localStorage.removeItem(key);
    } catch {
      // The in-memory count still applies.
    }
    if (passed && course.requireAllChecks && !progress[id]?.done) {
      return /** Offer the remaining sight-reading check. */ () => returnToPractice(id, true);
    }
    if (count < MAX_FAILURES) return /** Show the normal course overview. */ () => open(message);

    const timedErrors = timing && timing.early + timing.late > timing.missed + timing.extra;
    const review = lessons.find(
      /** Locate the relevant instruction rather than the learner's saved step. */
      lesson => lesson.id === (timedErrors ? "intro-pulse" : course.reviewLesson));
    const lesson = lessons.find(/** Match the exercise's parent lesson. */ entry => entry.id === id);
    return /** Offer a relevant instruction and a direct retry. */ () => {
      prepare(lesson.title);
      addText(body, "p", timedErrors ? "intro_retry_timing" : "intro_retry_" + id);
      addButton(footer, text("intro_retry_now"), true, /** Retry the exercise in the same mode. */ () => launch(lesson, Boolean(timing)));
      addButton(footer, text("intro_retry_review"), false, /** Revisit the recommended instruction. */ () => showStep(review, 0));
      addCloseButton();
      dialog.showModal();
      title.focus();
    };
  }

  /**
   * Check whether a practice result belongs to one of the introduction exercises.
   * @param {string} id active score identifier
   * @returns {boolean} whether the score belongs to the course
   */
  function hasExercise(id) {
    return INTRO_EXERCISES.some(/** Match a course score. */ exercise => exercise.id === id);
  }

  /**
   * Save a lesson as completed in local progress.
   * @param {string} id stable lesson identifier
   */
  function complete(id) {
    const step = progress[id]?.step ?? 0;
    progress[id] = { step, done: true };
    save(id);
  }

  /**
   * Read the button preference separately from assessed lesson progress.
   * @param {string} id stable course lesson identifier
   * @returns {boolean} whether the learner has finished the rehearsal
   */
  function hasRehearsed(id) {
    if (rehearsedLessons.has(id)) return true;
    try {
      return localStorage.getItem(REHEARSAL_KEY + id) === "true";
    } catch {
      return false;
    }
  }

  /**
   * Return directly to a lesson's practice choices after completing a rehearsal.
   * @param {string} id stable course lesson identifier
   * @param {boolean} fullRehearsal whether the learner finished the main guided exercise
   */
  function returnToPractice(id, fullRehearsal) {
    const lesson = lessons.find(/** Match the course that supplied the preparation score. */ entry => entry.id === id);
    if (!lesson) return;
    if (fullRehearsal) {
      rehearsedLessons.add(id);
      try {
        localStorage.setItem(REHEARSAL_KEY + id, "true");
      } catch {
        // Keep the new primary action for this session when storage is disabled.
      }
    }
    showStep(lesson, lesson.steps.length - 1);
    dialog.showModal();
  }

  /**
   * Persist a changed lesson while keeping temporary progress if storage is restricted.
   * @param {string} id stable identifier for the changed lesson
   */
  function save(id) {
    try {
      progress = saveIntroLesson(id, progress[id]);
    } catch {
      // Storage is optional for navigating instructions and playing exercises.
    }
  }

  /**
   * Save the explicit resume destination independently from the existing lesson step.
   * @param {string|undefined} id closed lesson ID, or undefined when resuming it
   */
  function rememberClosedLesson(id) {
    closedLesson = id;
    try {
      if (id) localStorage.setItem(CLOSED_LESSON_KEY, id);
      else localStorage.removeItem(CLOSED_LESSON_KEY);
    } catch {
      // Retain the resume destination for this session when storage is disabled.
    }
  }

  /**
   * Resolve a saved step against the current lesson definition.
   * @param {object} lesson lesson whose instruction is being resumed
   * @returns {number} valid starting step
   */
  function resumeIndex(lesson) {
    const saved = progress[lesson.id]?.step;
    return Number.isInteger(saved) && saved >= 0 && saved < lesson.steps.length ? saved : 0;
  }

  /**
   * Replace the previous slide and move focus to the new heading.
   * @param {string} key localized screen heading
   */
  function prepare(key) {
    activeLesson = undefined;
    ui.introStepClose.hidden = true;
    stopExample?.();
    stopExample = undefined;
    title.textContent = text(key);
    body.replaceChildren();
    footer.replaceChildren();
    body.scrollTop = 0;
    if (dialog.open) title.focus();
  }

  /**
   * Show the next lesson or the completion message, followed by every lesson.
   * @param {string} [message] localized feedback key for the preceding attempt
   */
  function overview(message) {
    prepare("intro_lessons");
    if (message) {
      addText(body, "p", message);
      body.lastElementChild.setAttribute("role", "status");
    }
    const next = lessons.find(/** Offer the last explicitly closed lesson first. */ lesson => lesson.id === closedLesson)
      ?? lessons.find(/** Find the first unfinished lesson. */ lesson => !progress[lesson.id]?.done);
    const card = document.createElement("section");
    const earnedBadge = latestCourseBadge(earnedBadges());
    card.className = "intro-card";
    card.classList.toggle("intro-card-badged", Boolean(earnedBadge));
    if (next) {
      addText(card, "h3", next.title);
      addImage(card, next.steps[0].image);
      addText(card, "p", next.title + "_hint");
      const saved = progress[next.id]?.step;
      addButton(card, text(saved === undefined ? "intro_start" : "intro_continue"), true,
        /** Resume the course at the last viewed instruction. */ () => showStep(next, resumeIndex(next)));
    } else {
      addText(card, "h3", "intro_course_done");
      addImage(card, "posture");
      addText(card, "p", "intro_course_return");
    }
    if (earnedBadge) {
      const badge = document.createElement("div");
      badge.className = "intro-badge";
      addImage(badge, earnedBadge.image);
      addText(badge, "p", earnedBadge.title);
      card.append(badge);
    }
    if (lessons.length) body.append(card);
    const rows = new Map();
    for (const [index, lesson] of lessons.entries()) {
      if (lesson.blockHeading) addText(body, "h3", lesson.blockHeading, "intro-block-heading");
      if (lesson.sectionHeading) addText(body, "h4", lesson.sectionHeading, "intro-section-heading");
      const title = text(lesson.title);
      const number = text("intro_lesson_number", index + 1);
      const label = number + " · " + title;
      const button = addButton(body, title, false,
        /** Resume an explicitly closed lesson or revisit any other lesson from its first step. */
        () => showStep(lesson, lesson.id === closedLesson ? resumeIndex(lesson) : 0));
      const numberLabel = document.createElement("span");
      numberLabel.className = "intro-lesson-number";
      numberLabel.textContent = number;
      button.classList.add("intro-lesson-action");
      button.setAttribute("aria-label", label);
      button.prepend(numberLabel);
      const rewards = document.createElement("span");
      rewards.className = "intro-rewards";
      rewards.setAttribute("aria-hidden", "true");
      const status = document.createElement("span");
      status.className = "intro-completion";
      if (progress[lesson.id]?.done) {
        status.append(makePickerIcon("check"));
        status.classList.add("intro-check-earned");
        button.setAttribute("aria-label", label + " · " + text("intro_done"));
      }
      rewards.append(status);
      button.append(rewards);
      rows.set(lesson.id, { button, rewards });
    }
    addCloseButton();
    readAttempts().then(
      /** Add medals only to the overview that requested the history. */ attempts => {
        if (card.isConnected) showExerciseMedals(rows, attempts);
      },
      /** Keep the existing lesson controls available if local history cannot be read. */ () => {}
    );
  }

  /**
   * Present one illustration and the next step from this instruction.
   * @param {object} lesson lesson owning the steps
   * @param {number} index zero-based step index
   */
  function showStep(lesson, index) {
    const current = lesson.steps[index];
    const last = index === lesson.steps.length - 1;
    prepare(lesson.title);
    if (lesson.id === closedLesson) rememberClosedLesson(undefined);
    activeLesson = lesson.id;
    ui.introStepClose.hidden = false;
    progress[lesson.id] = { ...progress[lesson.id], step: index };
    save(lesson.id);
    const indicator = document.createElement("p");
    indicator.className = "intro-step";
    indicator.textContent = text("intro_step", index + 1, lesson.steps.length);
    body.append(indicator);
    addText(body, "h3", current.title);
    if (current.image && current.interaction !== "find-c") addImage(body, current.image, current.alt);
    addText(body, "p", current.body);
    if (current.note) addText(body, "p", current.note);
    if (current.interaction === "find-c") {
      const next = addButton(footer, text("intro_next"), true,
        /** Present the instructions before starting practice. */ () => showStep(lesson, index + 1));
      next.disabled = true;
      addIntroCKeyboard(body, /** Let the learner proceed after finding C. */ () => {
        next.disabled = false;
      });
    } else if (current.interaction === "staff-key") {
      const next = addButton(footer, text("intro_next"), true,
        /** Continue after the correct key has been selected. */ () => showStep(lesson, index + 1));
      next.disabled = true;
      addIntroCKeyboard(body, /** Unlock the next step. */ () => { next.disabled = false; }, current.key);
    } else if (current.interaction === "quiz") {
      const next = addButton(footer, text("intro_next"), true,
        /** Continue after a successful answer. */ () => showStep(lesson, index + 1));
      next.disabled = true;
      stopExample = addCourseQuestion(body, current, /** Unlock the next step. */ () => { next.disabled = false; });
    } else if (current.interaction === "ready-c") {
      addButton(footer, text("intro_c_ready"), true,
        /** Load and start practice after the learner confirms readiness. */ () => launch(lesson, false));
    }

    if (!last && !current.interaction) {
      addButton(footer, text("intro_next"), true, /** Continue to the next instruction. */ () => showStep(lesson, index + 1));
    } else if (last && lesson.seconds && !current.interaction) {
      for (const track of lesson.preparations ?? []) {
        addButton(body, text(track.label), false, /** Start the selected preparation exercise. */ () => {
          dialog.close();
          openExercise(track.id, false);
        });
      }
      addText(body, "p", "intro_practice_help");
      const assessmentNext = hasRehearsed(lesson.id);
      addButton(footer, text("intro_play_along"), !assessmentNext, /** Start guided practice. */ () => launch(lesson, false));
      const assessment = addButton(footer, text(lesson.checks ? "intro_sight_start" : "intro_play_solo"), assessmentNext,
        /** Start timed practice or a reading check. */ () => launch(lesson, true));
      assessment.disabled = Boolean(lesson.checks && !assessmentNext);
    } else if (last && !lesson.seconds) {
      addButton(footer, text("intro_finish"), true, /** Save the self-check and return to the course. */ () => {
        complete(lesson.id);
        overview();
      });
    }
    addButton(footer, text("intro_back"), false, /** Return one step or open the course overview. */ () => {
      if (index > 0) showStep(lesson, index - 1);
      else overview();
    });
  }

  /**
   * Close the instructions and hand the chosen exercise and mode to the regular transport.
   * @param {object} lesson course exercise to open
   * @param {boolean} continuous whether to play in time without waiting
   */
  function launch(lesson, continuous) {
    let index = readingAttempt % (lesson.checks?.length ?? 1);
    if (lesson.requireAllChecks && continuous) {
      const remaining = lesson.checks.findIndex(
        /** Start with the next check that still needs a passing result. */ track => !progress[track.id]?.done);
      if (remaining >= 0) index = remaining;
    }
    const check = continuous && lesson.checks?.[index];
    if (check) readingAttempt++;
    dialog.close();
    openExercise(check?.id ?? lesson.id, continuous);
  }

  /**
   * Show a quick reference without changing any saved lesson position.
   * @param {string} id identifier of the active course score
   */
  function showReference(id) {
    const song = INTRO_EXERCISES.find(/** Match the exercise or reading check. */ entry => entry.id === id);
    if (song?.lessonNumber) {
      const instruction = song.steps[0];
      prepare(instruction.title);
      addImage(body, instruction.image);
      addText(body, "p", instruction.body);
    } else if (id === "intro-first-melody") {
      prepare("intro_review_fingers");
      addImage(body, "fingers");
      addText(body, "p", "intro_fingers_body");
    } else {
      prepare("intro_review_posture");
      addImage(body, "posture");
      addText(body, "p", "intro_sit_body");
      addText(body, "p", "intro_shoulders_body");
      addImage(body, "feet");
      addText(body, "p", "intro_feet_body");
      addImage(body, "hand");
      addText(body, "p", "intro_hand_body");
    }
    addCloseButton();
    dialog.showModal();
    title.focus();
  }

  /** Add the centered Close action for the lesson overview and reference screens. */
  function addCloseButton() {
    const button = addButton(footer, text("close"), false,
      /** Return to the underlying lesson screen. */ () => dialog.close());
    button.classList.add("intro-close");
  }

  /**
   * Offer the course once, using the announcement for users who already completed the tour.
   * @param {boolean} returning whether the tour was already complete at startup
   */
  function inviteIfUnseen(returning) {
    const seenKey = returning ? READING_NOTICE_SEEN : INVITATION_SEEN;
    try {
      if (localStorage.getItem(seenKey) === "true") return;
    } catch {
      // The invitation remains available even when storage is disabled.
    }
    const invitation = ui.introInvitation;
    if (invitation.open) return;
    invitation.returnValue = "";
    ui.introInvitationTitle.textContent = text(returning ? "intro_new_title" : "intro_invite_title");
    ui.introInvitationBody.textContent = text(returning ? "intro_new_body" : "intro_invite_body");
    ui.introInvitationAccept.textContent = text(returning ? "intro_new_accept" : "intro_invite_accept");
    invitation.addEventListener("close", /** Open the lessons only if explicitly accepted. */ () => {
      if (invitation.returnValue !== "start") return;
      open();
      if (returning) body.querySelectorAll(".intro-block-heading")[1]?.scrollIntoView();
    }, { once: true });
    invitation.showModal();
    markInvited();
  }

  /** Remember the invitation or the equivalent explicit choice made from the tour. */
  function markInvited() {
    try {
      localStorage.setItem(INVITATION_SEEN, "true");
      localStorage.setItem(READING_NOTICE_SEEN, "true");
    } catch {
      // Without persistent storage, the next page load starts a fresh session.
    }
  }

  /** Skip a redundant invitation when the user explicitly opened the course during onboarding. */
  function openFromTour() {
    markInvited();
    open();
  }

  return { open, complete, finishAttempt, hasExercise, showReference, inviteIfUnseen, openFromTour, returnToPractice };
}

/**
 * Append a localized heading or description.
 * @param {HTMLElement} parent container
 * @param {string} tag semantic element name
 * @param {string} key localization key
 * @param {string} [className] styling for a particular heading or description
 */
function addText(parent, tag, key, className) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  node.textContent = text(key);
  parent.append(node);
}

/**
 * Display an offline illustration whose instructions are supplied by nearby text.
 * @param {HTMLElement} parent container
 * @param {string} name course asset basename
 * @param {string} [alt] accessible description for an interactive notation example
 */
function addImage(parent, name, alt) {
  const image = document.createElement("img");
  image.src = "intro/" + name + ".webp";
  image.alt = alt ? text(alt) : "";
  image.addEventListener("error", /** Keep text visible if an image is unavailable. */ () => image.remove(), { once: true });
  parent.append(image);
}

/**
 * Append a course action using the shared color and touch geometry.
 * @param {HTMLElement} parent container
 * @param {string} label localized button text
 * @param {boolean} primary whether the button is the main action
 * @param {function(): void} onClick action to invoke
 * @returns {HTMLButtonElement} appended action
 */
function addButton(parent, label, primary, onClick) {
  const button = document.createElement("button");
  button.type = "button";
  button.textContent = label;
  button.classList.toggle("intro-primary", primary);
  button.addEventListener("click", onClick);
  parent.append(button);
  return button;
}


/**
 * Display the strongest completed score per visible exercise in the order of its lesson actions.
 * @param {Map<string, object>} rows course buttons and trailing reward strips
 * @param {object[]} attempts saved practice history, including restored records
 */
function showExerciseMedals(rows, attempts) {
  const best = new Map();
  for (const { pieceId, status, points, maximum } of attempts) {
    if (!pieceId?.startsWith("intro-") || status !== "completed" || maximum <= 0) continue;
    const percent = Math.floor(100 * points / maximum);
    best.set(pieceId, Math.max(best.get(pieceId) ?? 0, percent));
  }
  for (const lesson of lessons) {
    if (!lesson.seconds) continue;
    const { button, rewards } = rows.get(lesson.id);
    const exercises = [...(lesson.preparations ?? []),
      { id: lesson.id, label: lesson.checks ? "intro_play_along" : lesson.title }];
    if (lesson.checks) {
      // The alternating melodies are both attempts at the same Sight-read exercise.
      const percent = Math.max(...lesson.checks.map(
        /** Read the best of the interchangeable reading melodies. */ check => best.get(check.id) ?? 0));
      exercises.push({ percent, label: "intro_sight_start" });
    }
    const descriptions = [];
    for (const exercise of exercises) {
      const percent = exercise.percent ?? best.get(exercise.id) ?? 0;
      const { icon, medal } = describeScore(percent, 100);
      if (!icon) continue;
      const badge = document.createElement("span");
      badge.className = "intro-exercise-medal";
      badge.textContent = icon;
      badge.title = text(exercise.label) + " · " + medal;
      descriptions.push(badge.title);
      rewards.insertBefore(badge, rewards.lastElementChild);
    }
    if (!descriptions.length) continue;
    button.style.setProperty("--medal-count", descriptions.length);
    button.setAttribute("aria-description", descriptions.join(", "));
  }
}
