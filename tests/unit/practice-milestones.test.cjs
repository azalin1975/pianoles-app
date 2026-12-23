"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { badgeEvidence, practiceMilestones } = require("../../app/src/main/web/practice-milestones.js");
const { eligibleBadges, latestCourseBadge } = require("../../app/src/main/web/badges.js");

const SCALES = ["c", "g", "f"].flatMap(
  /** Build the two individual scale exercises for each key. */ key => [key + "-major-scale-left", key + "-major-scale-right"]);

/**
 * Build a completed at-tempo attempt with timing evidence for a bundled track.
 * @param {object} changes scenario-specific fields to override
 * @returns {object} attempt suitable for evaluating milestone conditions
 */
function attempt(changes = {}) {
  return {
    id: "attempt", pieceId: "vader-jacob", phraseIndex: null, handMode: "one", tempo: 1, mode: "continuous",
    input: "midi", status: "completed", maximum: 30, points: 27, startedAt: 1, timing: { onTime: 27, missed: 3 },
    ...changes
  };
}

test("complete historical performances and accepted score boundaries earn distinct awards",
  /** Check timing, catalog, tempo, mode, fragment, and completion requirements. */ () => {
    assert.deepEqual(new Set(practiceMilestones([attempt()], [])), new Set(["first-piece", "steady-beat", "original-tempo"]));
    assert.deepEqual(practiceMilestones([attempt({ status: "aborted" })], []), []);
    assert.deepEqual(practiceMilestones([attempt({ points: 15, timing: { onTime: 26 } })], []), ["first-piece"]);
    assert.deepEqual(practiceMilestones([attempt({ phraseIndex: 0 })], []), ["steady-beat"]);
    assert.deepEqual(practiceMilestones([attempt({ mode: "guided" })], []), ["first-piece"]);
    assert.deepEqual(practiceMilestones([attempt({ maximum: 23, tempo: 0.75, points: 23 })], []), ["first-piece"]);
    assert.deepEqual(practiceMilestones([attempt({ pieceId: "local:example", timing: { onTime: 12 } })], []), []);
  });

test("old records earn only awards for which they contain enough evidence",
  /** Six complete scale arrangements and a whole catalog track qualify without a timing log. */ () => {
    const records = SCALES.map(/** Create a 75 percent whole-track record. */ id => [[id, "1", 0.5, 16], 12]);
    records.push([["vader-jacob", "1", 1, 20], 10]);
    records.push([["vader-jacob", "phrase", 0, "right", 1, 20], 20]);
    assert.deepEqual(practiceMilestones([], records), ["first-piece", "three-scales"]);
    assert.deepEqual(practiceMilestones([], records.slice(1)), ["first-piece"]);
    const stored = eligibleBadges({}, ["three-scales"]);
    assert.deepEqual(stored, ["three-scales"]);
    assert.equal(latestCourseBadge(stored), undefined);
  });

test("a passage award uses comparable adjacent groups of three completed attempts",
  /** Check chronology, the minimum reduction, unmatched settings, and adaptive measure ranges. */ () => {
    const rows = [9, 10, 11, 6, 8, 7].map(
      /** Provide exactly a 30 percent improvement over the first group. */ (missed, index) => attempt({
        id: "fragment-" + index, startedAt: index, phraseIndex: 0, points: 0, timing: { missed, onTime: 0 }
      }));
    assert.deepEqual(practiceMilestones([...rows].reverse(), []), ["tricky-passage"]);
    assert.deepEqual(practiceMilestones(rows.slice(1), []), []);
    const changed = [...rows.slice(0, -1), { ...rows.at(-1), input: "microphone" }];
    assert.deepEqual(practiceMilestones(changed, []), []);
    const aborted = [...rows.slice(0, -1), { ...rows.at(-1), status: "aborted" }];
    assert.deepEqual(practiceMilestones(aborted, []), []);
    const adaptive = rows.map(/** Use measured excerpts in place of saved phrase numbers. */ row =>
      ({ ...row, phraseIndex: null, adaptive: true, measures: [[1, 0, 1000], [2, 1000, 2000]] }));
    assert.deepEqual(practiceMilestones(adaptive, []), ["tricky-passage"]);
    adaptive[5].measures = [[2, 0, 1000], [3, 1000, 2000]];
    assert.deepEqual(practiceMilestones(adaptive, []), []);
  });

test("duet and repertoire badges count complete arrangements and unique catalog pieces",
  /** Check legacy records, mode restrictions and the distinction between pieces and scales. */ () => {
    const performed = ["vader-jacob", "ode-aan-de-vreugde", "avondwandeling", "non-catalog-track", "muziekdoosje"];
    const records = performed.map(/** Store a complete qualifying score. */ id => [[id, "1", 1, 24], 12]);
    records.push([["vader-jacob", "2", 0.5, 24], 18]);
    assert.ok(practiceMilestones([], records).includes("full-duet"));
    assert.ok(!practiceMilestones([], records).includes("five-pieces"));
    records.push([["lichte-regen", "1", 0.5, 24], 12]);
    assert.ok(practiceMilestones([], records).includes("five-pieces"));
    assert.ok(!practiceMilestones([attempt({ handMode: "both", phraseIndex: 0 })], []).includes("full-duet"));
    assert.ok(!practiceMilestones([attempt({ handMode: "all" })], []).includes("full-duet"));
    assert.ok(practiceMilestones([attempt({ handMode: "two", tempo: 0.5 })], []).includes("full-duet"));
  });

test("remembering a piece requires seven days away and a successful first completed return",
  /** Check the boundary, any intervening practice, and replay at the same arrangement and tempo. */ () => {
    const week = 7 * 24 * 60 * 60 * 1000;
    const first = attempt({ id: "first", startedAt: 100, updatedAt: 200 });
    const resume = attempt({ id: "return", startedAt: first.updatedAt + week });
    assert.ok(practiceMilestones([resume, first], []).includes("still-remembered"));
    assert.ok(!practiceMilestones([first, { ...resume, startedAt: resume.startedAt - 1 }], []).includes("still-remembered"));
    assert.ok(!practiceMilestones([first, { ...resume, tempo: 0.5 }], []).includes("still-remembered"));
    assert.ok(!practiceMilestones([first, { ...resume, handMode: "two" }], []).includes("still-remembered"));
    const failed = { ...resume, id: "failed", points: 15 };
    const next = { ...resume, startedAt: resume.startedAt + 500 };
    assert.ok(!practiceMilestones([first, failed, next], []).includes("still-remembered"));
    assert.ok(practiceMilestones([first, { ...failed, status: "aborted" }, next], []).includes("still-remembered"));
    assert.ok(!practiceMilestones([first, { ...failed, startedAt: resume.startedAt - 1, status: "aborted" }, next], [])
      .includes("still-remembered"));
  });

test("joining phrases requires two qualifying score segments that genuinely touch",
  /** Match earlier completion, catalog adjacency, hand evidence and equal tempo. */ () => {
    const piece = attempt({ id: "whole", startedAt: 50, points: 24 });
    const first = attempt({ id: "phrase-0", startedAt: 10, updatedAt: 20, phraseIndex: 0, handMode: "right" });
    const second = { ...first, id: "phrase-1", startedAt: 30, updatedAt: 40, phraseIndex: 1 };
    assert.ok(practiceMilestones([piece, second, first], []).includes("link-phrases"));
    assert.ok(!practiceMilestones([first, second, { ...piece, tempo: 0.5 }], []).includes("link-phrases"));
    assert.ok(!practiceMilestones([first, { ...second, updatedAt: 60 }, piece], []).includes("link-phrases"));
    assert.ok(!practiceMilestones([first, { ...second, handMode: "left" }, piece], []).includes("link-phrases"));
    assert.ok(!practiceMilestones([first, { ...second, phraseIndex: 2 }, piece], []).includes("link-phrases"));
    const id = "geneuried-liedje-op-68-nr-3";
    const gapped = [
      { ...first, pieceId: id, phraseIndex: 1, handMode: "both" },
      { ...second, pieceId: id, phraseIndex: 2, handMode: "both" },
      { ...piece, pieceId: id, handMode: "two" }
    ];
    assert.ok(!practiceMilestones(gapped, []).includes("link-phrases"));
    gapped[0].phraseIndex = 0;
    gapped[1].phraseIndex = 1;
    assert.ok(practiceMilestones(gapped, []).includes("link-phrases"));
  });

test("pitch accuracy counts early and late notes but rejects incomplete observations",
  /** Verify the exact note-count boundary, unplayed or extra pitches, and timed mode. */ () => {
    const perfect = attempt({ maximum: 24, points: 19, timing: { assessed: 24, onTime: 19, early: 2, late: 3, missed: 0, extra: 0 } });
    assert.ok(practiceMilestones([perfect], []).includes("no-misses"));
    for (const timing of [
      { ...perfect.timing, assessed: 23 }, { ...perfect.timing, missed: 1 }, { ...perfect.timing, extra: 1 },
      { assessed: 24, missed: 0 }
    ]) {
      assert.ok(!practiceMilestones([{ ...perfect, timing }], []).includes("no-misses"));
    }
    assert.ok(!practiceMilestones([{ ...perfect, mode: "guided" }], []).includes("no-misses"));
    assert.ok(!practiceMilestones([{ ...perfect, maximum: 23 }], []).includes("no-misses"));
  });

test("catalog phrase adjacency and equivalent hand arrangements match the shipped scores",
  /** Catch stale catalog metadata when authored excerpts or one-hand arrangements change. */ () => {
    const { SONG_GROUPS } = require("../../app/src/main/web/song-catalog.js");
    const { readFileSync } = require("node:fs");
    const path = require("node:path");
    for (const { songs } of SONG_GROUPS) {
      for (const song of songs) {
        if (SCALES.includes(song.id)) continue;
        const pathToScore = path.join(__dirname, "../../app/src/main/assets/songs", song.id + ".json");
        const score = JSON.parse(readFileSync(pathToScore, "utf8"));
        if (!score.practicePhrases?.length) continue;
        const adjacent = [];
        for (let index = 0; index + 1 < score.practicePhrases.length; index++) {
          if (score.practicePhrases[index].end === score.practicePhrases[index + 1].start) adjacent.push(index);
        }
        assert.deepEqual(song.phraseLinks, adjacent, song.id);
        if (!song.twoHands) continue;
        const melody = new Set();
        const right = new Set();
        for (let index = 0; index < score.targets.length; index += 3) {
          melody.add(score.targets[index] + "/" + score.targets[index + 2]);
        }
        for (let index = 0; index < score.handTargets.length; index += 3) {
          if (score.handTargets[index + 2]) right.add(score.handTargets[index] + "/" + score.handTargets[index + 2]);
        }
        assert.equal(Boolean(song.rightMatchesSolo),
          melody.size === right.size && [...melody].every(/** Check that the right hand has the same written attacks. */ note => right.has(note)),
          song.id);
      }
    }
  });

test("badge details name a piece only when the available evidence identifies one",
  /** Cover unique, ambiguous and multi-piece evidence, including older practice records. */ () => {
    const score = [["vader-jacob", "1", 1, 20], 10];
    assert.equal(badgeEvidence([], [score]).get("first-piece"), "Vader Jacob");
    const another = SCALES[0];
    const ambiguous = badgeEvidence([attempt(), attempt({ id: "another", pieceId: another })], []);
    assert.equal(ambiguous.get("steady-beat"), undefined);
    assert.equal(ambiguous.get("first-piece"), "Vader Jacob");
    const dated = badgeEvidence([attempt({ id: "another", pieceId: another, startedAt: 2 }), attempt()], []);
    assert.equal(dated.get("steady-beat"), "Vader Jacob");
    const records = SCALES.map(/** Provide complete evidence for each required scale. */ id => [[id, "1", 1, 16], 12]);
    assert.equal(badgeEvidence([], records).get("three-scales"), undefined);
  });
