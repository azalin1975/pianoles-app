"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { PracticeSession } = require("../../app/src/main/web/practice-session.js");

test("practice can retry after a mobile browser leaves audio resume pending",
  /** Simulate a suspended Web Audio context and advance the startup deadline. */ async context => {
    context.mock.timers.enable({ apis: ["setTimeout"] });
    const session = new PracticeSession({});
    let primed = false;
    let cleaned = false;
    const audio = {
      state: "suspended",
      sampleRate: 48000,
      /** Reproduce the browser leaving resume pending. */
      resume() { return new Promise(/** Keep this test promise unresolved. */ () => {}); },
      /** Supply a silent buffer for the test source. */
      createBuffer() { return {}; },
      /** Track synchronous startup and cleanup of the silent source. */
      createBufferSource() {
        return {
          /** Accept the output connection. */
          connect() {},
          /** Record whether the silent source was started. */
          start() { primed = true; },
          /** Record cleanup after the deadline. */
          disconnect() { cleaned = true; }
        };
      }
    };
    const options = {
      /** Return the same context so the user gesture can retry it. */
      getContext: () => audio,
      screenInput: true,
      /** Keep the test page visible. */
      isHidden: () => false
    };
    const startup = session.prepare(options);
    assert.equal(primed, true);
    context.mock.timers.tick(3000);
    const result = await startup;
    assert.equal(result.status, "failed");
    assert.equal(result.error.message, "audio-start-timeout");
    assert.equal(cleaned, true);
    audio.state = "running";
    assert.deepEqual(await session.prepare(options), { status: "ready" });
  });

test("screen practice resumes audio without requesting microphone input",
  /** Verify that screen input is ready without opening the native bridge. */ async () => {
    const bridge = {
      /** Fail the test if screen practice attempts to start capture. */
      start() { assert.fail("Screen practice requested the microphone"); }
    };
    const session = new PracticeSession({ nativeMicrophone: bridge });
    const audio = {
      /** Simulate a successful audio resume. */
      async resume() {}
    };

    const result = await session.prepare({
      /** Return the shared test audio context. */
      getContext: () => audio,
      screenInput: true,
      /** Keep the lesson visible. */
      isHidden: () => false
    });

    assert.deepEqual(result, { status: "ready" });
  });

test("cancelling a browser permission request releases its late stream",
  /** Simulate permission resolving after a different practice attempt has started. */ async () => {
    const permission = Promise.withResolvers();
    const requested = Promise.withResolvers();
    const session = new PracticeSession({});
    const previousNavigator = Object.getOwnPropertyDescriptor(globalThis, "navigator");
    let stopped = 0;

    Object.defineProperty(globalThis, "navigator", {
      configurable: true,
      value: {
        mediaDevices: {
          /** Wait for the test to explicitly grant permission. */
          getUserMedia() {
            requested.resolve();
            return permission.promise;
          }
        }
      }
    });

    try {
      const options = {
        /** Return an audio context that resumes immediately. */
        getContext: () => ({
          /** Simulate a successful audio resume. */
          async resume() {}
        }),
        /** Keep the lesson visible throughout both attempts. */
        isHidden: () => false
      };
      const first = session.prepare({ ...options, screenInput: false });
      await requested.promise;
      session.cancel();
      const second = await session.prepare({ ...options, screenInput: true });
      permission.resolve({
        /** Return the track belonging only to the canceled permission attempt. */
        getTracks() {
          return [{
            /** Record cleanup of the late microphone track. */
            stop() { stopped++; }
          }];
        }
      });

      assert.deepEqual(second, { status: "ready" });
      assert.deepEqual(await first, { status: "cancelled" });
      assert.equal(stopped, 1);
    } finally {
      if (previousNavigator) Object.defineProperty(globalThis, "navigator", previousNavigator);
      else delete globalThis.navigator;
    }
  });

test("timed microphone practice can analyse silence in a single-hand arrangement",
  /** Check that timed practice prepares its chord detector even for a melody. */ async () => {
    const session = new PracticeSession({
      nativeMicrophone: {
        /** Simulate a recorder that is ready to capture. */
        start() {},
        /** Report the recorder sample rate in hertz. */
        status: () => "48000",
        /** Supply a silent PCM sample. */
        readFrame: () => "AAA=",
        /** Release the simulated recorder. */
        stop() {}
      },
      /** Return a score that normally uses only the single-pitch detector. */
      readLesson: () => ({ full: false, twoHands: false })
    });

    try {
      const result = await session.prepare({
        /** Return the already running test audio context. */
        getContext: () => ({ state: "running" }),
        screenInput: false,
        continuous: true,
        /** Keep the lesson page visible during startup. */
        isHidden: () => false
      });
      assert.deepEqual(result, { status: "ready" });
      assert.equal(session.readMicrophoneSamples(), true);
      assert.deepEqual(session.detectChord([60, 64]), new Map());
    } finally {
      session.cancel();
    }
  });
