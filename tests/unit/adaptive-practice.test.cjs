"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { adaptivePlan } = require("../../app/src/main/web/adaptive-practice.js");
const { adaptiveScore } = require("../../app/src/main/web/adaptive-score.js");
const { scoreSeries } = require("../../app/src/main/web/practice-progress.js");
const { selectSheetMusic } = require("../../app/src/main/web/sheet-music.js");
const { prepareScoreLesson } = require("../../app/src/main/web/lesson-content.js");
const score = require("../../app/src/main/assets/songs/vader-jacob.json");

const DAY_MS = 86400000;
const NOW = 50 * DAY_MS;
const MEASURES = [[6, 0, 1000], [7, 1000, 2000], [8, 2000, 3000]];

/** Supply a comparable complete attempt with a chord and an intentionally unordered backup. */
function attempt(id, age, errors, changes = {}) {
  const updatedAt = NOW - age * DAY_MS;
  return { id, startedAt: updatedAt - 3000, updatedAt, pieceId: "vader-jacob", title: "Vader Jacob",
    status: "completed", handMode: "one", phraseIndex: null, tempo: 1, mode: "continuous", input: "screen",
    measures: MEASURES, maximum: 6, points: 6 - errors, timing: { attacks: [
      [1800, 60, 211], // A late note after the entrance must not contribute.
      [1300, 62, errors === 2 ? -112 : 100], [1000, 64, errors ? null : 0],
      [1000, 60, -100], [0, 60, 0], [2100, 67, 0]
    ] }, ...changes };
}

test("adaptive guidance reports a real denominator and compares the entrance before and after", () => {
  const rows = [attempt("a", 9, 2), attempt("b", 8, 2), attempt("c", 7, 2),
    attempt("d", 3, 1), attempt("e", 2, 0), attempt("f", 1, 0)];
  const plan = adaptivePlan(rows, NOW);
  assert.deepEqual(plan.lead, MEASURES[0]);
  assert.deepEqual(plan.target, MEASURES[1]);
  assert.deepEqual(plan.before, { attempts: 3, affected: 3, assessed: 9, errors: 6 });
  assert.deepEqual(plan.current, { attempts: 3, affected: 1, assessed: 9, errors: 1 });
  assert.deepEqual(plan.last, { attempts: 1, affected: 0, assessed: 3, errors: 0 });
});

test("adaptive guidance ignores one-off errors, old data, interrupted and unrelated attempts", () => {
  const rows = [attempt("old1", 25, 2), attempt("old2", 22, 2), attempt("e", 2, 1),
    attempt("f", 1, 0), attempt("aborted", 0, 2, { status: "aborted" }),
    attempt("microphone", 1, 2, { input: "microphone" }),
    attempt("slow", 1, 2, { tempo: .5 }), attempt("excerpt", 1, 2, { adaptive: true })];
  const series = scoreSeries(rows, new Map());
  assert.equal(series.reduce(/** Count only completed runs in chart series. */ (count, entry) => count + entry.rows.length, 0), 7);
  for (const { rows } of series) assert.equal(adaptivePlan(rows, NOW), null);
  const gap = [[5, 0, 1000], [7, 1000, 2000]];
  assert.equal(adaptivePlan([attempt("a", 2, 2, { measures: gap }), attempt("b", 1, 2, { measures: gap })], NOW), null);
});

test("after a retest the report can retain the original transition while other errors recur", () => {
  const cleanEntrance = [[0, 60, 0], [1000, 64, 0], [1300, 62, 0], [2100, 67, null]];
  const rows = [attempt("a", 9, 0), attempt("b", 8, 0), attempt("c", 7, 0),
    attempt("d", 3, 0, { timing: { attacks: cleanEntrance } }),
    attempt("e", 2, 0, { timing: { attacks: cleanEntrance } }),
    attempt("f", 1, 0, { timing: { attacks: cleanEntrance } })];
  assert.equal(adaptivePlan(rows, NOW).target[0], 8);
  const review = adaptivePlan(rows, NOW, 7);
  assert.equal(review.target[0], 7);
  assert.deepEqual(review.last, { attempts: 1, affected: 0, assessed: 2, errors: 0 });
});

test("focused score retains the real two bars, original note pitches and both available arrangements", () => {
  for (const hands of ["1", "2", "full"]) {
    const song = { seconds: 80 };
    const notation = selectSheetMusic(score, { hands });
    const measures = notation.measures.map(/** Recreate portable history measure rows. */
      ({ number, start, end }) => [number, start * 10, end * 10]);
    const [lead, target] = measures.slice(5, 7);
    const plan = { lead, target, source: { measures } };
    const excerpt = adaptiveScore(score, notation, plan);
    const prepared = prepareScoreLesson(song, { ...excerpt.score, seconds: excerpt.seconds }, { hands });
    assert.equal(prepared.notes.length > 0, true);
    assert.ok(prepared.notes.every(/** Ensure onset bounds are local to the two selected bars. */
      note => note.time >= 0 && note.time < excerpt.seconds));
    assert.deepEqual(excerpt.notation.measures.map(/** Preserve written measure numbering after clipping. */
      bar => bar.number), [6, 7]);
    assert.equal(excerpt.notation.measures[0].start, 0);
    assert.equal(excerpt.notation.measures[1].end, (target[2] - lead[1]) / 10);
    assert.throws(() => adaptiveScore(score, notation, { ...plan, source: { measures: [] } }), /geometry/);
  }
});
