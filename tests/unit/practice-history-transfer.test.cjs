"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { parsePracticeHistory } = require("../../app/src/main/web/practice-history-transfer.js");
const { PracticeScore } = require("../../app/src/main/web/practice-score.js");

const ATTEMPT_ID = "b2ceca54-0e3a-41f5-b8bb-0ca3bffbf561";
const SESSION_ID = "0123456789abcdef0123456789abcdef";
const STARTED_AT = 1795953600000;

/**
 * Construct a real guided timing snapshot in the shared backup envelope.
 * @returns {object} Independent fixture containing one Android-style attempt ID.
 */
function backupWithAttempt() {
  const score = new PracticeScore();
  const target = { time: 1.5, midi: 60 };
  score.resume(7, 8);
  score.attack(62, target, 8.02);
  score.attack(60, target, 8.5);
  score.attack(60, target, 8.03);
  score.advance(target);
  return {
    format: "pianoles-practice-history",
    version: 1,
    attempts: [{
      schema: 1, id: ATTEMPT_ID, sessionId: SESSION_ID,
      startedAt: STARTED_AT, sessionStartedAt: STARTED_AT, updatedAt: STARTED_AT + 4500,
      activeMs: 2000, pieceId: "vader-jacob", title: "Vader Jacob",
      handMode: "left", phraseIndex: 1, tempo: .5, input: "microphone",
      mode: "guided", status: "completed", points: score.points, maximum: 1,
      measures: [[3, 0, 2960]], timing: score.timingSnapshot(null)
    }]
  };
}

test("practice backups keep repeated strikes, metadata and timing in their original order",
  /** Check portable IDs and lossless decoding of actual scoring output. */ () => {
    const backup = backupWithAttempt();
    const { attempts: [attempt], bestScores } = parsePracticeHistory(JSON.stringify(backup));
    assert.deepEqual(bestScores, []);
    assert.deepEqual(attempt, backup.attempts[0]);
    assert.deepEqual(attempt.timing.attacks, [[1500, 60, 30]]);
    assert.deepEqual(attempt.timing.guidedAttacks, [[1500, 60, 500], [1500, 60, 30]]);
    assert.deepEqual(attempt.timing.extraAttacks, [[1500, 62]]);
    assert.equal(attempt.timing.assessed, 1);
    assert.equal(attempt.timing.extra, 1);
  });

test("practice backups accept empty history and missing offsets on continuous attempts",
  /** Check empty storage and compatibility with records that predate guided attack details. */ () => {
    const backup = backupWithAttempt();
    const [attempt] = backup.attempts;
    attempt.mode = "continuous";
    attempt.status = "aborted";
    attempt.points = 0;
    attempt.timing = { onTime: 0, early: 0, late: 0, missed: 1, assessed: 1, extra: 0,
      attacks: [[1500, 60, null]], extraAttacks: [] };
    assert.deepEqual(parsePracticeHistory(JSON.stringify(backup)).attempts, [attempt]);
    assert.deepEqual(parsePracticeHistory(JSON.stringify({ ...backup, attempts: [] })).attempts, []);
  });

test("practice backups reject invalid versions, identities, scores and timing before import",
  /** Apply each invalid change to an otherwise realistic and independently valid backup. */ async t => {
    const cases = [
      ["invalid records field", /** Reject a malformed optional field. */ backup => { backup.bestScores = null; }],
      ["invalid record score", /** Reject a personal record above its maximum. */ backup => {
        backup.bestScores = [[["vader-jacob", "1", .5, 10], 11]];
      }],
      ["duplicate personal record", /** Reject duplicate keys even if their scores differ. */ backup => {
        const key = ["vader-jacob", "phrase", 1, "left", .5, 10];
        backup.bestScores = [[key, 9], [key, 10]];
      }],
      ["foreign format", /** Replace the envelope type. */ backup => { backup.format = "unrelated"; }],
      ["future version", /** Require a supported envelope version. */ backup => { backup.version = 3; }],
      ["duplicate attempt", /** Reuse one ID within a single file. */ backup => backup.attempts.push(backup.attempts[0])],
      ["unsafe attempt ID", /** Reject a path-shaped identifier. */ backup => { backup.attempts[0].id = "../file"; }],
      ["unsafe session ID", /** Reject malformed session identity. */ backup => { backup.attempts[0].sessionId = []; }],
      ["future row schema", /** Reject an incompatible record. */ backup => { backup.attempts[0].schema = 2; }],
      ["negative active duration", /** Reject negative session time. */ backup => { backup.attempts[0].activeMs = -1; }],
      ["quoted tempo", /** Reject numeric strings. */ backup => { backup.attempts[0].tempo = "0.5"; }],
      ["impossible score", /** Reject scoring more than the maximum. */ backup => { backup.attempts[0].points = 2; }],
      ["unknown input", /** Reject an unsupported input mode. */ backup => { backup.attempts[0].input = "unknown"; }],
      ["malformed measure", /** Reject a measure missing its end. */ backup => { backup.attempts[0].measures = [[1, 0]]; }],
      ["invalid timing count", /** Reject nonintegers in counters. */ backup => { backup.attempts[0].timing.extra = .5; }],
      ["null pitch", /** Allow null offsets, but require a written pitch. */ backup => { backup.attempts[0].timing.attacks = [[0, null, 10]]; }],
      ["null repeated attack offset", /** Require actual offsets for detected attacks. */ backup => {
        backup.attempts[0].timing.guidedAttacks = [[0, 60, null]];
      }]
    ];
    assert.throws(/** Reject truncated JSON. */ () => parsePracticeHistory('{"format":'), SyntaxError);
    for (const [label, invalidate] of cases) {
      await t.test(label, /** Verify the full file is rejected when one required field is invalid. */ () => {
        const backup = backupWithAttempt();
        invalidate(backup);
        assert.throws(/** Parse the invalid document through the production validator. */
          () => parsePracticeHistory(JSON.stringify(backup)));
      });
    }
  });
