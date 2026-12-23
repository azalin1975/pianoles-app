"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { drawSheetMusic } = require("../../app/src/main/web/sheet-music.js");

test("the sheet cursor approaches the first note at the opening subdivision speed", () => {
  const measure = {
    number: 1, start: 0, end: 100, symbols: [],
    numerator: 4, denominator: 4, keySignature: 0, units: 4,
    clock: [0, 20, 45, 70, 100]
  };
  const sheet = { staves: ["treble"], measures: [measure] };
  const cursor = [];
  const barLabels = [];
  const canvas = new Proxy({
    /** Capture the horizontal start of each path. */
    moveTo(x) { this.x = x; },
    /** Record the cursor's current horizontal position. */
    stroke() { if (this.strokeStyle === "#8b4cc2bf") cursor.push(this.x); },
    /** Record the horizontal position of the opening bar label. */
    fillText(label, x) { if (label === "1") barLabels.push(x); }
  }, {
    /** Ignore drawing operations that do not affect the measured positions. */
    get(target, key) { return target[key] ?? (() => {}); }
  });

  drawSheetMusic(canvas, sheet, 500, 140, -1.8, false, null, false, false, 0, "off", []);
  drawSheetMusic(canvas, sheet, 500, 140, -1.8, false, null, false, false, -1.8, "off", []);
  assert.ok(barLabels[1] > barLabels[0]);
  assert.deepEqual(cursor, []);

  for (const position of [-0.1, 0, 0.1]) {
    drawSheetMusic(canvas, sheet, 500, 140, position, false, null, true, true, -1.8, "off", []);
  }
  assert.equal(cursor.length, 3);
  const approach = cursor[1] - cursor[0];
  const departure = cursor[2] - cursor[1];
  assert.ok(approach > 0);
  assert.ok(Math.abs(approach - departure) < 1e-8);
});

test("gold follows each held attack through release and written end",
  /** Check simultaneous notes with independent lengths and a repeated pitch. */ () => {
    const notes = [
      { midi: 60, time: 0, duration: .5 },
      { midi: 64, time: 0, duration: .8 },
      { midi: 60, time: .5, duration: .5 }
    ];
    const sheet = { origin: 0, staves: ["treble"], measures: [{
      number: 1, start: 0, end: 100, numerator: 4, denominator: 4, keySignature: 0,
      units: 32, clock: [0, 25, 50, 75, 100],
      symbols: [[0, 0, -2, 0, 16, 60, 0, 0], [0, 0, 0, 0, 16, 64, 0, 0], [0, 16, -2, 0, 16, 60, 0, 50]]
    }] };
    const held = new Map();
    let halos = 0;
    const canvas = new Proxy({
      /** Return a gradient that records only gold halos. */
      createRadialGradient() {
        return {
          /** Count the center stop once per lit note. */
          addColorStop(offset, color) {
            if (offset === 0 && color === "#ffb300bf") halos++;
          }
        };
      }
    }, {
      /** Ignore unrelated drawing operations. */
      get(target, key) { return target[key] ?? (() => {}); }
    });

    /** Count the held-note halos in one practice frame at the given score second. */
    function countAt(position) {
      halos = 0;
      drawSheetMusic(canvas, sheet, 500, 140, position, false, held, false, true, -1.8, "off", notes);
      return halos;
    }

    assert.equal(countAt(0), 0);
    held.set(60, 0);
    held.set(64, 0);
    assert.equal(countAt(-.01), 0);
    assert.equal(countAt(0), 2);
    assert.equal(countAt(.49), 2);
    assert.equal(countAt(.5), 1);
    held.delete(64);
    assert.equal(countAt(.55), 0);
    held.set(60, .5);
    assert.equal(countAt(.6), 1);
  });
