import { resumeLessonAudio } from "./audio-startup.js";
import { renderScoreChunk, scoreSampleRate } from "./score-renderer.js";

const NOTE_GAIN = 0.24;

/** Play short examples from written notes, so a lesson needs no separate recording. */
export class CourseAudio {
  #getContext;
  #source;

  /** @param {function(): AudioContext} getContext reads the audio context shared with the exercises */
  constructor(getContext) {
    this.#getContext = getContext;
  }

  /**
   * Replace the current example with a new one. A device without audio keeps the lesson usable.
   * @param {number[][]} rows onset and length in centiseconds, followed by the MIDI pitch
   */
  async play(rows) {
    const context = this.#getContext();
    const source = context.createBufferSource();
    this.stop();
    this.#source = source;
    source.buffer = renderExample(context, rows);
    source.connect(context.destination);
    try {
      await resumeLessonAudio(context);
    } catch {
      return;
    }
    // Another example or the next step may have taken over while the audio was starting.
    if (this.#source === source) source.start();
  }

  /** Silence the current example before leaving a step or starting another one. */
  stop() {
    this.#source?.disconnect();
    this.#source = undefined;
  }
}

/**
 * Synthesize the example with the same piano sound as the exercises.
 * @param {BaseAudioContext} context allocates the sample buffer
 * @param {number[][]} rows onset and length in centiseconds, followed by the MIDI pitch
 * @returns {AudioBuffer} complete example
 */
function renderExample(context, rows) {
  const playbackNotes = rows.map(
    /** Convert one compact row to a score event in seconds. */
    ([start, length, midi]) => ({ time: start / 100, duration: length / 100, midi, gain: NOTE_GAIN, hand: "right" }));
  playbackNotes.sort(/** Keep the onset order expected by the renderer. */ (first, second) => first.time - second.time);
  const seconds = Math.max(...playbackNotes.map(/** Find where each note ends. */ note => note.time + note.duration));
  const longestNote = Math.max(...playbackNotes.map(/** Read one note length. */ note => note.duration));
  const score = { playbackNotes, backingNotes: [], longestNote };
  return renderScoreChunk(context, score, 1, 0, 0, Math.ceil(seconds * scoreSampleRate)).guide;
}
