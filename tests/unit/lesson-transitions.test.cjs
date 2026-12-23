"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { listeningAction, pauseTransition, practiceAction } = require("../../app/src/main/web/lesson-transitions.js");

test("the transport chooses between starting, resuming and switching lesson modes",
  /** Cover button decisions for paused, finished and pending sessions. */ () => {
    assert.equal(practiceAction("active", false), "pause");
    assert.equal(practiceAction("starting", false), "ignore");
    assert.equal(practiceAction("idle", true), "ignore");
    assert.equal(practiceAction("listenPaused", false), "restart");
    assert.equal(practiceAction("done", false), "restart");
    assert.equal(practiceAction("paused", false), "prepare");
    assert.equal(listeningAction("active", false), "restart");
    assert.equal(listeningAction("listening", false), "pause");
    assert.equal(listeningAction("listenPaused", false), "resume");
    assert.equal(listeningAction("paused", true), "ignore");
  });

test("a permission prompt survives temporary visibility changes but not app suspension",
  /** Verify that each mode stops only the resources it owns. */ () => {
    assert.equal(pauseTransition("starting", false), null);
    assert.deepEqual(pauseTransition("starting", true), { state: "paused", stopPlayback: false, stopCapture: true });
    assert.deepEqual(pauseTransition("active", false), { state: "paused", stopPlayback: true, stopCapture: true });
    assert.deepEqual(pauseTransition("listening", false), { state: "listenPaused", stopPlayback: true, stopCapture: false });
    assert.equal(pauseTransition("done", true), null);
  });
