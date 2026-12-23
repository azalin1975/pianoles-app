"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { estimatePracticeLevel } = require("../../app/src/main/web/practice-level.js");

const DAY_MS = 86400000;
const EASY = ["oud-frans-lied-op-39-nr-16", "melodie-op-68-nr-1", "geneuried-liedje-op-68-nr-3"];
const DIFFICULT = ["clair-de-lune", "fur-elise"];
const EXPERT = ["ballade-in-g-op-23", "ballade-in-f-op-52", "mondscheinsonate-presto-agitato"];

/**
 * Build a completed two-hand MIDI attempt at original tempo by default.
 * @param {string} pieceId catalog identity
 * @param {number} day independent UTC day offset
 * @param {object} overrides variations in practice or timing
 * @returns {object} minimum useful stored attempt shape
 */
function attempt(pieceId, day = 0, overrides = {}) {
  return {
    pieceId, startedAt: Date.UTC(2026, 10, 1) + day * DAY_MS, status: "completed", maximum: 100,
    mode: "continuous", phraseIndex: null, handMode: "two", input: "midi", tempo: 1,
    timing: { assessed: 100, onTime: 90, early: 2, late: 3, missed: 5, extra: 4 },
    ...overrides
  };
}

test("unassessed attempts and pieces of unknown difficulty do not invent a level",
  /** Cover empty history, aborted attempts and noncatalog music. */ () => {
    assert.equal(estimatePracticeLevel([]), null);
    assert.equal(estimatePracticeLevel([
      attempt("local:track"),
      attempt(EASY[0], 0, { status: "aborted" }),
      attempt(EASY[0], 0, { timing: { assessed: 100, onTime: 100 } })
    ]), null);
  });

test("one piece never supplies breadth, and one day never supplies repeatability",
  /** Confirm that repeated successes stay provisional until there is independent evidence. */ () => {
    const estimate = estimatePracticeLevel([0, 1, 2, 3].map(day => attempt(EASY[0], day)));
    assert.deepEqual(estimate, {
      level: "level_easy", stage: "first"
    });
    const oneDay = estimatePracticeLevel(EASY.map(id => attempt(id)));
    assert.equal(oneDay.stage, "first");
  });

test("playing three full pieces on multiple days can demonstrate mastery in one global estimate",
  /** Cover different pieces, settings and a later isolated result in a higher difficulty. */ () => {
    const mastery = EASY.map((id, index) => attempt(id, index % 2, { input: index === 1 ? "microphone" : "midi" }));
    const history = [...mastery, attempt(DIFFICULT[0], 2), attempt(EASY[0], 3, { status: "aborted" }),
      attempt(EASY[1], 4, { input: "screen", mode: "guided", handMode: "one", tempo: .5 })];
    assert.deepEqual(estimatePracticeLevel(history), {
      level: "level_easy", stage: "performed", pieces: 3, higherPractice: null
    });
    assert.deepEqual(estimatePracticeLevel(history.reverse()), estimatePracticeLevel(mastery));
  });

test("screen, slow, guided, excerpt and adaptive evidence can develop a level without demonstrating mastery",
  /** Exclude controlled or partial performance from the stronger threshold while retaining its useful evidence. */ () => {
    const variants = [
      { input: "screen" }, { tempo: .5 }, { mode: "guided" },
      { phraseIndex: 0, handMode: "both" }, { adaptive: true }, { handMode: "one" }
    ];
    for (const settings of variants) {
      const history = EASY.map((id, index) => attempt(id, index % 2, settings));
      assert.deepEqual(estimatePracticeLevel(history), {
        level: "level_easy", stage: "practiced"
      });
    }
  });

test("higher practice stays visible alongside a demonstrated lower level",
  /** Check that repeated practice adds context without replacing full performances. */ () => {
    const performed = EASY.map((id, index) => attempt(id, index % 2));
    const higher = DIFFICULT.map((id, index) => attempt(id, index, { tempo: 0.75 }));
    assert.deepEqual(estimatePracticeLevel([...higher, ...performed]), {
      level: "level_easy", stage: "performed", pieces: 3, higherPractice: "level_difficult"
    });
  });

test("expert is awarded only for qualifying full performances",
  /** Cover isolated, repeated and full performance evidence in the top catalog category. */ () => {
    const performed = EXPERT.map((id, index) => attempt(id, index % 2));
    const practice = EXPERT.slice(0, 2).map((id, index) => attempt(id, index, { tempo: 0.75 }));
    assert.deepEqual(estimatePracticeLevel(practice.slice(0, 1)), { level: null, stage: "firstExpert" });
    assert.deepEqual(estimatePracticeLevel(practice), { level: null, stage: "expertPractice" });
    assert.deepEqual(estimatePracticeLevel([...practice, attempt(EASY[0])]), {
      level: "level_easy", stage: "first", higherPractice: "level_extra_difficult"
    });
    assert.deepEqual(estimatePracticeLevel(performed), {
      level: "level_extra_difficult", stage: "performed", pieces: 3, higherPractice: null
    });
  });
