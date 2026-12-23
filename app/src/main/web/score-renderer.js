import { toFrequency } from "./audio.js";
import { firstNoteAtOrAfter } from "./score-arrangement.js";

export const scoreSampleRate = 24000;
const sustainLevel = 0.13;

const pianoWave = Float32Array.from({ length: 2048 }, /** Build a piano waveform sample at the given table index. */ (_, index) => {
  const phase = 2 * Math.PI * index / 2048;
  return Math.sin(phase) + 0.25 * Math.sin(phase * 2) + 0.1 * Math.sin(phase * 3);
});

const backingWave = Float32Array.from(pianoWave,
  /** Mix the accompaniment waveform with the matching piano table sample. */ (sample, index) => {
  const phase = 2 * Math.PI * index / pianoWave.length;
  return sample + 0.22 * Math.sin(phase * 2) + 0.16 * Math.sin(phase * 3);
});

/**
 * * Synthesize one bounded playback chunk at the requested tempo.
 * Score positions remain in seconds at 1x. Output samples use a fixed 24 kHz
 * rate, so changing tempo does not change pitch. Envelopes and oscillator
 * phases use the absolute output frame, which keeps notes continuous at chunk boundaries.
 * Only notes that overlap the chunk are visited, and the two tracks use separate buffers.
 * @param {BaseAudioContext} context Context used to allocate output buffers.
 * @param {object} lesson Prepared score with separate playback tracks.
 * @param {number} speed Playback multiplier relative to the score tempo.
 * @param {number} origin Starting score position in seconds.
 * @param {number} firstFrame Output frame offset from the segment start.
 * @param {number} frameCount Number of output frames to synthesize.
 * @returns {object} Guide buffer and optional accompaniment buffer.
 */
export function renderScoreChunk(context, lesson, speed, origin, firstFrame, frameCount) {
  const guide = context.createBuffer(1, frameCount, scoreSampleRate);
  const guideSamples = guide.getChannelData(0);
  let backing;
  let backingSamples;
  let guideGain = 1;
  if (lesson.backingNotes.length) {
    backing = context.createBuffer(1, frameCount, scoreSampleRate);
    backingSamples = backing.getChannelData(0);
    guideGain = 0.72;
  }

  const scoreStart = origin + firstFrame * speed / scoreSampleRate;
  const firstNote = firstNoteAtOrAfter(lesson.playbackNotes, scoreStart - lesson.longestNote);
  const chunkEnd = firstFrame + frameCount;
  for (let i = firstNote; i < lesson.playbackNotes.length; i++) {
    const note = lesson.playbackNotes[i];
    const onset = Math.round((note.time - origin) * scoreSampleRate / speed);
    if (onset >= chunkEnd) break;
    const length = Math.round(note.duration * scoreSampleRate / speed);
    const start = Math.max(0, firstFrame - onset);
    const end = Math.min(length, chunkEnd - onset);
    if (start >= end) continue;

    let output = backingSamples;
    let wave = backingWave;
    let decay = 1.6;
    let gain = 2.6;
    if (note.hand) {
      output = guideSamples;
      wave = pianoWave;
      decay = 3;
      gain = guideGain;
    }
    const attack = Math.min(scoreSampleRate * 0.012, length * 0.25);
    const release = Math.min(scoreSampleRate * 0.035, length * 0.35);
    const phaseStep = toFrequency(note.midi) * wave.length / scoreSampleRate;
    const decayStep = Math.exp(-decay / scoreSampleRate);
    let phase = start * phaseStep % wave.length;
    const peak = note.gain * gain;
    const sustain = peak * sustainLevel;
    let amplitude = (peak - sustain) * decayStep ** start;
    for (let frame = start; frame < end; frame++) {
      const envelope = Math.min(1, frame / attack, (length - frame) / release);
      output[onset + frame - firstFrame] += (amplitude + sustain) * envelope * wave[Math.floor(phase)];
      phase = (phase + phaseStep) % wave.length;
      amplitude *= decayStep;
    }
  }

  // A fixed ceiling avoids changing the track gain every time a chunk changes.
  for (let i = 0; i < frameCount; i++) {
    const guideValue = guideSamples[i];
    const backingValue = backingSamples?.[i] ?? 0;
    const peak = Math.max(Math.abs(guideValue + backingValue), Math.abs(guideValue), Math.abs(backingValue));
    if (peak <= 0.92) continue;
    const scale = 0.92 / peak;
    guideSamples[i] *= scale;
    if (backingSamples) backingSamples[i] *= scale;
  }
  return { guide, backing };
}
