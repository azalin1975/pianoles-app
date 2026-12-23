"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { PlaybackSession } = require("../../app/src/main/web/playback.js");

test("playback replaces scheduled sources and stops them on pause or reset",
  /** Exercise source cleanup and score-clock continuity without an output device. */ () => {
    const sources = [];
    const audio = {
      currentTime: 0,
      /** Allocate PCM buffers for synthesized score chunks. */
      createBuffer(channelCount, length, sampleRate) {
        const data = new Float32Array(length);
        assert.equal(channelCount, 1);
        return {
          duration: length / sampleRate,
          /** Expose the mono buffer for the renderer. */
          getChannelData() { return data; }
        };
      },
      /** Provide the shared mixer node used by each source. */
      createGain() {
        return {
          gain: {},
          /** Accept the connection to the test audio destination. */
          connect() {}
        };
      },
      /** Track scheduled voices and assert each is stopped at most once. */
      createBufferSource() {
        return {
          stopped: false,
          /** Accept the connection to the test gain bus. */
          connect() {},
          /** Register the voice as soon as it is scheduled. */
          start() { sources.push(this); },
          /** Record cancellation of this scheduled voice. */
          stop() {
            assert.equal(this.stopped, false);
            this.stopped = true;
          }
        };
      }
    };
    const playback = new PlaybackSession({
      /** Provide the test audio clock and buffer factory. */
      getContext: () => audio,
      /** Supply unity gain for the test channels. */
      effectiveVolume: () => 1
    });
    const options = {
      end: 2,
      lesson: { backingNotes: [], playbackNotes: [], longestNote: 0 },
      practicing: false
    };

    playback.playUntil({ ...options, position: 0, speed: 1 });
    const original = sources.slice();
    assert.ok(original.length > 1);
    audio.currentTime = 0.1;
    const position = playback.currentTime(0);
    playback.playUntil({ ...options, position, speed: 2 });
    assert.ok(original.every(/** Check that each original voice was canceled. */ source => source.stopped));
    assert.ok(sources.length > original.length);
    assert.equal(playback.currentTime(0), position);

    playback.stopSegment();
    assert.equal(playback.getSegment(), undefined);
    assert.equal(playback.currentTime(position), position);
    assert.ok(sources.every(/** Check that pausing canceled the replacement voices. */ source => source.stopped));

    playback.playUntil({ ...options, position: 0, speed: 2 });
    playback.stopSegment();
    assert.equal(playback.currentTime(0), 0);
    assert.ok(sources.every(/** Check that resetting canceled the latest voices. */ source => source.stopped));
  });

test("practice schedules only accompaniment and listening restores the guide",
  /** Check synthesized channel routing and silent practice with imported recordings. */ () => {
    const guideVolume = {};
    const backingVolume = {};
    const destinations = [];
    const audio = {
      currentTime: 0,
      /** Allocate an empty mono chunk for the score renderer. */
      createBuffer(channels, length, sampleRate) {
        const samples = new Float32Array(length);
        assert.equal(channels, 1);
        return {
          duration: length / sampleRate,
          /** Return the buffer's mono samples. */
          getChannelData: () => samples
        };
      },
      /** Provide individually identifiable gain buses. */
      createGain() {
        return { gain: {}, /** Accept connection to the test output. */ connect() {} };
      },
      /** Capture the destination assigned to each scheduled source. */
      createBufferSource() {
        return {
          /** Record the gain bus used by the source. */
          connect(target) { destinations.push(target); },
          /** Accept scheduling without starting a real audio device. */
          start() {},
          /** Accept cancellation without a real audio device. */
          stop() {}
        };
      }
    };
    const playback = new PlaybackSession({ getContext: () => audio, effectiveVolume: () => 1,
      guideVolume, backingVolume });
    const lesson = { playbackNotes: [], longestNote: 0, backingNotes: [{}] };
    const options = { end: 1, position: 0, speed: 1 };

    playback.playUntil({ ...options, lesson, practicing: true });
    assert.ok(destinations.length > 0);
    assert.ok(destinations.every(bus => bus === playback.volumeBus(backingVolume)));

    destinations.length = 0;
    playback.playUntil({ ...options, lesson: { ...lesson, buffer: { duration: 1 } }, practicing: true });
    assert.equal(destinations.length, 0);
    assert.equal(playback.getSegment().audible, false);

    playback.playUntil({ ...options, lesson, practicing: false });
    assert.ok(destinations.includes(playback.volumeBus(guideVolume)));
  });
