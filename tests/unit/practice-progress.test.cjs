"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { progressRows, recordRows, scoreSeries } = require("../../app/src/main/web/practice-progress.js");
const { text } = require("../../app/src/main/web/translations.js");

const DAY_MS = 86400000;
const NOW = 20 * DAY_MS;

/** Make one completed attempt with adjustable dates, settings and score. */
function attempt(id, daysAgo, options = {}) {
  const startedAt = NOW - daysAgo * DAY_MS;
  return {
    id, startedAt, updatedAt: startedAt + 1000, status: "completed", activeMs: 20000,
    pieceId: "vader-jacob", title: "Vader Jacob", handMode: "one", phraseIndex: null,
    tempo: 1, input: "screen", mode: "continuous", points: 3, maximum: 4,
    measures: [[1, 0, 1000], [2, 1000, 2000]],
    timing: { assessed: 4, early: 0, late: 1, missed: 0, extra: 0, attacks: [[1000, 60, 200]] },
    ...options
  };
}

test("progress compares only completed attempts of the same settings across both weeks", () => {
  const older = attempt("older", 8, {
    points: 2, timing: { assessed: 4, early: 0, late: 2, missed: 0, extra: 3, attacks: [] }
  });
  const rows = progressRows([
    attempt("latest", 1), attempt("second", 2), older,
    attempt("other-tempo", 9, { tempo: 1.5 }),
    attempt("other-input", 9, { input: "microphone" }),
    attempt("interrupted", 1, { status: "aborted" })
  ], new Map(), NOW);
  const labels = rows.map(/** Read the accessible labels emitted by the comparison. */ row => row.label);
  assert.ok(labels.includes(text("progress_activity_totals", 3, 1, 0)));
  assert.ok(labels.includes(text("progress_period_recent", 2)));
  assert.ok(labels.includes(text("progress_period_earlier", 1)));
  assert.ok(labels.includes(text("progress_fewer_errors", 25)));
  assert.ok(labels.includes(text("progress_measure_count", 2, 2, 2)));
  assert.ok(!labels.includes(text("progress_measure_count", 1, 2, 2)));
});

test("saved medals remain visible even if the corresponding attempts were never recorded", () => {
  const rows = recordRows([], [[["vader-jacob", "1", 1, 4], 4]], new Map([["vader-jacob", "Vader Jacob"]]));
  assert.ok(progressRows([], new Map(), NOW).some(/** Check that missing history is shown explicitly. */ row => row.label === text("progress_no_attempts")));
  assert.ok(rows.some(/** Check that the independent record retains its gold medal. */ row =>
    row.percent === 100 && row.label.includes("🥇 " + text("gold"))));
});

test("the medal overview hides records below the bronze threshold",
  /** Check zero, just below bronze, exactly bronze and the empty state. */ () => {
    const records = [
      [["vader-jacob", "1", 1, 100], 0],
      [["vader-jacob", "1", 0.75, 100], 49],
      [["vader-jacob", "1", 0.5, 100], 50]
    ];
    const titles = new Map([["vader-jacob", "Vader Jacob"]]);
    const rows = recordRows([], records, titles);
    assert.deepEqual(rows.map(/** Read displayed scores only. */ row => row.percent), [50]);
    assert.match(rows[0].label, /🥉/);
    assert.deepEqual(recordRows([], records.slice(0, 2), titles),
      [{ label: text("progress_no_medals"), percent: null }]);
  });

test("score history orders all comparable attempts and keeps different settings in their own series", () => {
  const attempts = [
    attempt("latest", 1),
    attempt("historical", 90, { points: 2 }),
    attempt("other-song", 3, { pieceId: "another-piece" }),
    attempt("other-speed", 4, { tempo: 1.5 }),
    attempt("other-input", 5, { input: "microphone" }),
    attempt("other-mode", 6, { mode: "guided" }),
    attempt("other-fragment", 7, { phraseIndex: 0 }),
    attempt("other-hands", 8, { handMode: "two" }),
    attempt("other-measures", 9, { measures: [[4, 0, 1000]] }),
    attempt("other-maximum", 10, { maximum: 6 }),
    attempt("aborted", 0, { status: "aborted" })
  ];
  const series = scoreSeries(attempts, new Map());
  assert.equal(series.length, 9);
  assert.deepEqual(series[0].rows.map(/** Assert the oldest score is plotted first. */ row => row.id), ["historical", "latest"]);
  assert.ok(series.slice(1).every(/** Check that unlike settings remain separate. */ entry => entry.rows.length === 1));
  assert.ok(progressRows(attempts, new Map(), NOW, series.at(-1).rows).some(
    /** Older variants stay selectable even without recent timing comparisons. */ row => row.label === text("progress_no_recent")));
});
