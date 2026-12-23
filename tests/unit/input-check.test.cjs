"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { InputCheckProgress } = require("../../app/src/main/web/input-check-progress.js");

test("three recognized notes confirm either input and only recent notes stay visible",
  /** Follow the messages from the first instruction to the confirmation. */ () => {
    for (const input of ["microphone", "midi"]) {
      const check = new InputCheckProgress(input, 10);
      assert.equal(check.messageKey(10), "input_check_play_" + input);
      check.addNote(60, 11);
      check.addNote(62, 12);
      assert.equal(check.messageKey(12), "input_check_more");
      check.addNote(64, 13);
      assert.equal(check.messageKey(13), "input_check_ready_" + input);
      assert.equal(check.messageKey(60), "input_check_ready_" + input);
      for (let midi = 65; midi < 73; midi++) check.addNote(midi, 14);
      assert.deepEqual(check.notes, [65, 66, 67, 68, 69, 70, 71, 72]);
    }
  });

test("a silent input leads to advice for that input and a new note clears it",
  /** Check the delay before advice and its reset after an attack. */ () => {
    const midi = new InputCheckProgress("midi", 0);
    assert.equal(midi.messageKey(5.9), "input_check_play_midi");
    assert.equal(midi.messageKey(6), "input_check_silent_midi");
    const microphone = new InputCheckProgress("microphone", 0);
    assert.equal(microphone.messageKey(6), "input_check_silent_microphone");
    microphone.addNote(60, 7);
    assert.equal(microphone.messageKey(8), "input_check_more");
    assert.equal(microphone.messageKey(13), "input_check_silent_microphone");
  });

test("sustained sound without a pitch is distinguished from silence and a stalled page",
  /** Feed audible frames, then a single frame after a long pause. */ () => {
    const noisy = new InputCheckProgress("microphone", 0);
    for (let frame = 1; frame <= 120; frame++) noisy.hearFrame(false, 0.05, frame / 60);
    assert.equal(noisy.messageKey(6), "input_check_unclear");
    const stalled = new InputCheckProgress("microphone", 0);
    stalled.hearFrame(false, 0.05, 6);
    assert.equal(stalled.messageKey(6), "input_check_silent_microphone");
    const quiet = new InputCheckProgress("microphone", 0);
    for (let frame = 1; frame <= 120; frame++) quiet.hearFrame(false, 0.004, frame / 60);
    assert.equal(quiet.messageKey(6), "input_check_silent_microphone");
  });
