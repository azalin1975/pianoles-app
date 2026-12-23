"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const { attachKeyboardInput } = require("../../app/src/main/web/keyboard-input.js");

const assets = path.join(__dirname, "../../app/src/main/assets");
const { toFrequency } = require("../../app/src/main/web/audio.js");
const { makeSong } = require("../../app/src/main/web/score-arrangement.js");
const { createChordDetector } = require("../../app/src/main/web/pitch-detection.js");
const { createRecordingRenderer } = require("../../app/src/main/web/recording-renderer.js");
const { renderScoreChunk, scoreSampleRate } = require("../../app/src/main/web/score-renderer.js");
const { chordFrameProgress, screenTargetHeld } = require("../../app/src/main/web/practice-targets.js");
const sampleRate = 48000;

/** Implement the AudioContext buffer API used by the renderers without an output device. */
const context = {
  /** Allocate PCM with stable channel arrays, matching AudioBuffer channel semantics. */
  createBuffer(channelCount, length, rate) {
    const channels = Array.from({ length: channelCount },
      /** Allocate a zero-filled array for one audio channel. */ () => new Float32Array(length));
    return {
      numberOfChannels: channelCount,
      length,
      sampleRate: rate,
      /** Return the writable PCM array for one zero-based channel index. */
      getChannelData(index) {
        return channels[index];
      }
    };
  }
};

/** Generate a mono, equal-amplitude sum of the requested steady MIDI pitches. */
function tones(pitches, length, rate) {
  const frequencies = pitches.map(toFrequency);
  return Float32Array.from({ length }, /** Compute the fixture sample for the current frame index. */ (_, i) => {
    const time = i / rate;
    return frequencies.reduce(
      /** Add a sinusoid at the requested frequency to the mono sample. */ (sum, frequency) => sum + 0.15 * Math.sin(2 * Math.PI * frequency * time), 0);
  });
}

test("detect all pitches in the low Toccata cluster without inventing a missing note",
  /** Verify the complete chord and a fixture with one omitted pitch. */ () => {
  const score = JSON.parse(fs.readFileSync(path.join(assets, "songs/toccata-en-fuga-in-d-bwv-565.json"), "utf8"));
  const lesson = makeSong({ ...score, seconds: 574 }, null, true);
  const chord = lesson.notes.find(/** Locate the expected low Toccata chord by its score onset. */ note => note.time === 553.98);
  const expected = Array.from(chord.pitches);
  assert.deepEqual(expected, [52, 53, 60, 65, 69]);

  const detector = createChordDetector(sampleRate);
  const complete = tones(expected, detector.size, sampleRate);
  const detected = detector.detect(complete, new Set(expected));
  assert.deepEqual([...detected.keys()], expected);

  const missing = expected.slice(1);
  const incomplete = tones(missing, detector.size, sampleRate);
  assert.deepEqual([...detector.detect(incomplete, new Set(expected)).keys()], missing);
});

test("preserve imported A4 pitch at every non-default playback speed",
  /** Verify that tempo changes preserve the A4 frequency. */ () => {
  const input = context.createBuffer(1, sampleRate * 3, sampleRate);
  input.getChannelData(0).set(tones([69], input.length, sampleRate));

  for (const speed of [0.25, 0.5, 1.5, 2, 2.5]) {
    const render = createRecordingRenderer(context, input, speed, 0);
    const chunkSize = sampleRate / 10;
    let previous = 0;
    let cycles = 0;
    for (let frame = 0; frame < sampleRate; frame += chunkSize) {
      const { guide } = render(frame, chunkSize);
      for (const sample of guide.getChannelData(0)) {
        if (sample > 0 && previous <= 0) cycles++;
        previous = sample;
      }
    }
    assert.ok(Math.abs(cycles - 440) <= 2, `${speed}x produced ${cycles} cycles in one second`);
  }
});

test("synthesize a sustained note consistently across chunk boundaries",
  /** Compare the second chunk to the same frames of continuous synthesis. */ () => {
  const lesson = makeSong({ seconds: 2, targets: [0, 200, 69] }, null, false);
  const frameCount = 1920;
  for (const speed of [0.25, 1, 2.5]) {
    const whole = renderScoreChunk(context, lesson, speed, 0, 0, frameCount * 2);
    const latter = renderScoreChunk(context, lesson, speed, 0, frameCount, frameCount);
    const uninterrupted = whole.guide.getChannelData(0);
    const samples = latter.guide.getChannelData(0);
    for (let i = 0; i < frameCount; i++) {
      assert.ok(Math.abs(samples[i] - uninterrupted[frameCount + i]) < 0.002);
    }
  }
});

test("keep the nine-second Air opening note audible until its written release",
  /** Check the isolated guide note near its end and immediately after release. */ () => {
    const source = JSON.parse(fs.readFileSync(path.join(assets, "songs/air-bwv-1068.json"), "utf8"));
    const target = source.targets.slice(0, 3);
    assert.deepEqual(target, [0, 900, 78]);
    const lesson = makeSong({ seconds: 10, targets: target, playback: [...target, 127] }, null, false);
    const sampleCount = scoreSampleRate / 4;
    const late = renderScoreChunk(context, lesson, 1, 0, 8.5 * scoreSampleRate, sampleCount).guide.getChannelData(0);
    assert.ok(late.some(/** Retain a clearly audible late amplitude. */ sample => Math.abs(sample) > 0.015));
    const released = renderScoreChunk(context, lesson, 1, 0, 9 * scoreSampleRate, sampleCount).guide.getChannelData(0);
    assert.ok(released.every(/** Produce no additional samples after release. */ sample => sample === 0));
  });


test("reject separated attacks and a held note from the preceding chord",
  /** Verify that chord matching rejects stale or non-overlapping pitches. */ () => {
  const chord = [60, 64];
  const held = new Set();
  const onlyC = new Map([[60, 1]]);
  const onlyE = new Map([[64, 1]]);
  const together = new Map([...onlyC, ...onlyE]);

  let progress = chordFrameProgress(chord, onlyC, held, 0);
  progress = chordFrameProgress(chord, onlyE, held, progress.frames);
  assert.equal(progress.frames, 0);
  progress = chordFrameProgress(chord, together, held, progress.frames);
  assert.equal(progress.frames, 1);
  progress = chordFrameProgress(chord, together, held, progress.frames);
  assert.equal(progress.frames, 2);
  held.add(60);
  progress = chordFrameProgress(chord, together, held, progress.frames);
  assert.equal(progress.frames, 0);
  assert.deepEqual(Array.from(progress.missing), [60]);
});

test("screen practice requires a fresh attack and overlapping holds for every chord pitch",
  /** Verify that current-target presses reach the required overlap duration. */ () => {
  const target = { time: 2 };
  const previous = { time: 1 };
  const c = { midi: 60, startedAt: 2, target };
  const e = { midi: 64, startedAt: 2.02, target };
  const oldE = { midi: 64, startedAt: 1, target: previous };

  assert.equal(screenTargetHeld([60], [c], target, 2.02, 0.045), false);
  assert.equal(screenTargetHeld([60], [c], target, 2.05, 0.045), true);
  assert.equal(screenTargetHeld([60, 64], [c, oldE], target, 2.08, 0.045), false);
  assert.equal(screenTargetHeld([60, 64], [c, e], target, 2.05, 0.045), false);
  assert.equal(screenTargetHeld([60, 64], [c, e], target, 2.08, 0.045), true);
  assert.equal(screenTargetHeld([60, 64], [e], target, 2.08, 0.045), false);
});

test("the keyboard routes a batch of fingers independently and preserves the remaining voice on release",
  /** Verify that releasing or canceling one finger preserves the other voice. */ () => {
  const handlers = new Map();
  const released = [];
  const target = { time: 0 };
  const roll = {
    /** Register the handler used by the simulated canvas. */
    addEventListener(name, handler) { handlers.set(name, handler); },
    /** Return the canvas origin in viewport coordinates. */
    getBoundingClientRect() { return { left: 0, top: 0 }; }
  };
  const keyboardInput = attachKeyboardInput({
    roll,
    environment: {
      ontouchstart: null,
      /** Capture the window blur handler for a focus-loss simulation. */
      addEventListener(name, handler) { handlers.set(name, handler); }
    },
    /** Map fixture touches to C4 or E4 by their x coordinate. */
    keyboardNoteAt: touch => touch.clientX < 40 ? 60 : 64,
    /** Return the fixed target for both simulated fingers. */
    targetForScreenAttack: () => target,
    /** Provide a fixed audio clock for deterministic attacks. */
    getContext: () => ({ currentTime: 0, /** Simulate an audio context that resumes successfully. */ resume: async () => {} }),
    /** Supply a stub destination for the simulated voice. */
    getDestination: () => ({}),
    /** Return a release callback tied to the simulated voice pitch. */
    playNote: (_, pitch) => /** Record the released pitch when its contact ends. */ () => released.push(pitch)
  });
  const first = { identifier: 1, clientX: 20, clientY: 120 };
  const second = { identifier: 2, clientX: 60, clientY: 120 };
  let prevented = false;
  handlers.get("touchstart")({
    changedTouches: [first, second],
    /** Mark the touch event as handled to suppress compatibility mouse events. */
    preventDefault() { prevented = true; }
  });
  handlers.get("pointerdown")({ pointerType: "touch", pointerId: 2, button: 0 });
  assert.equal(prevented, true);
  assert.equal([...keyboardInput.readPresses()].length, 2);
  assert.equal(screenTargetHeld([60, 64], keyboardInput.readPresses(), target, 0.06, 0.045), true);
  handlers.get("touchend")({ changedTouches: [first] });
  assert.deepEqual(released, [60]);
  assert.equal([...keyboardInput.readPresses()][0].midi, 64);
  assert.equal(screenTargetHeld([60, 64], keyboardInput.readPresses(), target, 0.06, 0.045), false);
  handlers.get("touchcancel")({ changedTouches: [second] });
  assert.deepEqual(released, [60, 64]);
  assert.equal(keyboardInput.hasPressedKeys(), false);

  handlers.get("touchstart")({
    changedTouches: [first, second],
    /** Acknowledge suppression of compatibility mouse events. */
    preventDefault() {}
  });
  handlers.get("blur")();
  handlers.get("touchend")({ changedTouches: [first, second] });
  assert.deepEqual(released, [60, 64, 60, 64]);
  assert.deepEqual([...keyboardInput.readPresses()], []);
});
