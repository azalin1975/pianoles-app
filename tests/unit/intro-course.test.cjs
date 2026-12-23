"use strict";

const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const { eligibleBadges, latestCourseBadge } = require("../../app/src/main/web/badges.js");
const { coursePassed, duetEntries } = require("../../app/src/main/web/intro-course-result.js");

const ASSETS = path.join(__dirname, "../../app/src/main/assets");
const INTRO = path.join(ASSETS, "intro");

/**
 * Check every playable score required by the course, including separate checks and rehearsals.
 * @param {object} lesson course metadata
 */
function checkScores(lesson) {
  for (const track of [lesson, ...(lesson.checks ?? []), ...(lesson.preparations ?? [])]) {
    if (!track.seconds) continue;
    const score = JSON.parse(readFileSync(path.join(INTRO, track.id + ".json"), "utf8"));
    assert.ok(score.targets.length && score.targets.length % 3 === 0, track.id);
    assert.ok(score.sheetMusic.layouts.one.measures.length, track.id);
    if (lesson.twoHands && !track.label) {
      assert.equal(score.sheetMusic.layouts.two.staves.length, 2, track.id);
      assert.ok(score.handTargets.length && score.handTargets.length % 3 === 0, track.id);
    }
  }
}

test("the course has twenty offline lessons and retains the original badge requirements",
  /** Verify course content and the three short badge titles in every supported language. */ () => {
    const lessons = JSON.parse(readFileSync(path.join(INTRO, "lessons.json"), "utf8"));
    const badges = JSON.parse(readFileSync(path.join(INTRO, "badges.json"), "utf8"));
    assert.equal(lessons.length, 20);
    assert.deepEqual(lessons.flatMap(/** Locate the start of each overview block. */
      (lesson, index) => lesson.blockHeading ? [index + 1] : []), [1, 11]);
    assert.deepEqual(lessons.flatMap(/** Locate the start of each overview section. */
      (lesson, index) => lesson.sectionHeading ? [index + 1] : []), [1, 4, 8, 11, 15, 18]);
    assert.deepEqual(lessons.filter(lesson => lesson.firstBadge).map(lesson => lesson.id),
      ["intro-posture", "intro-middle-c", "intro-first-melody"]);
    assert.deepEqual(lessons.filter(lesson => lesson.badge).map(lesson => lesson.lessonNumber), [8, 10, 14, 17, 20]);
    for (const lesson of lessons) {
      checkScores(lesson);
      for (const step of lesson.steps) {
        if (step.image) assert.ok(readFileSync(path.join(INTRO, step.image + ".webp")).length);
        for (const example of step.examples ?? []) {
          assert.equal(readFileSync(path.join(INTRO, example + ".wav")).toString("ascii", 0, 4), "RIFF");
        }
      }
    }
    for (const language of ["nl", "en", "de", "fr", "es"]) {
      const copy = JSON.parse(readFileSync(path.join(ASSETS, "languages", language + ".json"), "utf8"));
      for (const lesson of lessons) {
        if (lesson.blockHeading) assert.ok(copy[lesson.blockHeading], language);
        if (lesson.sectionHeading) assert.ok(copy[lesson.sectionHeading], language);
        if (lesson.seconds) {
          assert.ok(lessons.some(/** Check that the recommended lesson exists. */ entry => entry.id === lesson.reviewLesson));
          assert.ok(copy["intro_retry_" + lesson.id], lesson.id + " retry in " + language);
        }
        for (const step of lesson.steps) {
          for (const key of [step.title, step.body, step.note, step.alt, ...(step.choices ?? [])]) {
            if (key) assert.ok(copy[key], key + " in " + language);
          }
        }
      }
      for (const badge of badges) assert.ok(copy[badge.title].split(/\s+/).length <= 3, badge.id + " " + language);
    }
  });

test("the sight-reading checkpoint accepts medals but cannot be completed in guided practice",
  /** Cover silver with a note missed after the rest and the bronze boundary. */ () => {
    const reading = { lessonNumber: 8, assessment: "sight" };
    const evidence = { missed: 1, attacks: [[4000, 64, null]] };
    assert.equal(coursePassed(reading, 5, 6, evidence, true), true);
    assert.equal(coursePassed(reading, 3, 6, evidence, true), true);
    assert.equal(coursePassed(reading, 2, 6, evidence, true), false);
    assert.equal(coursePassed(reading, 6, 6, undefined, true), false);
  });

test("the two-hands badge accepts one joint entry and a bronze score",
  /** Check direct input, the relaxed gap, and individual outcomes despite missed notes. */ () => {
    const duet = { lessonNumber: 10, assessment: "duet" };
    const attacks = [[0, 48, -90], [0, 60, 110], [4000, 48, null], [4000, 60, 20]];
    const evidence = { missed: 3, attacks };
    assert.deepEqual(duetEntries(evidence), [true, false]);
    assert.equal(coursePassed(duet, 4, 7, evidence, true), true);
    assert.equal(coursePassed(duet, 3, 7, evidence, true), false);
    assert.equal(coursePassed(duet, 7, 7, evidence, false), false);
    const secondOnly = { attacks: [[0, 48, -100], [0, 60, 101], [4000, 48, 40], [4000, 60, 60]] };
    assert.deepEqual(duetEntries(secondOnly), [false, true]);
    assert.equal(coursePassed(duet, 4, 7, secondOnly, true), true);
    assert.equal(coursePassed(duet, 7, 7, { attacks: attacks.slice(2) }, true), false);
    assert.equal(coursePassed(duet, 7, 7, { attacks: [[0, 48, 201], [0, 60, 201]] }, true), false);
  });

test("badges unlock only at consecutive completion milestones",
  /** Cover skipped lessons, premature backup awards and finishing earlier lessons later. */ () => {
    const lessons = JSON.parse(readFileSync(path.join(INTRO, "lessons.json"), "utf8"));
    const badges = ["first-piano-lessons", "read-music", "two-hands"];
    const previousAwards = [...badges, "future-award"];
    const progress = { [lessons[9].id]: { done: true } };
    assert.deepEqual(eligibleBadges(progress, previousAwards), ["future-award"]);
    for (const [index, lesson] of lessons.entries()) {
      if (index === 9) break;
      progress[lesson.id] = { done: true };
      let count = 0;
      if (index >= 2) count = 1;
      if (index >= 7) count = 2;
      if (index === 8) count = 3;
      const earned = eligibleBadges(progress, []);
      assert.deepEqual(earned, badges.slice(0, count));
      assert.equal(latestCourseBadge(earned)?.id, badges[count - 1]);
    }
  });

test("course exercises require at least bronze in either practice mode",
  /** Check below-bronze and exact-bronze scores for every exercise. */ () => {
    const lessons = JSON.parse(readFileSync(path.join(INTRO, "lessons.json"), "utf8"));
    for (const lesson of lessons.filter(lesson => lesson.seconds)) {
      const course = { ...lesson, courseId: lesson.id };
      const checkpoint = Boolean(lesson.checks || lesson.assessment);
      const timedCourse = { ...course, assessment: lesson.assessment };
      for (const timing of [undefined, { missed: 1, extra: 1, attacks: [] }]) {
        assert.equal(coursePassed(course, 2, 6, timing, true), false, lesson.id);
        const expectsBronze = !checkpoint || (timing && lesson.assessment === "sight");
        assert.equal(coursePassed(timedCourse, 3, 6, timing, true), Boolean(expectsBronze), lesson.id);
      }
    }
  });

test("follow-up badges survive gaps outside their own course and require their milestones",
  /** Verify independent progress, a missing intermediate lesson and both final checks. */ () => {
    const lessons = JSON.parse(readFileSync(path.join(INTRO, "lessons.json"), "utf8"));
    const reading = lessons.slice(10);
    const progress = Object.fromEntries(reading.map(/** Restore completed follow-up lessons. */
      lesson => [lesson.id, { done: true }]));
    assert.deepEqual(eligibleBadges(progress, []), ["reading-staff", "reading-symbols", "reading-score"]);
    delete progress[reading[4].id];
    assert.deepEqual(eligibleBadges(progress, ["reading-score"]), ["reading-staff"]);
    const final = reading.at(-1);
    assert.equal(final.requireAllChecks, true);
    assert.deepEqual(final.checks.map(/** Read the written clef for each final passage. */ check =>
      JSON.parse(readFileSync(path.join(INTRO, check.id + ".json"), "utf8")).soloClef), ["treble", "bass"]);
  });
