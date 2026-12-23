"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { PracticeRecognition } = require("../../app/src/main/web/practice-recognition.js");

test("a repeated pair needs a fresh attack after acceptance",
  /** Verify stabilization and the amplitude jump required to accept a held pair again. */ () => {
    const recognition = new PracticeRecognition();
    const target = { left: 60, right: 64 };
    const held = { pitches: [60, 64], rms: 0.1 };
    const attack = { ...held, rms: 0.25 };

    assert.equal(recognition.matchMelody(held, target, true), null);
    assert.equal(recognition.matchMelody(held, target, true).accepted, true);
    recognition.advance();
    assert.equal(recognition.matchMelody(held, target, true), null);
    assert.equal(recognition.matchMelody(attack, target, true), null);
    assert.equal(recognition.matchMelody(attack, target, true).accepted, true);
  });

test("chord recognition carries held pitches forward and observes release before the next onset",
  /** Verify that an early release clears held history without counting an early frame. */ () => {
    const recognition = new PracticeRecognition();
    const pitches = [60, 64];
    const sound = new Map([[60, 0.1], [64, 0.1]]);

    assert.equal(recognition.matchChord(pitches, sound, true).accepted, false);
    assert.equal(recognition.matchChord(pitches, sound, true).accepted, true);
    recognition.advance();
    assert.deepEqual([...recognition.pitchesToMeasure([67])], [67, 60, 64]);
    assert.deepEqual(recognition.matchChord(pitches, sound, true).missing, pitches);
    assert.equal(recognition.matchChord(pitches, new Map(), false), null);
    assert.equal(recognition.matchChord(pitches, sound, true).accepted, false);
    assert.equal(recognition.matchChord(pitches, sound, true).accepted, true);
  });
