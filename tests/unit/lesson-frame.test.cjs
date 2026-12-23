"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { runLessonFrame } = require("../../app/src/main/web/lesson-frame.js");

test("a failed lesson update reports the error and still schedules the next frame",
  /** Cover both update and recovery failures so a frame never loses its successor. */ () => {
    const failure = new Error("Input frame failed");
    const recoveryFailure = new Error("Recovery failed");
    const seen = [];
    let scheduled = 0;

    /** Simulate a detection or drawing exception. */
    function update() { throw failure; }
    /** Count the next frame requested by the runner. */
    function scheduleNext() { scheduled++; }

    runLessonFrame(update, /** Observe the exact error passed to recovery. */ error => seen.push(error), scheduleNext);
    assert.deepEqual(seen, [failure]);
    assert.equal(scheduled, 1);
    assert.throws(/** Simulate recovery throwing while reporting the same frame. */ () => {
      runLessonFrame(update, /** Simulate unavailable recovery UI. */ () => { throw recoveryFailure; }, scheduleNext);
    }, recoveryFailure);
    assert.equal(scheduled, 2);
  });
