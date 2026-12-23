import { sliceFingerTrack } from "./fingering.js";

/**
 * Match each practice event to the nearest unused performed note of the same pitch.
 * Matching within 55 ms tolerates quantization differences. Annotates the source notes
 * with their practice hand and returns a separate track ordered by practice target.
 */
function matchPracticeNotes(targets, playbackNotes, twoHands) {
  const notesByPitch = new Map();
  for (const note of playbackNotes) {
    if (!notesByPitch.has(note.midi)) notesByPitch.set(note.midi, []);
    notesByPitch.get(note.midi).push(note);
  }
  const practiceNotes = [];
  for (const [targetIndex, target] of targets.entries()) {
    const pitches = twoHands
      ? [["left", target.left, target.leftFinger], ["right", target.right, target.rightFinger]]
      : [[target.hand, target.midi, target.finger]];
    for (const [hand, midi, finger] of pitches) {
      if (!midi) continue;
      const candidates = notesByPitch.get(midi) ?? [];
      let match;
      for (let index = firstNoteAtOrAfter(candidates, target.time - 0.055); index < candidates.length; index++) {
        const note = candidates[index];
        if (note.time > target.time + 0.055) break;
        if (!note.hand && (!match || Math.abs(note.time - target.time) < Math.abs(match.time - target.time))) match = note;
      }
      if (match) match.hand = hand;
      practiceNotes.push({ midi, hand, finger, time: target.time, targetIndex,
        duration: match?.duration ?? target.duration ?? 0.15 });
    }
  }
  return practiceNotes;
}

/**
 * Find the insertion index for a time in a track sorted by onset.
 * The returned position is the first event at or after the time, or the track length.
 */
export function firstNoteAtOrAfter(notes, time) {
  let low = 0;
  let high = notes.length;
  while (low < high) {
    const middle = Math.floor((low + high) / 2);
    if (notes[middle].time < time) low = middle + 1;
    else high = middle;
  }
  return low;
}

/**
 * Extract a score excerpt, rebasing centisecond onsets to the phrase start.
 * @param {object} score Complete score and arrangements.
 * @param {object} phrase Inclusive start and exclusive end in centiseconds.
 * @param {string} part Right hand, left hand or both hands.
 * @returns {object} Excerpt with playback and selected practice targets.
 */
export function makePhraseScore(score, phrase, part) {
  const { start, end } = phrase;
  /**
   * * Copy fixed-width event records inside the current phrase and rebase their onset.
   * @param {number[]} data Packed event array, with timestamps in centiseconds.
   * @param {number} width Number of fields per event.
   * @returns {number[]} Packed events rebased to the phrase start.
   */
  function sliceNotes(data, width) {
    const notes = [];
    for (let i = 0; i < data.length; i += width) {
      if (data[i] >= start && data[i] < end) {
        notes.push(data[i] - start, ...data.slice(i + 1, i + width));
      }
    }
    return notes;
  }

  const targets = sliceNotes(score.targets, 3);
  const arrangement = sliceNotes(score.handTargets ?? [], 3);
  const handTargets = [];
  const leftFingers = sliceFingerTrack(score.fingering?.left, score.handTargets, start, end);
  const rightFingers = sliceFingerTrack(score.fingering?.right, score.handTargets, start, end);
  let leftMarkers = "";
  let rightMarkers = "";
  const playback = sliceNotes(score.playback ?? [], 4);
  if (!score.playback) {
    for (let i = 0; i < targets.length; i += 3) {
      playback.push(targets[i], Math.round(targets[i + 1] * 0.86), targets[i + 2], 192);
    }
  }
  for (let i = 0; i < arrangement.length; i += 3) {
    const [time, bass, melody] = arrangement.slice(i, i + 3);
    if (bass && !score.playback) playback.push(time, 45, bass, 96);
    const left = part === "right" ? 0 : bass;
    const right = part === "left" ? 0 : melody;
    if (left || right) {
      handTargets.push(time, left, right);
      if (leftFingers) leftMarkers += leftFingers[i / 3];
      if (rightFingers) rightMarkers += rightFingers[i / 3];
    }
  }
  const solo = arrangement.length > 0 && part !== "both";
  const fingering = score.fingering && {
    targets: sliceFingerTrack(score.fingering.targets, score.targets, start, end),
    left: leftMarkers,
    right: rightMarkers
  };
  return { seconds: (end - start) / 100, targets, playback, handTargets, solo, fingering, soloClef: score.soloClef };
}

/**
 * Convert packed score data into separate practice and playback event tracks.
 * Packed onsets and durations are in centiseconds; normalized events use seconds.
 * @param {object} song Score to normalize.
 * @param {?number[]} handTargets Packed two-hand arrangement, if selected.
 * @param {boolean} full Whether to turn all performed notes into practice targets.
 * @returns {object} Lesson data ready for chunked playback and drawing.
 */
export function makeSong(song, handTargets, full) {
  const notes = [];
  for (let index = 0; index < song.targets.length; index += 3) {
    const [time, duration, midi] = song.targets.slice(index, index + 3);
    notes.push({ midi, time: time / 100, duration: duration / 100,
      hand: song.soloClef === "bass" ? "left" : "right", finger: song.fingering?.targets?.[index / 3] });
  }
  const targets = handTargets || full ? [] : notes;
  if (handTargets) {
    for (let index = 0; index < handTargets.length; index += 3) {
      const [time, left, right] = handTargets.slice(index, index + 3);
      targets.push({ time: time / 100, midi: right || left, left, right,
        leftFinger: song.fingering?.left?.[index / 3], rightFinger: song.fingering?.right?.[index / 3] });
    }
  }
  const rate = 24000;
  const scoreLength = Math.floor(song.seconds * rate);
  let playbackNotes = [];
  /**
   * * Append a performed note whose sample-aligned duration fits inside the score.
   * @param {number} time Onset in seconds.
   * @param {number} duration Length in seconds before clipping to the score.
   * @param {number} midi MIDI pitch of the event.
   * @param {number} gain Linear gain of the note.
   */
  function addNote(time, duration, midi, gain) {
    const start = Math.round(time * rate);
    const length = Math.min(scoreLength - start, Math.floor(duration * rate));
    if (length <= 0 || gain <= 0) return;
    playbackNotes.push({ time: start / rate, duration: length / rate, midi, gain });
  }
  if (song.playback) {
    for (let index = 0; index < song.playback.length; index += 4) {
      const [time, duration, midi, velocity] = song.playback.slice(index, index + 4);
      addNote(time / 100, duration / 100, midi, velocity * 0.00125);
    }
  } else {
    for (const note of notes) addNote(note.time, note.duration * 0.86, note.midi, 0.24);
    for (const target of handTargets ? targets : []) {
      if (target.left) addNote(target.time, 0.45, target.left, 0.12);
    }
  }
  playbackNotes.sort(/** Sort playback events by onset in seconds. */ (first, second) => first.time - second.time);
  let practiceNotes;
  if (full) {
    for (const note of playbackNotes) {
      let group = targets.at(-1);
      if (!group || note.time - group.time > 0.03) {
        group = { time: note.time, midi: note.midi, pitches: [] };
        targets.push(group);
      }
      if (!group.pitches.includes(note.midi)) group.pitches.push(note.midi);
      note.hand = "right";
      note.targetIndex = targets.length - 1;
    }
    for (const target of targets) target.pitches.sort(
      /** Sort chord pitches by ascending MIDI number. */ (left, right) => left - right);
    practiceNotes = playbackNotes;
  } else {
    practiceNotes = matchPracticeNotes(targets, playbackNotes, Boolean(handTargets));
  }
  if (song.solo) playbackNotes = playbackNotes.filter(/** Keep only target notes in a solo arrangement. */ note => note.hand);
  const backingNotes = playbackNotes.filter(/** Select notes assigned to the accompaniment. */ note => !note.hand);
  const longestNote = [...playbackNotes, ...practiceNotes].reduce(
    /** Track the maximum note duration in seconds across both tracks. */ (longest, note) => Math.max(longest, note.duration), 0);
  const lesson = { duration: song.seconds, notes: targets, playbackNotes, practiceNotes, longestNote, full, backingNotes,
    previewGuideNotes: playbackNotes.filter(
      /** Select the guide notes to play in listening mode. */ note => note.hand), twoHands: Boolean(handTargets) };
  return lesson;
}
