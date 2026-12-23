import { text } from "./translations.js";
const TOUR_SEEN_KEY = "pianoles.tourSeen";
const SPOTLIGHT_PADDING = 4;
const CARD_MARGIN = 12;
const STEPS = [
  ["musicToggle", false, "#icon-keyboard", "welcome_to_pianoles", "tour_welcome_description"],
  ["trackPickers", false, "#icon-caret-down", "choose_a_piece", "tour_piece_description"],
  ["transportControls", false, "#icon-play", "listen_and_play_along", "tour_transport_description"],
  ["musicToggle", false, "#icon-music", "music_symbols", "music_symbols_reminder"],
  ["tourInputTarget", true, "#icon-microphone", "choose_how_to_play", "tour_input_description"],
  ["tourPracticeTarget", true, "#icon-play", "choose_a_practice_mode", "tour_practice_description"],
  ["tourTempoTarget", true, "#icon-sliders", "make_practice_your_own", "tour_tempo_description"],
  ["tourDisplayTarget", true, "#icon-keyboard", "choose_your_display", "tour_display_description"],
  ["openIntroLessons", true, "#icon-book-open", "intro_lessons", "tour_lessons_description"],
  ["showPracticeData", false, "#icon-chart-line", "practice_data", "tour_data_description"]
];

/**
 * Start the first-run tour and bind its settings shortcut.
 * @param {object} ui Lesson elements indexed by ID.
 * @param {function(): void} suspendLesson Pauses the lesson and closes settings before the tour.
 * @param {function(boolean, boolean=): void} setSettingsOpen Reveals the original settings controls when needed.
 */
export function bindLessonTour(ui, suspendLesson, setSettingsOpen) {
  let stepIndex = 0;

  /**
   * Trace the live control and place the instructions on the side with more room.
   * Measure after scrolling so the same calculation works inside the scrollable settings overlay.
   * @param {boolean} reveal Whether to scroll the selected control into view.
   */
  function positionStep(reveal) {
    const [targetId] = STEPS[stepIndex];
    const target = ui[targetId];
    if (reveal) target.scrollIntoView({ block: "center", inline: "nearest", behavior: "instant" });

    const bounds = target.getBoundingClientRect();
    const width = ui.lessonTour.clientWidth;
    const height = ui.lessonTour.clientHeight;
    const left = Math.max(2, bounds.left - SPOTLIGHT_PADDING);
    const right = Math.min(width - 2, bounds.right + SPOTLIGHT_PADDING);
    const top = Math.max(2, bounds.top - SPOTLIGHT_PADDING);
    const bottom = Math.min(height - 2, bounds.bottom + SPOTLIGHT_PADDING);
    Object.assign(ui.tourSpotlight.style, {
      left: `${left}px`, top: `${top}px`,
      width: `${Math.max(0, right - left)}px`, height: `${Math.max(0, bottom - top)}px`
    });
    const placeAbove = top > height - bottom;
    ui.tourCard.style.top = placeAbove ? "auto" : `${bottom + CARD_MARGIN}px`;
    ui.tourCard.style.bottom = placeAbove ? `${height - top + CARD_MARGIN}px` : "auto";
    const available = Math.max(top, height - bottom) - 2 * CARD_MARGIN;
    ui.tourCard.style.maxHeight = `${Math.max(56, available)}px`;
  }

  /** Render the current step and update the navigation controls. */
  function renderStep() {
    const [target, showSettings, icon, title, description] = STEPS[stepIndex];
    const isLastStep = stepIndex === STEPS.length - 1;
    ui.tourProgress.textContent = text("tour_progress", stepIndex + 1, STEPS.length);
    ui.tourIcon.setAttribute("href", icon);
    ui.tourTitle.textContent = text(title);
    ui.tourDescription.textContent = text(description);
    ui.tourLessons.hidden = target !== "openIntroLessons";
    ui.tourBack.disabled = stepIndex === 0;
    ui.tourNext.textContent = isLastStep ? text("get_started") : text("next");
    setSettingsOpen(showSettings, true);
    ui.tourCard.scrollTop = 0;
    positionStep(true);
  }

  /** Open the tour at the welcome step without changing its saved status. */
  function startTour() {
    suspendLesson();
    stepIndex = 0;
    ui.lessonTour.returnValue = "";
    ui.lessonTour.showModal();
    renderStep();
    ui.tourTitle.focus({ preventScroll: true });
  }

  /** Mark the tour as seen after an explicit skip or completion and close it. */
  function finishTour(destination = "") {
    try {
      localStorage.setItem(TOUR_SEEN_KEY, "true");
    } catch {
      // Keep the tour dismissible when the browser blocks persistent storage.
    }
    ui.lessonTour.close(destination);
  }

  window.addEventListener("resize", /** Reposition the spotlight after a viewport or orientation change. */ () => {
    if (ui.lessonTour.open) positionStep(true);
  });
  window.addEventListener("scroll", /** Keep the outline aligned during layout or viewport scrolling. */ () => {
    if (ui.lessonTour.open) positionStep(false);
  }, { capture: true, passive: true });
  ui.lessonTour.addEventListener("close", /** Restore the lesson and its settings shortcut on dismissal. */ () => {
    setSettingsOpen(false);
    ui.musicToggle.scrollIntoView({ block: "nearest", behavior: "instant" });
    ui.musicToggle.focus({ preventScroll: true });
  });
  ui.showTour.addEventListener("click", startTour);
  ui.tourSkip.addEventListener("click", /** Finish the tour without choosing lessons. */ () => finishTour());
  ui.tourLessons.addEventListener("click", /** Finish the tour and open the lessons directly. */ () => finishTour("lessons"));
  ui.tourBack.addEventListener("click", /** Return to the preceding step. */ () => {
    stepIndex -= 1;
    renderStep();
    if (ui.tourBack.disabled) ui.tourNext.focus();
  });
  ui.tourNext.addEventListener("click", /** Advance or finish from the last step. */ () => {
    if (stepIndex === STEPS.length - 1) {
      finishTour();
      return;
    }
    stepIndex += 1;
    renderStep();
  });

  let tourSeen = false;
  try {
    tourSeen = localStorage.getItem(TOUR_SEEN_KEY) === "true";
  } catch {
    // Offer the tour even when the browser cannot read persistent storage.
  }
  if (!tourSeen) startTour();
}
