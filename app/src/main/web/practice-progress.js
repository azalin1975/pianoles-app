import { renderPracticeLevel } from "./practice-level.js";
import { adaptivePlan, renderAdaptivePlan } from "./adaptive-practice.js";
import { renderScoreChart } from "./practice-score-chart.js";
import { text } from "./translations.js";
import { barRangeLabel } from "./practice-passage.js";
import { describeScore } from "./practice-score.js";

const WEEK = 7 * 86400000;
const HANDS = {
  one: "one_hand_only", two: "2_hands", all: "all_notes",
  right: "right_hand_melody", left: "left_hand_bass", both: "both_hands"
};

/** Format the variant shared by an attempt or personal record. */
function variant(hand, phrase, tempo) {
  const parts = [text(HANDS[hand]), Math.round(100 * tempo) + "%"];
  if (phrase !== null) parts.unshift(text("progress_phrase", phrase + 1));
  return parts.join(" · ");
}

/**
 * Identify an exercise series without mixing differences in score, settings or timing geometry.
 * @param {object} row Completed practice attempt.
 * @returns {string} Stable local grouping key.
 */
function seriesKey(row) {
  return JSON.stringify([row.pieceId, row.pieceId === null ? row.id : null, row.handMode,
    row.phraseIndex, row.tempo, row.mode, row.input, row.maximum, row.measures, row.adaptive === true]);
}

/**
 * Group completed attempts by comparable exercise settings and order by most recent use.
 * @param {object[]} attempts Local history.
 * @param {Map} titles Current localized titles by piece ID.
 * @returns {object[]} Labeled series with attempts in chronological order.
 */
export function scoreSeries(attempts, titles) {
  const groups = new Map();
  for (const row of attempts) {
    if (row.status !== "completed" || row.maximum <= 0) continue;
    const key = seriesKey(row);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(row);
  }
  const series = [];
  for (const [key, rows] of groups) {
    rows.sort(/** Keep earlier attempts to the left, with stable order for equal timestamps. */
      (a, b) => a.updatedAt - b.updatedAt || a.id.localeCompare(b.id));
    const latest = rows.at(-1);
    const title = titles.get(latest.pieceId) ?? latest.title;
    const piece = JSON.stringify([latest.pieceId, latest.pieceId === null ? latest.id : null]);
    let range = "";
    if (latest.adaptive && latest.measures.length) {
      range = barRangeLabel(latest.measures[0][0], latest.measures.at(-1)[0]) + " · ";
    }
    const settings = [variant(latest.handMode, latest.phraseIndex, latest.tempo),
      text(latest.mode === "continuous" ? "play_at_tempo" : "guided_practice"),
      text(latest.input === "screen" ? "progress_screen" : latest.input), text("progress_score_scale", latest.maximum)].join(" · ");
    series.push({ key, piece, title, settings: range + settings, rows });
  }
  return series.sort(/** Open with the most recently completed variant. */
    (a, b) => b.rows.at(-1).updatedAt - a.rows.at(-1).updatedAt || a.key.localeCompare(b.key));
}

/** Render the variant selector, score chart and matching timing and practice rows. */
export function renderProgressReport(container, attempts, titles, launch, review = null) {
  const variants = scoreSeries(attempts, titles);
  const reviewedKey = review ? seriesKey(review.source) : null;
  const previous = reviewedKey ?? container.querySelector(".score-variant-picker")?.value;
  container.replaceChildren();
  renderPracticeLevel(container, attempts);
  if (!variants.length) {
    const details = document.createElement("div");
    renderProgress(details, progressRows(attempts, titles, Date.now(), []));
    container.append(details);
    return;
  }
  const heading = document.createElement("h3");
  heading.textContent = text("progress_score_chart");
  const pieces = new Map();
  for (const entry of variants) {
    if (!pieces.has(entry.piece)) pieces.set(entry.piece, []);
    pieces.get(entry.piece).push(entry);
  }

  /** Create a labeled selector with the same styling as the other score controls. */
  function createPicker(key, className) {
    const label = document.createElement("label");
    label.className = "score-variant";
    label.textContent = text(key);
    const picker = document.createElement("select");
    picker.className = className;
    label.append(picker);
    return { label, picker };
  }

  /** Append one keyed option to a progress selector. */
  function addOption(picker, key, title) {
    const option = document.createElement("option");
    option.value = key;
    option.textContent = title;
    picker.append(option);
  }

  const pieceControl = createPicker("choose_a_piece", "score-piece-picker");
  const variantControl = createPicker("progress_variant", "score-variant-picker");
  const initial = variants.find(/** Restore the displayed or retested variant if it still exists. */
    entry => entry.key === previous) ?? variants[0];
  for (const [piece, entries] of pieces) addOption(pieceControl.picker, piece, entries[0].title);
  pieceControl.picker.value = initial.piece;
  pieceControl.picker.disabled = pieces.size === 1;
  const chart = document.createElement("div");
  chart.className = "score-chart";
  const report = document.createElement("div");
  report.className = "score-report";
  const graphColumn = document.createElement("section");
  graphColumn.className = "score-graph-column";
  const guidance = document.createElement("div");
  guidance.hidden = true;
  graphColumn.append(heading, pieceControl.label, variantControl.label, chart, guidance);
  const columns = document.createElement("div");
  columns.className = "score-columns";
  columns.append(graphColumn, report);
  container.append(columns);

  /** Update the graph and timing details together when changing exercises. */
  function showVariant() {
    const options = pieces.get(pieceControl.picker.value);
    const entry = options[variantControl.picker.selectedIndex];
    const { rows } = entry;
    renderScoreChart(chart, rows);
    const reviewedBar = entry.key === reviewedKey ? review.target[0] : null;
    const plan = titles.has(rows.at(-1).pieceId) ? adaptivePlan(rows, Date.now(), reviewedBar) : null;
    guidance.replaceChildren();
    guidance.hidden = !plan;
    if (plan) renderAdaptivePlan(guidance, plan, launch);
    renderProgress(report, progressRows(attempts, titles, Date.now(), rows));
  }

  /** Limit the second picker to the chosen piece and default to its latest practice variant. */
  function showPiece(key) {
    const picker = variantControl.picker;
    const options = pieces.get(pieceControl.picker.value);
    picker.replaceChildren();
    for (const entry of options) addOption(picker, entry.key, entry.settings);
    picker.disabled = options.length === 1;
    if (key !== undefined) picker.value = key;
    showVariant();
  }

  pieceControl.picker.addEventListener("change", /** Select the latest variant of the newly chosen piece. */ () => showPiece());
  variantControl.picker.addEventListener("change", showVariant);
  showPiece(initial.key);
}

/** Build display rows for the two rolling weeks of the selected variant. */
export function progressRows(attempts, titles, now = Date.now(), selected = scoreSeries(attempts, titles)[0]?.rows ?? []) {
  const rows = [];
  /** Add a localized heading, text or percentage bar. */
  function add(label, percent = null, heading = false, card = false) {
    rows.push({ label, percent, heading, card });
  }

  const recent = attempts.filter(/** Keep attempts started within the current rolling week. */
    row => row.startedAt > now - WEEK && row.startedAt <= now);
  const active = recent.reduce(/** Count active practice from completed and interrupted attempts. */
    (sum, row) => sum + row.activeMs, 0);
  add(text("progress_activity"), null, true, true);
  add(text("progress_activity_totals", recent.length, Math.floor(active / 60000), Math.floor(active / 1000) % 60));

  const current = selected.filter(/** Keep completed runs in the current week. */
    row => row.startedAt > now - WEEK && row.startedAt <= now);
  const earlier = selected.filter(/** Keep completed runs in the preceding week. */
    row => row.startedAt > now - 2 * WEEK && row.startedAt <= now - WEEK);
  add(text("progress_comparison"), null, true);
  if (!selected.length) {
    add(text("progress_no_attempts"));
  } else if (!current.length) {
    add(text("progress_no_recent"));
  } else {
    const currentMetrics = metrics(current);
    if (earlier.length) {
      const earlierMetrics = metrics(earlier);
      const difference = currentMetrics.error - earlierMetrics.error;
      if (Number.isFinite(difference)) {
        const key = difference < 0 ? "progress_fewer_errors" : difference > 0 ? "progress_more_errors" : "progress_same_errors";
        rows.push({ label: text(key, Math.abs(difference)), percent: null, trend: true });
      }
      add(text("progress_period_recent", current.length), null, true);
      addMetrics(add, currentMetrics);
      add(text("progress_period_earlier", earlier.length), null, true);
      addMetrics(add, earlierMetrics);
    } else {
      add(text("progress_no_comparison"));
      add(text("progress_period_recent", current.length), null, true);
      addMetrics(add, currentMetrics);
    }
    const measures = recurringMeasures(current);
    if (measures.length) {
      add(text("progress_measures"), null, true, true);
      for (const [measure, count] of measures) add(text("progress_measure_count", measure, count, current.length));
    }
  }

  return rows;
}

/**
 * Display medal-winning records, including records that predate attempt history.
 * @param {object[]} attempts Local history used to recover imported piece titles.
 * @param {Array} records Portable personal record entries.
 * @param {Map} titles Current localized titles by piece ID.
 * @returns {object[]} Score and medal rows for the records screen.
 */
export function recordRows(attempts, records, titles) {
  const rows = [];
  const savedTitles = new Map();
  for (const row of attempts) savedTitles.set(row.pieceId, row.title);
  for (const [key, points] of records) {
    const [piece, arrangement, phrase, hand] = key;
    const [tempo, maximum] = key.slice(-2);
    const { score, icon, medal } = describeScore(points, maximum);
    if (!medal) continue;
    const title = titles.get(piece) ?? savedTitles.get(piece) ?? text("progress_local_piece");
    const details = variant(({ "1": "one", "2": "two", full: "all" })[arrangement] ?? hand,
      arrangement === "phrase" ? phrase : null, tempo);
    rows.push({ label: title + " · " + details + "\n" + score + " · " + icon + " " + medal,
      percent: Math.floor(100 * points / maximum) });
  }
  if (!rows.length) rows.push({ label: text("progress_no_medals"), percent: null });
  return rows;
}

/** Aggregate by note count so each assessed attack has equal weight. */
function metrics(rows) {
  let points = 0, maximum = 0, assessed = 0, errors = 0, extra = 0;
  for (const row of rows) {
    points += row.points;
    maximum += row.maximum;
    assessed += row.timing.assessed;
    errors += row.timing.early + row.timing.late + row.timing.missed;
    extra += row.timing.extra;
  }
  return { score: Math.round(100 * points / maximum), error: Math.round(100 * errors / assessed), extra };
}

/** Append score, timing error share and extra attacks for one nonempty period. */
function addMetrics(add, { score, error, extra }) {
  add(text("progress_score", score), score);
  if (Number.isFinite(error)) add(text("progress_error", error), error);
  add(text("progress_extra", extra));
}

/** Find up to three measures with an early, late or missed target in at least two runs. */
function recurringMeasures(rows) {
  const counts = new Map();
  for (const row of rows) {
    const affected = new Set();
    for (const [position, , offset] of row.timing.attacks) {
      if (offset !== null && Math.abs(offset) <= 100) continue;
      const measure = row.measures.find(/** Map a target to its half-open score interval. */
        ([, start, end]) => position >= start && position < end);
      if (measure) affected.add(measure[0]);
    }
    for (const measure of affected) counts.set(measure, (counts.get(measure) ?? 0) + 1);
  }
  return [...counts].filter(/** Require repetition across distinct attempts. */ ([, count]) => count >= 2)
    .sort(/** Prefer frequent measures, breaking ties in score order. */ (a, b) => b[1] - a[1] || a[0] - b[0])
    .slice(0, 3);
}

/** Render the report with visible numeric labels and decorative proportional bars. */
export function renderProgress(container, rows) {
  container.replaceChildren();
  let section = container;
  for (const { label, percent, heading, trend, card } of rows) {
    if (heading) section = container;
    if (card) {
      section = document.createElement("section");
      section.className = "progress-card";
      container.append(section);
    }
    const row = document.createElement(heading ? "h3" : "div");
    row.className = trend ? "progress-row progress-trend" : "progress-row";
    row.textContent = label;
    if (percent !== null) {
      const meter = document.createElement("progress");
      meter.max = 100;
      meter.value = percent;
      meter.setAttribute("aria-hidden", "true");
      row.append(meter);
    }
    section.append(row);
  }
}
