"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");

test("continuous scoring separates timing misses from extra attacks at the selected speed",
  /** Check per-pitch matching, including chords, repeated notes and count-in exclusion. */ async () => {
    const { PerformanceAttempt } = await import("../../app/src/main/web/performance-attempt.js");
    const attempt = new PerformanceAttempt([
      { time: 0, pitches: [60, 64] },
      { time: .4, midi: 60 },
      { time: .8, midi: 65 }
    ], 2);
    attempt.attack(64, -.1);
    attempt.attack(60, .01);
    attempt.attack(60, .17);
    attempt.attack(66, .4);
    attempt.attack(65, 1.1);
    assert.match(attempt.report(false, .5), /1 \/ 2 op tijd · 1 te vroeg · 0 te laat · 0 gemist/);
    const report = attempt.report(false);
    assert.match(report, /1 \/ 4 op tijd · 1 te vroeg · 1 te laat · 1 gemist · 1 extra/);
    assert.match(report, /0\.0 s: E4 gemist/);
    assert.match(report, /0\.4 s: C4 115 ms te vroeg/);
    assert.match(report, /0\.8 s: F4 150 ms te laat/);
  });

test("guided scoring explains a late accepted attack without marking the note as missed",
  /** Verify that guided timing credit and the report use the same onset clock. */ async () => {
    const { PracticeScore } = await import("../../app/src/main/web/practice-score.js");
    const target = { time: 2, midi: 60 };
    const attempt = new PracticeScore();
    attempt.resume(6, 7);
    attempt.attack(62, target, 7.3);
    attempt.attack(60, target, 7.5);
    attempt.attack(60, target, 7.7);
    attempt.advance(target);
    assert.deepEqual(attempt.timingSnapshot(null).guidedAttacks, [[2000, 60, 500], [2000, 60, 700]]);
    assert.equal(attempt.points, 0);
    assert.match(attempt.timingReport(null, false), /2\.0 s: C4 500 ms te laat/);
    assert.match(attempt.timingReport(null, false), /0 \/ 1 op tijd · 0 te vroeg · 1 te laat · 0 gemist · 1 extra/);
  });

test("beginner timing uses the same inclusive 150 ms boundary for credit and feedback",
  /** Cover both sides of the boundary, including the first beat and a non-default speed. */ async () => {
    const { PracticeScore } = await import("../../app/src/main/web/practice-score.js");
    const { PerformanceAttempt } = await import("../../app/src/main/web/performance-attempt.js");
    const { BEGINNER_ON_TIME_SECONDS } = await import("../../app/src/main/web/timing-summary.js");
    for (const [offset, credited] of [[-.151, false], [-.15, true], [.15, true], [.151, false]]) {
      const target = { time: offset === -.151 ? 1 : 0, midi: 60 };
      const guided = new PracticeScore(BEGINNER_ON_TIME_SECONDS);
      guided.resume(0, 7);
      guided.attack(60, target, 7 + offset);
      assert.equal(guided.heldOnsets.has(60), credited);
      assert.equal(guided.timingSnapshot(target).onTime, Number(credited));
      guided.advance(target);
      assert.equal(guided.points, Number(credited));
      assert.equal(guided.timingSnapshot(null).onTime, guided.points);

      const timed = new PerformanceAttempt([target], 2, BEGINNER_ON_TIME_SECONDS);
      timed.attack(60, target.time + offset * 2);
      assert.equal(timed.heldOnsets.has(60), credited);
      assert.equal(timed.score().points, Number(credited));
      assert.equal(timed.timingSnapshot().onTime, timed.score().points);
    }
  });
