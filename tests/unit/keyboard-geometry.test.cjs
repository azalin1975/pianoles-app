"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { buildKeyboardLayout, focusedKeyboardRange, hitTestKeyboard, selectKeyboardRange } = require("../../app/src/main/web/keyboard-geometry.js");

const arabesque = require("../../app/src/main/assets/songs/arabesque-op-100-nr-2.json");
const { prepareScoreLesson } = require("../../app/src/main/web/lesson-content.js");
const { targetPitches } = require("../../app/src/main/web/score-library.js");

test("Arabesque fits every practice target in a fixed range for each arrangement",
  /** Verify whole-piece modes and each hand step of the opening phrase. */ () => {
    const phrase = arabesque.practicePhrases[0];
    const selections = [
      { hands: "1" }, { hands: "2" }, { hands: "full" },
      { phrase, phrasePart: "right" }, { phrase, phrasePart: "left" }, { phrase, phrasePart: "both" }
    ];
    const ranges = [];
    for (const selection of selections) {
      const lesson = prepareScoreLesson({ seconds: 27 }, arabesque, selection);
      const options = { lesson, width: 320, focused: true, preview: false };
      const range = selectKeyboardRange(options);
      ranges.push(range);
      const { keys } = buildKeyboardLayout(range, 320, 300);
      for (const [index, target] of lesson.notes.entries()) {
        assert.deepEqual(selectKeyboardRange({ ...options, index, target }), range);
        for (const pitch of targetPitches(target)) assert.ok(keys.has(pitch));
      }
      assert.equal(selectKeyboardRange({ ...options, preview: true }), lesson.fullKeyboardRange);
      assert.equal(selectKeyboardRange({ ...options, focused: false }), lesson.fullKeyboardRange);
    }
    assert.deepEqual(ranges[0], { low: 62, high: 86 });
    assert.ok(ranges[1].low < ranges[0].low);
    assert.ok(ranges[3].high - ranges[3].low < ranges[0].high - ranges[0].low);
  });

test("focus preserves the previous range during an active touch",
  /** Keep the original hit targets if the display mode changes while a key is held. */ () => {
    const previousRange = { low: 36, high: 83 };
    const lesson = { focusedKeyboardRange: { low: 60, high: 65 } };
    const options = { lesson, width: 844, focused: true, previousRange };
    assert.equal(selectKeyboardRange({ ...options, hasPressedKeys: true }), previousRange);
    assert.deepEqual(selectKeyboardRange({ ...options, hasPressedKeys: false }), { low: 50, high: 76 });
  });

test("wider screens add keys around the Arabesque opening phrase",
  /** Check phone and tablet widths without dropping any of the selected practice pitches. */ () => {
    const lesson = prepareScoreLesson({ seconds: 27 }, arabesque, {
      phrase: arabesque.practicePhrases[0], phrasePart: "right"
    });
    for (const [width, count] of [[280, 8], [390, 8], [844, 16], [1200, 22]]) {
      const range = selectKeyboardRange({ lesson, width, focused: true });
      const { keys } = buildKeyboardLayout(range, width, 300);
      const whiteKeys = [...keys.values()].filter(key => !key.black);
      assert.equal(whiteKeys.length, count);
      assert.ok(whiteKeys[0].size <= 56);
      for (const target of lesson.notes) {
        for (const pitch of targetPitches(target)) assert.ok(keys.has(pitch));
      }
    }
  });

test("padding shifts inward at the MIDI limits",
  /** Retain the edge notes and cap the keyboard at the available MIDI keys. */ () => {
    for (const pitch of [0, 127]) {
      const lesson = { focusedKeyboardRange: focusedKeyboardRange(pitch, pitch) };
      const range = selectKeyboardRange({ lesson, width: 4400, focused: true });
      assert.ok(range.low <= pitch && pitch <= range.high);
      assert.ok(range.high - range.low < 88);
    }
  });

test("black edge pitches include the white keys on each side",
  /** Check hit testing with a window that starts between octave boundaries. */ () => {
    const range = focusedKeyboardRange(63, 66);
    assert.deepEqual(range, { low: 62, high: 67 });
    const { keys } = buildKeyboardLayout(range, 400, 300);
    assert.equal(hitTestKeyboard(keys, 100, 10), 63);
    assert.equal(hitTestKeyboard(keys, 300, 10), 66);
    assert.equal(hitTestKeyboard(keys, 399, 75), 67);
  });

test("black keys take priority only within their visible height",
  /** Use the shared rectangles to exercise overlapping black and white keys. */ () => {
    const { keys } = buildKeyboardLayout({ low: 60, high: 83 }, 280, 300);
    assert.equal(hitTestKeyboard(keys, 19, 10), 61);
    assert.equal(hitTestKeyboard(keys, 19, 75), 60);
    assert.equal(hitTestKeyboard(keys, 19, -1), undefined);
  });

test("Vader Jacob gets wider playable keys when focused on a narrow phone",
  /** Check that every pitch remains playable and that focus widens the target keys. */ () => {
    const score = require("../../app/src/main/assets/songs/vader-jacob.json");
    const lesson = prepareScoreLesson({}, score, { hands: "1" });
    for (const width of [280, 320, 360]) {
      const normal = buildKeyboardLayout(selectKeyboardRange({ lesson, width }), width, 300);
      const focused = buildKeyboardLayout(selectKeyboardRange({ lesson, width, focused: true }), width, 300);
      assert.ok(focused.keys.get(60).size > normal.keys.get(60).size * 1.5);
      for (const note of lesson.notes) {
        const key = focused.keys.get(note.midi);
        assert.equal(hitTestKeyboard(focused.keys, key.x + key.size / 2, key.height - 1), note.midi);
      }
    }
  });

test("solo scales stay on their own keyboard half on wide screens, including with focus",
  /** Check C, G and F for both hands and for whole scales and practice phrases. */ () => {
    for (const scale of ["c", "g", "f"]) {
      for (const hand of ["right", "left"]) {
        const score = require("../../app/src/main/assets/songs/" + scale + "-major-scale-" + hand + ".json");
        for (const selection of [{ hands: "1" }, { phrase: score.practicePhrases[0], phrasePart: "right" }]) {
          const lesson = prepareScoreLesson({}, score, selection);
          for (const width of [320, 559, 560, 600, 768, 953, 1200]) {
            for (const focused of [false, true]) {
              const range = selectKeyboardRange({ lesson, width, focused });
              const { keys } = buildKeyboardLayout(range, width, 300);
              const split = !focused || width >= 560;
              const targets = lesson.notes.map(
                /** Retrieve each target's actual playable rectangle. */ ({ midi }) => keys.get(midi));
              const left = Math.min(...targets.map(/** Read the left edge. */ key => key.x));
              const right = Math.max(...targets.map(/** Read the right edge. */ key => key.x + key.size));
              const center = (left + right) / 2;
              const details = scale + " " + hand + " at " + width + "px, focus=" + focused;
              if (focused && width === 1200) {
                if (hand === "right") assert.ok(left > width * 0.58, details);
                if (hand === "left") assert.ok(right < width * 0.42, details);
              }
              if (hand === "right") {
                assert.ok(center > width / 2, details);
                if (split) assert.ok(left >= width / 2 - 0.001, details);
              } else {
                assert.ok(center < width / 2, details);
                if (split) assert.ok(right <= width / 2 + 0.001, details);
              }
            }
          }
        }
      }
    }
  });

test("desktop padding stops at A0 and C8 and leaves centered margins on ultrawide screens",
  /** Check both solo directions, both display modes and the outer hit targets. */ () => {
    const bounds = { low: 60, high: 72 };
    for (const soloClef of ["treble", "bass", undefined]) {
      const lesson = { soloClef, fullKeyboardRange: bounds, focusedKeyboardRange: bounds };
      for (const focused of [true, false]) {
        for (const width of [1366, 1536, 1920, 3840]) {
          const range = selectKeyboardRange({ lesson, width, focused });
          const { keys } = buildKeyboardLayout(range, width, 300);
          assert.ok(range.low >= 21 && range.high <= 108);
          assert.ok(keys.has(60) && keys.has(72));
          if (width !== 3840) continue;
          assert.equal(keys.size, 88);
          assert.equal(keys.get(21).x, (width - 1664) / 2);
          assert.equal(hitTestKeyboard(keys, 0, 70), undefined);
          assert.equal(hitTestKeyboard(keys, keys.get(21).x + 1, 70), 21);
          assert.equal(hitTestKeyboard(keys, keys.get(108).x + 1, 70), 108);
        }
      }
    }
  });
