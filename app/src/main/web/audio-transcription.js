import { createPitchDetector } from "./pitch-detection.js";

/**
 * Extract a monophonic practice line from the first channel of a decoded recording.
 * Frames advance by 25 ms and repeated detections stabilize pitch changes.
 * Yields periodically so the browser can repaint while analyzing the recording.
 * @param {AudioBuffer} buffer Decoded source audio.
 * @returns {Promise<Array>} Detected notes with original timing in seconds.
 */
export async function transcribe(buffer) {
  const detector = createPitchDetector(buffer.sampleRate);
  const channel = buffer.getChannelData(0);
  const hop = Math.round(buffer.sampleRate * 0.025);
  const notes = [];
  let candidate = null;
  let count = 0;
  let active = null;
  let previousRms = 0;
  for (let offset = 0, frame = 0; offset + detector.size <= channel.length; offset += hop, frame++) {
    const { midi, rms } = detector.detect(channel, offset);
    if (midi === active && midi !== null && rms > previousRms * 2.4 && previousRms > 0 &&
        offset / buffer.sampleRate - notes[notes.length - 1].time > 0.16) {
      active = null;
      count = 0;
    }
    previousRms = rms;
    if (midi !== candidate) {
      candidate = midi;
      count = 0;
    }
    count++;
    if (count === 3 && candidate !== active) {
      const time = (offset - 2 * hop) / buffer.sampleRate;
      const previous = notes.at(-1);
      if (previous && previous.duration === undefined) previous.duration = time - previous.time;
      active = candidate;
      if (active !== null) notes.push({ midi: active, time });
    }
    if (frame % 64 === 63) await new Promise(
      /** Resume transcription after yielding to the browser. */ resolve => setTimeout(resolve, 0));
  }
  const last = notes.at(-1);
  if (last && last.duration === undefined) last.duration = buffer.duration - last.time;
  return notes;
}
