import { createChordDetector, createPairDetector, createPitchDetector } from "./pitch-detection.js";

/**
 * * Own the PCM capture and detector instances for one lesson. The controller
 * supplies the current lesson and request generation for cancellation.
 * @param {object} options Native bridge, lesson reader and request lifecycle hooks.
 * @returns {object} Capture and detection operations for the active input.
 */
export function createMicrophoneCapture({ nativeMicrophone, readLesson, isCurrentRequest, onUnavailable }) {
  let stream;
  let analyser;
  let micSamples;
  let detector;
  let pairDetector;
  let chordDetector;

  /**
   * * Start native capture and wait until the bridge reports its sample rate.
   * @param {number} id Request generation; abandon work if the lesson cancels it.
   * @throws {Error} Capture is denied, unavailable or timed out.
   * @param {boolean} continuous Whether timed practice needs chord detection.
   */
  async function openNativeMicrophone(id, continuous) {
    nativeMicrophone.start();
    const deadline = performance.now() + 60000;
    while (isCurrentRequest(id) && performance.now() < deadline) {
      await new Promise(/** Retry the native microphone after a 50 ms delay. */ resolve => setTimeout(resolve, 50));
      if (!isCurrentRequest(id)) return;
      const status = nativeMicrophone.status();
      if (status === "denied") throw new Error("denied");
      if (status === "unavailable" || status === "stopped") throw new Error("unavailable");
      const rate = Number(status);
      if (rate > 0) {
        configureDetectors(rate, continuous);
        return;
      }
    }
    if (isCurrentRequest(id)) throw new Error("unavailable");
  }

  /**
   * * Allocate the detectors and shared PCM history required by the current hand mode.
   * @param {number} rate Device capture sample rate in hertz.
   * @param {boolean} continuous Whether to measure nearby pitches in timed practice.
   */
  function configureDetectors(rate, continuous) {
    const lesson = readLesson();
    detector = createPitchDetector(rate);
    pairDetector = lesson.twoHands ? createPairDetector(rate) : null;
    // Timed practice measures pitches across nearby onsets, even for one hand.
    chordDetector = lesson.full || continuous ? createChordDetector(rate) : null;
    const size = Math.max(detector.size, pairDetector?.size ?? 0, chordDetector?.size ?? 0);
    micSamples = new Float32Array(2 ** Math.ceil(Math.log2(size)));
  }

  /**
   * * Connect browser capture to an analyser without monitoring it on the speakers.
   * @param {AudioContext} audio Shared audio context.
   * @param {number} id Request generation; stop late tracks after cancellation.
   * @param {boolean} continuous Whether timed practice needs chord detection.
   */
  async function openBrowserMicrophone(audio, id, continuous) {
    const input = await navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false }
    });
    if (!isCurrentRequest(id)) {
      input.getTracks().forEach(/** Stop a browser track from an input request that was canceled. */ track => track.stop());
      return;
    }
    stream = input;
    configureDetectors(audio.sampleRate, continuous);
    analyser = audio.createAnalyser();
    analyser.fftSize = micSamples.length;
    audio.createMediaStreamSource(stream).connect(analyser);
  }

  /**
   * Read current PCM samples from the browser analyser or native bridge.
   * Native frames contain little-endian signed 16-bit PCM encoded as Base64.
   * The rolling sample buffer retains enough history for every detector.
   *
   * @returns {boolean} Whether fresh input is available for detection.
   */
  function readMicrophoneSamples() {
    if (!nativeMicrophone) {
      analyser.getFloatTimeDomainData(micSamples);
      return true;
    }
    const encoded = nativeMicrophone.readFrame();
    if (!encoded) {
      if (nativeMicrophone.status() === "unavailable") {
        onUnavailable();
      }
      return false;
    }

    const bytes = atob(encoded);
    const count = Math.min(micSamples.length, bytes.length / 2);
    const firstByte = bytes.length - count * 2;
    const destination = micSamples.length - count;
    micSamples.copyWithin(0, count);
    for (let i = 0; i < count; i++) {
      const offset = firstByte + i * 2;
      let sample = bytes.charCodeAt(offset) | (bytes.charCodeAt(offset + 1) << 8);
      if (sample >= 32768) sample -= 65536;
      micSamples[destination + i] = sample / 32768;
    }
    return true;
  }

  /**
   * Open the platform capture path for this permission request.
   * @param {AudioContext} audio Context used for browser capture.
   * @param {number} id Request generation for this capture attempt.
   * @param {boolean} continuous Whether timed practice needs chord detection.
   */
  async function open(audio, id, continuous) {
    if (nativeMicrophone) await openNativeMicrophone(id, continuous);
    else await openBrowserMicrophone(audio, id, continuous);
  }

  /** Stop capture and drop the browser analyser and stream. */
  function stop() {
    nativeMicrophone?.stop();
    stream?.getTracks().forEach(/** Stop one browser microphone track when closing the session. */ track => track.stop());
    stream = null;
    analyser = null;
  }

  /** Detect one pitch in the newest complete PCM window. */
  function detectPitch() {
    return detector.detect(micSamples, micSamples.length - detector.size);
  }

  /**
   * Measure the expected left and right pitches in the rolling PCM window.
   * @param {number} left Left-hand MIDI pitch.
   * @param {number} right Right-hand MIDI pitch.
   */
  function detectPair(left, right) {
    return pairDetector.detect(micSamples, left, right);
  }

  /**
   * Measure the requested chord pitches in the rolling PCM window.
   * @param {Iterable<number>} expected MIDI pitches to measure in the current frame.
   */
  function detectChord(expected) {
    return chordDetector.detect(micSamples, expected);
  }

  return { open, stop, readMicrophoneSamples, detectPitch, detectPair, detectChord };
}
