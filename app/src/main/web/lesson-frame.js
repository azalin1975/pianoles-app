/**
 * Run one lesson frame and keep future frames scheduled even if an update fails.
 * @param {function(): void} update Apply input, playback and drawing for one frame.
 * @param {function(Error): void} recover Report the error and pause affected resources.
 * @param {function(): void} scheduleNext Request the next animation frame.
 */
export function runLessonFrame(update, recover, scheduleNext) {
  try {
    update();
  } catch (error) {
    recover(error);
  } finally {
    scheduleNext();
  }
}
