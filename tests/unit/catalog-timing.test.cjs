"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { Metronome } = require("../../app/src/main/web/metronome.js");
const { selectSheetMusic } = require("../../app/src/main/web/sheet-music.js");
const catalog = require("../../app/src/main/assets/song-catalog.json");
const sourceBars = require("../../scripts/catalog-notation-timing.json");
const anchors = require("../fixtures/catalog-beat-anchors.json");

// Events and bar boundaries are independently rounded to centiseconds. Allow
// 10 ms for that pair and another 5 ms for conversion of source tempo maps.
const TOLERANCE_MS = 15;

// Reviewed tempo changes, partial measures and holds. Pin the starting bar,
// subdivision and duration in milliseconds so edits cannot silently widen a gap.
const EXPECTED_INTERVALS = {
  "la-campanella": [[61, 12, 270], [100, 0, 1852.8]],
  "pathetique-grave-allegro": [[11, 0, 415], [135, 16, 415], [140, 0, 420], [297, 16, 415], [302, 0, 420]],
  "prelude-en-fuga-in-c-bwv-847": [[33, 24, 375]],
  "prelude-in-cis-op-3-nr-2": [[14, 16, 312.5], [43, 8, 312.5]],
  "traumerei-op-15-nr-7": [[25, 0, 3245.6]]
};

/** Return the median signed offset in milliseconds without changing the order of the input. */
function median(values) {
  const sorted = values.slice().sort(/** Sort signed milliseconds numerically. */ (a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  if (sorted.length % 2) return sorted[middle];
  return (sorted[middle - 1] + sorted[middle]) / 2;
}

/**
 * Compare the first and last fifth of an ordered series. Retain the individual
 * bound too so a bad section cannot hide behind equal opening and closing values.
 * @param {string} label Song and clock being checked.
 * @param {number[]} offsets Beat time minus attack time, in milliseconds.
 */
function checkOffsets(label, offsets) {
  const size = Math.max(1, Math.floor(offsets.length / 5));
  const opening = median(offsets.slice(0, size));
  const closing = median(offsets.slice(-size));
  const change = closing - opening;
  const offset = median(offsets);
  assert.ok(Math.abs(change) <= TOLERANCE_MS, `${label}: drift of ${change.toFixed(2)} ms`);
  assert.ok(Math.abs(offset) <= TOLERANCE_MS, `${label}: fixed offset of ${offset.toFixed(2)} ms`);
  offsets.forEach(/** Identify a single failing checkpoint even on an otherwise stable timeline. */ (value, index) => {
    assert.ok(Math.abs(value) <= TOLERANCE_MS, `${label}: anchor ${index + 1} differs by ${value.toFixed(2)} ms`);
  });
}

/**
 * Check fixed musical correspondences, independent of the current engraving.
 * Each tuple stores [bar number, 32nd-note unit, zero-based playback event, MIDI pitch].
 * Use targets for pieces without a playback track. Never choose the nearest note
 * during testing: shifting La Campanella by one eighth would just match its next
 * note. Review anchors against the source before changing them after a conversion.
 * @param {string} id Stable catalog identifier.
 * @param {object} score Packed score including the full notation.
 * @param {Array[]} rows Original bar clock including optional interior times.
 * @param {string} hands Arrangement to check against the same listening track.
 */
function checkTiming(id, score, rows, hands = "full") {
  const references = anchors[id];
  const events = score.playback ?? score.targets;
  const width = score.playback ? 4 : 3;
  const layout = selectSheetMusic(score, { hands });
  const bars = new Map(layout.measures.map(/** Index by written number, including pickups. */ bar => [bar.number, bar]));
  const metronome = new Metronome();
  const sourceOffsets = [];
  const scoreOffsets = [];
  let previous = -1;
  assert.ok(references?.length >= 5, `${id}: add reviewed beat anchors across the piece`);
  metronome.reset(layout);
  for (const [number, unit, index, pitch] of references) {
    const bar = bars.get(number);
    const [, , , units, start, end, interior] = rows[number - 1];
    const attack = events[index * width];
    const label = `${id} bar ${number}, unit ${unit}`;
    assert.equal(events[index * width + 2], pitch, label);
    assert.ok(attack > previous, label);
    previous = attack;
    assert.ok(bar && unit >= 0 && unit < bar.units && unit < units, label);
    let source = start + (end - start) * unit / units;
    if (interior && unit > 0) source = interior[unit - 1];
    const time = bar.clock[unit] ?? bar.start + (bar.end - bar.start) * unit / bar.units;
    const beat = metronome.beatAt(time / 100);
    assert.equal(beat?.time, time / 100, label);
    sourceOffsets.push((source - attack) * 10);
    scoreOffsets.push((beat.time * 100 - attack) * 10);
  }
  checkOffsets(id + " source", sourceOffsets);
  checkOffsets(id + " " + hands + " score", scoreOffsets);
}

test("all catalog clocks and rendered beats stay aligned with independent playback anchors",
  /** Require coverage for new catalog entries as well as existing ones. */ () => {
    for (const group of catalog) {
      for (const { id } of group.songs) {
        checkTiming(id, require(`../../app/src/main/assets/songs/${id}.json`), sourceBars[id]);
      }
    }
  });

test("La Campanella retains its opening eighth rest in both practice layouts",
  /** Check every source beat carrying an attack against the unchanged playback track. */ () => {
    const id = "la-campanella";
    const score = require("../../app/src/main/assets/songs/la-campanella.json");
    assert.equal(anchors[id].length, 277);
    for (const hands of ["1", "2"]) {
      checkTiming(id, score, sourceBars[id], hands);
    }
  });

test("the timing check rejects a missing opening rest and a gradually changing tempo",
  /** Reproduce both error classes without modifying the shared catalog. */ () => {
    const id = "la-campanella";
    const score = require("../../app/src/main/assets/songs/la-campanella.json");
    const rows = structuredClone(sourceBars[id]);
    const shifted = structuredClone(score);
    for (const bar of shifted.sheetMusic.layouts.full.measures) {
      bar[1] += 27;
      bar[2] += 27;
      bar[8] = bar[8].map(/** Restore the former late clock. */ time => time + 27);
    }
    assert.throws(/** Check the packaged timeline independently. */ () => checkTiming(id, shifted, rows), /fixed offset/);
    for (const row of rows) {
      row[4] *= 1.001;
      row[5] *= 1.001;
      if (row[6]) row[6] = row[6].map(/** Stretch every subdivision by 0.1 percent. */ time => time * 1.001);
    }
    assert.throws(/** Reject drift before regenerating the score. */ () => checkTiming(id, score, rows), /drift/);
  });

/**
 * Collect actual beat starts on the notation grid without duplicating the
 * metronome's pickup, compound-meter or silent-transition rules.
 * @param {object} layout Resolved full score.
 * @returns {object[]} Written positions and times in seconds.
 */
function collectBeats(layout) {
  const metronome = new Metronome();
  const beats = [];
  metronome.reset(layout);
  for (const bar of layout.measures) {
    for (let unit = 0; unit < bar.units; unit++) {
      const time = (bar.clock?.[unit] ?? (bar.start + (bar.end - bar.start) * unit / bar.units)) / 100;
      if (metronome.beatAt(time)?.time === time) beats.push({ number: bar.number, unit, time });
    }
  }
  return beats;
}

/**
 * Compare each gap with up to three neighbors on either side, excluding
 * the gap itself so a single misplaced click cannot set its own reference.
 * @param {object[]} beats Ordered beat positions in seconds.
 * @returns {number[][]} Bar, unit and gap in milliseconds for each outlier.
 */
function unusualIntervals(beats) {
  const gaps = [];
  const result = [];
  for (let i = 1; i < beats.length; i++) gaps.push(beats[i].time - beats[i - 1].time);
  for (const [i, gap] of gaps.entries()) {
    const neighbors = gaps.slice(Math.max(0, i - 3), i).concat(gaps.slice(i + 1, i + 4));
    if (!neighbors.length) continue;
    const typical = median(neighbors);
    if (gap < typical / 2 || gap > typical * 2) {
      result.push([beats[i].number, beats[i].unit, Math.round(gap * 10000) / 10]);
    }
  }
  return result;
}

test("catalog clicks have no unexpected short or long intervals",
  /** Check transitions even when no note attack is available as an anchor. */ () => {
    for (const group of catalog) {
      for (const { id } of group.songs) {
        const score = require(`../../app/src/main/assets/songs/${id}.json`);
        const beats = collectBeats(selectSheetMusic(score, { hands: "full" }));
        assert.ok(beats.length > 2, id);
        assert.deepEqual(unusualIntervals(beats), EXPECTED_INTERVALS[id] ?? [], id);
      }
    }
  });

test("interval checks detect both an extra click and a long pause",
  /** Exercise both bounds independently of reviewed catalog exceptions. */ () => {
    const beats = [0, 1, 2, 2.1, 3.1, 4.1, 7.1, 8.1, 9.1].map(
      /** Label successive synthetic beats. */ (time, unit) => ({ number: 1, unit, time }));
    assert.deepEqual(unusualIntervals(beats), [[1, 2, 100], [1, 5, 3000]]);
  });

test("Arietta preserves both overlapping MIDI attacks in each pass",
  /** Check rounded onset, duration, pitch and velocity against the MIDI. */ () => {
    const { playback } = require("../../app/src/main/assets/songs/arietta-op-12-nr-1.json");
    assert.equal(playback.length, 526 * 4);
    for (const offset of [0, 6950]) {
      const notes = [];
      for (let i = 0; i < playback.length; i += 4) {
        const [start, duration, pitch, velocity] = playback.slice(i, i + 4);
        const time = start - offset;
        if (pitch === 70 && time >= 4522 && time <= 4558) notes.push([time, duration, pitch, velocity]);
      }
      assert.deepEqual(notes, [[4522, 36, 70, 67], [4558, 69, 70, 74]]);
    }
  });
