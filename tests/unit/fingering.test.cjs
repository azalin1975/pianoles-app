"use strict";

const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const { visibleFinger } = require("../../app/src/main/web/fingering.js");
const { makePhraseScore, makeSong } = require("../../app/src/main/web/score-arrangement.js");

const ASSETS = path.join(__dirname, "../../app/src/main/assets");
const LEVELS = ["level_beginner", "level_easy"];

/**
 * Read a bundled JSON asset without requiring a browser origin.
 * @param {string} file Path relative to the assets directory.
 * @returns {object} Parsed score or translation catalogue.
 */
function readAsset(file) {
  return JSON.parse(readFileSync(path.join(ASSETS, file), "utf8"));
}

/**
 * Check every displayed finger against the original score row, including when
 * phrase rebasing and hand filtering remove different rows.
 * @param {object} source Whole-piece score.
 * @param {object} lesson Normalized practice tracks.
 * @param {boolean} twoHands Whether the source is the separate hand arrangement.
 * @param {number} start Original phrase start in centiseconds.
 * @param {string} id Catalogue identifier for error reporting.
 */
function checkFingers(source, lesson, twoHands, start, id) {
  const track = twoHands ? source.handTargets : source.targets;
  const expected = new Map();
  for (let index = 0; index < track.length; index += 3) {
    const [time, first, second] = track.slice(index, index + 3);
    const ordinal = index / 3;
    if (!twoHands) {
      const hand = source.soloClef === "bass" ? "left" : "right";
      expected.set(`${time}/${hand}/${second}`, source.fingering.targets[ordinal]);
      continue;
    }
    if (first) expected.set(`${time}/left/${first}`, source.fingering.left[ordinal]);
    if (second) expected.set(`${time}/right/${second}`, source.fingering.right[ordinal]);
  }
  for (const note of lesson.practiceNotes) {
    const key = `${Math.round(note.time * 100) + start}/${note.hand}/${note.midi}`;
    assert.equal(note.finger, expected.get(key), `${id}: ${key}`);
    assert.ok(visibleFinger(note.finger, "all"), `${id}: ${key} needs a finger`);
  }
}

test("all fingered arrangements retain their attack fingers in every phrase and hand",
  /** Check complete catalog coverage and offset-sensitive note alignment. */ () => {
    const catalog = readAsset("song-catalog.json");
    let fingeredPieces = 0;
    for (const { level, songs } of catalog) {
      for (const { id, seconds } of songs) {
        const score = readAsset(`songs/${id}.json`);
        if (LEVELS.includes(level)) assert.ok(score.fingering, id);
        if (!score.fingering) continue;
        fingeredPieces++;
        checkFingers(score, makeSong({ ...score, seconds }, null, false), false, 0, id);
        if (score.handTargets) {
          checkFingers(score, makeSong({ ...score, seconds }, score.handTargets, false), true, 0, id);
        }
        for (const phrase of score.practicePhrases) {
          for (const hand of score.handTargets ? ["left", "right", "both"] : ["right"]) {
            const excerpt = makePhraseScore(score, phrase, hand);
            const lesson = makeSong(excerpt, score.handTargets ? excerpt.handTargets : null, false);
            checkFingers(score, lesson, Boolean(score.handTargets), phrase.start, id);
          }
        }
        assert.ok(makeSong({ ...score, seconds }, null, true).practiceNotes.every(
          /** Confirm that arrangement-specific suggestions never attach to all-note performances. */
          note => !note.finger));
      }
    }
    assert.equal(fingeredPieces, 37);
  });

test("scale markers use the existing finger sequence and expose the crossovers",
  /** Check the standard sequence for each ascending and descending phrase. */ () => {
    const dutch = readAsset("languages/nl.json");
    for (const root of ["c", "g", "f"]) {
      for (const hand of ["left", "right"]) {
        const score = readAsset(`songs/${root}-major-scale-${hand}.json`);
        for (const phrase of score.practicePhrases) {
          const markers = makePhraseScore(score, phrase, hand).fingering.targets;
          const digits = Array.from(markers, /** Show all fingers. */ finger => visibleFinger(finger, "all"));
          const ascending = phrase.start === 0;
          let sequence = (ascending === (hand === "right")) ? "12312345" : "54321321";
          if (root === "f" && hand === "right") sequence = ascending ? "12341234" : "43214321";
          assert.equal(digits.join(""), sequence);
          assert.doesNotMatch(dutch[phrase.goal], /[1-5]–[1-5]/);
          assert.equal(Array.from(markers, /** Show just the start and crossing. */ finger => visibleFinger(finger, "key"))
            .filter(Boolean).length, 2);
          assert.ok(!Array.from(markers, /** Turn off every finger. */ finger => visibleFinger(finger, "off")).some(Boolean));
        }
      }
    }
  });
