import { currentLanguage, text } from "./translations.js";
import { describeScore } from "./practice-score.js";

const GRID = [100, 75, 50, 25, 0];
const WIDTH = 800;
const HEIGHT = 320;
const INSET = 12;

/**
 * Render one chronological score series with a keyboard-accessible attempt selector.
 * @param {HTMLElement} container Empty chart container.
 * @param {object[]} attempts Completed attempts of one variant, oldest first.
 */
export function renderScoreChart(container, attempts) {
  container.replaceChildren();
  const axis = document.createElement("div");
  axis.className = "score-axis";
  axis.setAttribute("aria-hidden", "true");
  for (const tick of GRID) {
    const label = document.createElement("span");
    label.textContent = tick + "%";
    axis.append(label);
  }

  const plot = document.createElement("canvas");
  plot.width = WIDTH;
  plot.height = HEIGHT;
  plot.className = "score-plot";
  plot.setAttribute("aria-hidden", "true");
  const frame = document.createElement("div");
  frame.className = "score-frame";
  frame.append(axis, plot);
  const position = document.createElement("input");
  position.type = "range";
  position.min = "0";
  position.max = String(attempts.length - 1);
  position.value = position.max;
  position.disabled = attempts.length === 1;
  position.setAttribute("aria-label", text("progress_attempt_selector"));

  const dates = document.createElement("div");
  dates.className = "score-dates";
  const date = new Intl.DateTimeFormat(currentLanguage(), { dateStyle: "medium" });
  const first = document.createElement("span");
  const last = document.createElement("span");
  first.textContent = date.format(attempts[0].updatedAt);
  last.textContent = date.format(attempts.at(-1).updatedAt);
  dates.append(first);
  if (attempts.length > 1) dates.append(last);

  const detail = document.createElement("div");
  detail.className = "score-detail";
  detail.setAttribute("aria-live", "polite");
  const best = attempts.reduce(/** Find the highest comparable score. */ (value, row) => Math.max(value, row.points), -1);
  const record = attempts.findIndex(/** Mark the first attempt that achieved this series record. */
    row => row.points === best);
  const context = plot.getContext("2d");
  const style = getComputedStyle(document.documentElement);

  /** Map the attempt index to plot pixels with space for the point markers. */
  function x(index) {
    if (attempts.length === 1) return WIDTH / 2;
    return INSET + index / (attempts.length - 1) * (WIDTH - 2 * INSET);
  }

  /** Map an attempt score to plot pixels on the common zero-to-one-hundred scale. */
  function y(row) {
    return INSET + (1 - row.points / row.maximum) * (HEIGHT - 2 * INSET);
  }

  /** Update the focused attempt label and redraw the grid, chronological line and marks. */
  function select(index) {
    const row = attempts[index];
    const { score } = describeScore(row.points, row.maximum);
    detail.textContent = text("progress_attempt_detail", index + 1, attempts.length, date.format(row.updatedAt), score);
    if (index === record) detail.textContent += " · " + text("progress_variant_best");
    position.setAttribute("aria-valuetext", detail.textContent);
    if (!context) return;
    context.clearRect(0, 0, WIDTH, HEIGHT);
    context.strokeStyle = style.getPropertyValue("--score-grid");
    context.lineWidth = 2;
    context.beginPath();
    for (const tick of GRID) {
      const height = INSET + (1 - tick / 100) * (HEIGHT - 2 * INSET);
      context.moveTo(INSET, height);
      context.lineTo(WIDTH - INSET, height);
    }
    context.stroke();
    context.strokeStyle = style.getPropertyValue("--score-line");
    context.lineWidth = 5;
    context.beginPath();
    for (const [i, attempt] of attempts.entries()) {
      if (i === 0) context.moveTo(x(i), y(attempt));
      else context.lineTo(x(i), y(attempt));
    }
    context.stroke();
    for (const [i, attempt] of attempts.entries()) {
      context.fillStyle = style.getPropertyValue("--score-line");
      if (i === record) context.fillStyle = style.getPropertyValue("--score-best");
      context.beginPath();
      context.arc(x(i), y(attempt), i === record ? 10 : 6, 0, 2 * Math.PI);
      context.fill();
    }
    context.strokeStyle = style.getPropertyValue("--score-focus");
    context.lineWidth = 3;
    context.beginPath();
    context.arc(x(index), y(row), 11, 0, 2 * Math.PI);
    context.stroke();
  }

  position.addEventListener("input", /** Let assistive technology or the slider choose any attempt. */
    () => select(Number(position.value)));
  plot.addEventListener("click", /** Select the attempt nearest the clicked horizontal position. */ event => {
    const bounds = plot.getBoundingClientRect();
    const relative = ((event.clientX - bounds.left) / bounds.width * WIDTH - INSET) / (WIDTH - 2 * INSET);
    const index = Math.max(0, Math.min(attempts.length - 1, Math.round(relative * (attempts.length - 1))));
    position.value = String(index);
    select(index);
  });
  const legend = document.createElement("div");
  legend.className = "score-legend";
  legend.textContent = text("progress_variant_best");
  container.append(frame, dates, position, detail, legend);
  select(attempts.length - 1);
}
