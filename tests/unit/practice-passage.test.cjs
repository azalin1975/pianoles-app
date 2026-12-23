const assert = require("node:assert/strict");
const { readdirSync, readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");

const { passageBars, passageScore } = require("../../app/src/main/web/practice-passage.js");
const { prepareScoreLesson } = require("../../app/src/main/web/lesson-content.js");
const { PerformanceAttempt } = require("../../app/src/main/web/performance-attempt.js");
const { selectSheetMusic } = require("../../app/src/main/web/sheet-music.js");

const SONGS = path.join(__dirname, "../../app/src/main/assets/songs");
const LAYOUTS = { "1": "one", "2": "two", full: "full" };

/** Load one bundled score by its catalog ID. */
function readScore(id) {
  return JSON.parse(readFileSync(path.join(SONGS, id + ".json"), "utf8"));
}

/**
 * Prepare the practice targets for an inclusive range of bar indexes.
 * @returns {{lesson: object, notation: object}} Playable lesson and its visible bars.
 */
function preparePassage(score, hands, first, last) {
  const { score: excerpt, notation, seconds } = passageScore(score, selectSheetMusic(score, { hands }), { first, last });
  return { lesson: prepareScoreLesson({ seconds }, { ...excerpt, seconds }, { hands }), notation };
}

test("single bars split every catalog arrangement without losing or repeating a note",
  /** Check each barline, including attacks that were rounded or played just before it. */ () => {
    for (const file of readdirSync(SONGS)) {
      const score = readScore(path.basename(file, ".json"));
      const bars = passageBars(score);
      assert.ok(bars.length > 1, file);
      for (const [hands, key] of Object.entries(LAYOUTS)) {
        if (!score.sheetMusic.layouts[key]) continue;
        const track = { "1": score.targets, "2": score.handTargets, full: score.playback ?? score.targets }[hands];
        const stride = hands === "full" && score.playback ? 4 : 3;
        let count = 0;
        for (let bar = 0; bar < bars.length; bar++) {
          let excerpt;
          try {
            excerpt = passageScore(score, selectSheetMusic(score, { hands }), { first: bar, last: bar });
          } catch {
            continue; // This bar is silent in all arrangements.
          }
          const field = { "1": "targets", "2": "handTargets", full: score.playback ? "playback" : "targets" }[hands];
          count += excerpt.score[field].length / stride;
          assert.equal(excerpt.notation.measures.length, 1);
          assert.equal(excerpt.notation.measures[0].number, bars[bar]);
        }
        assert.equal(count, track.length / stride, file + " " + hands);
      }
    }
  });

test("a passage keeps the hand mode, printed bars and written attacks",
  /** Compare visible attacks with the practice targets in the same local time. */ () => {
    const score = readScore("fur-elise");
    for (const hands of ["1", "2", "full"]) {
      const { lesson, notation } = preparePassage(score, hands, 2, 4);
      assert.equal(lesson.twoHands, hands === "2");
      assert.equal(Boolean(lesson.full), hands === "full");
      assert.deepEqual(notation.measures.map(/** Read printed numbers. */ bar => bar.number), [3, 4, 5]);
      const attack = notation.measures[0].symbols.find(/** Find the first played symbol. */ symbol => symbol[7] >= 0)[7];
      assert.ok(Math.abs((attack - notation.origin) / 100 - lesson.notes[0].time) <= 0.03, hands);
      assert.ok(lesson.notes.at(-1).time < lesson.duration);
    }
  });

test("a downbeat played just before its barline belongs to the bar where it is written",
  /** Keep the first note of the passage and leave out the first note after it. */ () => {
    const score = readScore("turkse-mars-kv-331");
    const { measures } = score.sheetMusic.layouts.one;
    const early = measures.findIndex(/** Find a bar with an attack ahead of its barline. */
      ([, start, , symbols], index) => index > 0 && symbols.some(symbol => symbol[7] >= 0 && symbol[7] < start));
    const attack = Math.min(...measures[early][3].map(/** Ignore rests. */ symbol => symbol[7]).filter(time => time >= 0));
    assert.ok(early > 0);
    assert.equal(preparePassage(score, "1", early, early).lesson.notes[0].time, 0);
    const before = preparePassage(score, "1", early - 1, early - 1);
    assert.ok(before.lesson.notes.every(/** Exclude the next downbeat. */ note =>
      note.time * 100 + before.notation.origin < attack));
  });

test("a timed round knows whether the learner played at all",
  /** Count wrong notes as activity and silence as none. */ () => {
    const notes = [{ time: 0, midi: 60 }];
    const silent = new PerformanceAttempt(notes, 1);
    const wrong = new PerformanceAttempt(notes, 1);
    const matched = new PerformanceAttempt(notes, 1);
    wrong.attack(61, 0.1);
    matched.attack(60, 0.1);
    assert.equal(silent.hasAttacks(), false);
    assert.equal(wrong.hasAttacks(), true);
    assert.equal(matched.hasAttacks(), true);
  });
