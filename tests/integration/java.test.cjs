"use strict";

const { execFileSync } = require("node:child_process");
const { mkdtempSync, readFileSync, readdirSync, rmSync } = require("node:fs");
const { tmpdir } = require("node:os");
const path = require("node:path");
const test = require("node:test");

const PROJECT = path.resolve(__dirname, "../..");
const ANDROID = path.join(PROJECT, "app/src/main/java/nl/pianoles");
const FIXTURES = path.join(__dirname, "android");

/**
 * Compile production Java and test fixtures, then run the fixture entry point.
 * @param {string} output Temporary compiler output directory.
 * @param {string[]} sources Java source paths.
 * @param {string} entryPoint Fully qualified fixture class.
 * @param {string[]} args Arguments for the fixture.
 */
function runJava(output, sources, entryPoint, args = []) {
  execFileSync("javac", ["-d", output, ...sources], { stdio: "inherit" });
  execFileSync("java", ["-cp", output, entryPoint, ...args], { stdio: "inherit" });
}

test("the Android bridge waits for recorder release and cancels a queued restart on close",
  /** Exercise the production bridge against a recorder with deliberately delayed release. */ () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-bridge-"));
    const sources = readdirSync(FIXTURES, { recursive: true })
      .filter(/** Keep only Java fixture sources. */ file => file.endsWith(".java"))
      .map(/** Resolve each fixture relative to its source directory. */ file => path.join(FIXTURES, file));

    try {
      runJava(output, [...sources, path.join(ANDROID, "MicrophoneBridge.java")], "nl.pianoles.BridgeCheck");
    } finally {
      rmSync(output, { recursive: true, force: true });
    }
  });

test("the native timeline waits for a fresh correct note while listening advances freely",
  /** Compile the native timeline independently from Android view and audio APIs. */ () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-native-timeline-"));
    const nativeSources = path.join(ANDROID, "nativepreview");
    try {
      const catalog = JSON.parse(readFileSync(path.join(PROJECT, "app/src/main/assets/languages/nl.json"), "utf8"));
      runJava(output, [
        path.join(ANDROID, "Translations.java"),
        path.join(nativeSources, "PracticeTimeline.java"),
        path.join(nativeSources, "PerformanceAttempt.java"),
        path.join(nativeSources, "TimingSummary.java"),
        path.join(nativeSources, "PracticeMode.java"),
        path.join(nativeSources, "ScoreNote.java"),
        path.join(nativeSources, "PracticePhrase.java"),
        path.join(__dirname, "NativeTimelineCheck.java")
      ], "nl.pianoles.nativepreview.NativeTimelineCheck", [catalog.timing_totals]);
    } finally {
      rmSync(output, { recursive: true, force: true });
    }
  });

test("native PCM detection recognizes melody notes and rejects a missing chord tone",
  /** Run the detector against generated mono frames without an Android device. */ () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-native-pitch-"));
    try {
      runJava(output, [
        path.join(ANDROID, "nativepreview", "NativePitch.java"),
        path.join(__dirname, "NativePitchCheck.java")
      ], "nl.pianoles.nativepreview.NativePitchCheck");
    } finally {
      rmSync(output, { recursive: true, force: true });
    }
  });

test("the native input check counts attacks and distinguishes silence from unclear sound",
  /** Run the shared check rules without a microphone, MIDI service or view clock. */ () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-native-input-check-"));
    try {
      runJava(output, [
        path.join(ANDROID, "nativepreview", "NativeInputCheckProgress.java"),
        path.join(__dirname, "NativeInputCheckProgressCheck.java")
      ], "nl.pianoles.nativepreview.NativeInputCheckProgressCheck");
    } finally {
      rmSync(output, { recursive: true, force: true });
    }
  });

test("native score audio keeps its beat for thirty minutes and respects guided holds",
  /** Run the production mixer without platform audio hardware or a view clock. */ () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-native-mixer-"));
    const sources = path.join(ANDROID, "nativepreview");
    try {
      runJava(output, [
        path.join(sources, "ScoreBeat.java"),
        path.join(sources, "ScoreNote.java"),
        path.join(sources, "ScoreMixer.java"),
        path.join(__dirname, "NativeMixerCheck.java")
      ], "nl.pianoles.nativepreview.NativeMixerCheck");
    } finally {
      rmSync(output, { recursive: true, force: true });
    }
  });
