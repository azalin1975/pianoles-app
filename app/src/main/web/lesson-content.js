import { BEGINNER_ON_TIME_SECONDS } from "./timing-summary.js";
import { focusedKeyboardRange, PIANO_LOW, PIANO_HIGH } from "./keyboard-geometry.js";
import { transcribe } from "./audio-transcription.js";
import { makePhraseScore, makeSong } from "./score-arrangement.js";
import { targetPitches } from "./score-library.js";

/**
 * Prepare the selected score and determine the keyboard range needed to play it.
 * @param {object} song Catalog metadata for the selected piece.
 * @param {object} score Local score containing packed note tracks.
 * @param {object} selection Practice mode and optional phrase with its hand step.
 * @returns {object} Lesson tracks and the keyboard range used by the renderer.
 */
export function prepareScoreLesson(song, score, { hands, phrase, phrasePart }) {
  const arrangement = phrase ? makePhraseScore(score, phrase, phrasePart) : { ...song, ...score };
  const usesHandTargets = phrase ? Boolean(score.handTargets?.length) : hands === "2";
  const handTargets = usesHandTargets ? arrangement.handTargets : null;
  const fullScore = !phrase && hands === "full";
  const lesson = makeSong(arrangement, handTargets, fullScore);
  lesson.soloClef = score.soloClef;
  if (song.level === "level_beginner" || song.level === "level_easy") {
    lesson.onTimeSeconds = BEGINNER_ON_TIME_SECONDS;
  }
  setKeyboardRanges(lesson);
  return lesson;
}

/**
 * Store the practice-only and full playback bounds when loading a lesson.
 * @param {object} lesson Loaded targets and optional accompaniment tracks to annotate.
 */
function setKeyboardRanges(lesson) {
  let lowest = 127;
  let highest = 0;
  for (const target of lesson.notes) {
    for (const pitch of targetPitches(target)) {
      lowest = Math.min(lowest, pitch);
      highest = Math.max(highest, pitch);
    }
  }
  lesson.focusedKeyboardRange = focusedKeyboardRange(lowest, highest);
  for (const note of lesson.playbackNotes ?? []) {
    lowest = Math.min(lowest, note.midi);
    highest = Math.max(highest, note.midi);
  }
  const low = Math.floor(lowest / 12) * 12;
  const octaves = Math.max(2, Math.floor((highest - low) / 12) + 1);
  // Only actual notes may extend the keyboard beyond a standard piano.
  const bounds = focusedKeyboardRange(lowest, highest);
  lesson.fullKeyboardRange = {
    low: Math.max(low, Math.min(PIANO_LOW, bounds.low)),
    high: Math.min(low + octaves * 12 - 1, Math.max(PIANO_HIGH, bounds.high))
  };
}

/**
 * Decode a local audio file and prepare its detected melody for practice.
 * @param {File} file User-selected WAV or MP3 recording.
 * @param {AudioContext} audio Context used to decode the recording.
 * @returns {Promise<object|null>} Prepared lesson, or null if no notes were found.
 * @throws {Error} If the file cannot be read, decoded or analyzed.
 */
export async function prepareRecordingLesson(file, audio) {
  const buffer = await audio.decodeAudioData(await file.arrayBuffer());
  const notes = await transcribe(buffer);
  if (!notes.length) return null;

  const practiceNotes = notes.map(
    /** Link the detected note to its right-hand practice target. */
    (note, targetIndex) => ({ ...note, targetIndex, hand: "right" }));
  const longestNote = notes.reduce(
    /** Track the maximum detected duration in seconds for the renderer. */
    (longest, note) => Math.max(longest, note.duration), 0);
  const lesson = { buffer, duration: buffer.duration, notes, practiceNotes, longestNote };
  setKeyboardRanges(lesson);
  return lesson;
}
