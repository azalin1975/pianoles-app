"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { Metronome } = require("../../app/src/main/web/metronome.js");

test("visual beats follow pickups, the score clock and compound meter",
  /** Build a quarter-note pickup and a compound bar with a nonuniform clock. */ () => {
    const clock = Array.from({ length: 25 }, /** Insert a tempo change at the second compound beat. */
      (_, unit) => unit <= 12 ? 40 + unit * 5 : 100 + (unit - 12) * 7);
    const metronome = new Metronome(
      /** A silent visual lookup must never create an audio context. */ () => assert.fail("Unexpected audio"),
      /** A silent visual lookup must never resolve an audio output. */ () => assert.fail("Unexpected output"));
    metronome.reset({ measures: [
      { number: 1, numerator: 4, denominator: 4, units: 8, start: 0, end: 40 },
      { number: 2, numerator: 6, denominator: 8, units: 24, start: 40, end: 184, clock }
    ] });

    assert.equal(metronome.initialBeatCount, 4);
    assert.equal(metronome.beatAt(-.01), null);
    assert.deepEqual(metronome.pulseBeatAt(-.2),
      { time: -.4, end: 0, number: 3, count: 4, accent: false });
    assert.equal(metronome.pulseBeatAt(-1).accent, true);
    assert.equal(metronome.pulseBeatAt(0), metronome.beatAt(0));
    const leadIn = metronome.leadInStart(1.8);
    assert.ok(leadIn <= -1.8);
    assert.equal(metronome.pulseBeatAt(leadIn).number, 1);
    for (const speed of [.25, .5, 1, 1.5, 2, 2.5]) {
      const positionAfterCountdown = -1.8;
      const seconds = metronome.pulseCountIn(3, positionAfterCountdown, speed);
      assert.ok(seconds >= 3 - 1e-8);
      assert.ok(seconds < 3 + 1.6 / speed);
      assert.equal(metronome.pulseBeatAt(positionAfterCountdown - seconds * speed).number, 1);
    }
    assert.deepEqual(metronome.beatAt(.1), { time: 0, end: .4, number: 4, count: 4, accent: false });
    assert.deepEqual(metronome.beatAt(.4), { time: .4, end: 1, number: 1, count: 2, accent: true });
    metronome.advance(1.05, 2, false);
    assert.deepEqual(metronome.beatAt(1.05), { time: 1, end: 1.84, number: 2, count: 2, accent: false });
    assert.equal(metronome.beatAt(.5).number, 1);
    assert.equal(metronome.beatAt(1.84), null);
    metronome.reset(null);
    assert.equal(metronome.initialBeatCount, 0);
  });

test("the audible count-in follows the visual grid through the first written beat",
  /** Record synthesized accents and verify that held or muted beats never replay. */ () => {
    const clicks = [];
    let cancelled = 0;
    const output = {};
    const context = {
      currentTime: 0,
      /** Capture the accent of each click when the oscillator starts. */
      createOscillator() {
        return {
          frequency: {},
          /** Accept the connection to the per-click gain node. */
          connect() {},
          /** Record the frequency selected for this click. */
          start() { clicks.push(this.frequency.value); },
          /** Accept the scheduled click stop time. */
          stop(time) { if (time === undefined) cancelled++; }
        };
      },
      /** Provide the gain envelope methods used by the click. */
      createGain() {
        return {
          gain: {
            /** Accept the initial gain and its time. */
            setValueAtTime() {},
            /** Accept the final gain and its time. */
            exponentialRampToValueAtTime() {}
          },
          /** Verify the click connects to the metronome channel. */
          connect(node) { assert.equal(node, output); }
        };
      }
    };
    const metronome = new Metronome(
      /** Provide the fake audio clock. */ () => context,
      /** Provide the expected output channel. */ () => output);
    metronome.reset({ measures: [
      { number: 1, numerator: 3, denominator: 8, units: 4, start: 0, end: 50 },
      { number: 2, numerator: 3, denominator: 8, units: 12, start: 50, end: 200 }
    ] });

    const leadIn = -.8;
    const start = leadIn - metronome.pulseCountIn(3, leadIn, 1);
    assert.equal(metronome.pulseBeatAt(start).number, 1);
    metronome.advance(start, 1, true);
    metronome.advance(start + .01, 1, true);
    metronome.advance(start + .5, 1, false);
    metronome.advance(start + .51, 1, true);
    metronome.advance(-.5, 1, true);
    metronome.advance(0, 1, true);
    metronome.advance(.5, 1, true);
    assert.deepEqual(clicks, [1600, 1100, 1100, 1600]);

    // Queue the 1 s click just before pausing and verify its cursor is
    // restored on resume. The 1.5 s click is beyond the held practice gate.
    metronome.advance(.9, 1, true, { end: 1, endsAt: .1 });
    metronome.cancel();
    assert.equal(cancelled, 1);
    context.currentTime = 2;
    metronome.advance(.9, 1, true, { end: 1, endsAt: 2.1 });
    context.currentTime = 4;
    metronome.advance(1, 1, true, { end: 1, endsAt: 2.1 });
    assert.equal(clicks.length, 6);
  });

test("thirty minutes of audio deadlines survive 120 ms frame gaps at different tempos",
  /** Compare every scheduled oscillator against an independent ideal clock. */ () => {
    for (const speed of [.5, 1, 2.5]) {
      const starts = [];
      const context = {
        currentTime: 0,
        /** Record scheduled audio times without rendering sound. */
        createOscillator() {
          return {
            frequency: {},
            /** Accept the synthetic output connection. */
            connect() {},
            /** Capture the requested absolute start in seconds. */
            start(time) { starts.push(time); },
            /** Accept the scheduled envelope end. */
            stop() {}
          };
        },
        /** Supply the envelope controls used by the click. */
        createGain() {
          return {
            /** Accept the mixer connection. */
            connect() {},
            gain: {
              /** Ignore the initial gain. */
              setValueAtTime() {},
              /** Ignore the decay. */
              exponentialRampToValueAtTime() {}
            }
          };
        }
      };
      const metronome = new Metronome(/** Supply the test clock. */ () => context,
        /** Supply a silent destination. */ () => null);
      const end = 1800 * speed;
      const segment = { end, endsAt: 1800 };
      metronome.reset({ measures: Array.from({ length: end / 2 },
        /** Generate 4/4 bars at 120 beats per minute. */ (_, i) =>
          ({ number: i + 1, start: i * 200, end: (i + 1) * 200, numerator: 4, denominator: 4, units: 32 })) });
      for (let ms = 0; ms < 1800000; ms += ms % 1000 < 16 ? 120 : 16) {
        context.currentTime = ms / 1000;
        metronome.advance(context.currentTime * speed, speed, true, segment);
      }
      assert.equal(starts.length, end * 2);
      starts.forEach(/** Reject any early, late or duplicated beat. */ (time, i) =>
        assert.ok(Math.abs(time - i / (2 * speed)) < 1e-8));
    }
  });

test("catalog bars remain ordered and the three fixed-tempo tunes follow their recorded attacks",
  /** Check every hand and phrase, rebasing absolute symbol times to the phrase origin. */ () => {
    const fs = require("node:fs");
    const path = require("node:path");
    const folder = path.join(__dirname, "../../app/src/main/assets/songs");
    const fixed = new Set(["altijd-is-kortjakje-ziek.json", "ode-aan-de-vreugde.json", "vader-jacob.json"]);
    for (const file of fs.readdirSync(folder)) {
      if (!file.endsWith(".json")) continue;
      const score = JSON.parse(fs.readFileSync(path.join(folder, file)));
      for (const [key, layout] of Object.entries(score.sheetMusic.layouts)) {
        const origin = key.includes(":") ? score.practicePhrases[parseInt(key, 10)].start : 0;
        let previous = -Infinity;
        for (const [number, start, end, symbols, , , , units, clock] of layout.measures) {
          const label = [file, key, number].join(" ");
          assert.ok(start >= previous && end > start, label);
          previous = end;
          if (!fixed.has(file)) continue;
          for (const symbol of symbols) {
            if (symbol[7] < 0) continue;
            const attack = clock[symbol[1]] ?? start + (end - start) * symbol[1] / units;
            assert.ok(Math.abs(attack + origin - symbol[7]) <= .505, label);
          }
        }
      }
    }
  });

test("guided targets rounded down to centiseconds hold on the intended beat",
  /** Use the first two attacks of Kortjakje and then restore listening timing. */ () => {
    const metronome = new Metronome();
    const notation = { measures: [{ number: 1, start: 0, end: 330, numerator: 4, denominator: 4, units: 32 }] };
    metronome.reset(notation);
    metronome.alignGuidedTargets([{ time: 0 }, { time: .82 }, { time: 1.63 }]);
    assert.equal(metronome.beatAt(.82).number, 2);
    assert.equal(metronome.beatAt(1.63).number, 2);
    metronome.reset(notation);
    assert.equal(metronome.beatAt(.82).number, 1);
  });
