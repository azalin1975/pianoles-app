import { sliceFingerTrack } from "./fingering.js";

/**
 * Create a locally derived two-measure score without editing the original or changing hands.
 * @param {object} score Loaded catalog score with packed note tracks.
 * @param {object} notation Resolved notation for the original arrangement.
 * @param {object} plan Transition and source history settings.
 * @returns {object} Rebased score, notation and duration.
 */
export function adaptiveScore(score, notation, plan) {
  const start = plan.lead[1] / 10;
  const end = plan.target[2] / 10;
  const measures = notation?.measures ?? [];
  const original = measures.map(/** Match the saved historical measure identity to current assets. */
    ({ number, start, end }) => [number, start * 10, end * 10]);
  if (JSON.stringify(original) !== JSON.stringify(plan.source.measures)) throw new Error("Score geometry changed");
  const bars = measures.filter(/** Select only the lead-in and destination bars. */ bar => bar.start >= start && bar.end <= end);
  return excerptScore(score, notation, bars, start, end);
}

/**
 * Cut a playable range out of a score while keeping every practice arrangement available.
 * @param {object} score Loaded catalog score with packed note tracks.
 * @param {object} notation Resolved notation for the selected arrangement.
 * @param {object[]} bars Written bars to show for this range.
 * @param {number} start Inclusive first onset in score centiseconds.
 * @param {number} end Exclusive last onset in score centiseconds.
 * @returns {object} Rebased score, notation and duration in seconds.
 * @throws {Error} If no track contains an onset in the range.
 */
export function excerptScore(score, notation, bars, start, end) {
  const excerpt = { ...score, targets: sliceTrack(score.targets, 3, start, end, true) };
  if (score.handTargets) excerpt.handTargets = sliceTrack(score.handTargets, 3, start, end, false);
  if (score.playback) excerpt.playback = sliceTrack(score.playback, 4, start, end, true);
  if (score.fingering) {
    excerpt.fingering = {
      targets: sliceFingerTrack(score.fingering.targets, score.targets, start, end),
      left: sliceFingerTrack(score.fingering.left, score.handTargets, start, end),
      right: sliceFingerTrack(score.fingering.right, score.handTargets, start, end)
    };
  }
  if (!excerpt.targets.length && !excerpt.handTargets?.length && !excerpt.playback?.length) throw new Error("Empty excerpt");

  const clipped = bars.map(/** Rebase measure clocks to the excerpt's time origin. */ bar => ({
    ...bar, start: bar.start - start, end: bar.end - start,
    clock: bar.clock.map(/** Rebase one timing division. */ time => time - start)
  }));
  return { score: excerpt, notation: { ...notation, measures: clipped, origin: start }, seconds: (end - start) / 100 };
}

/**
 * Retain onsets inside the excerpt and clip sounding tails at the endpoint.
 * @param {number[]} track Packed catalog events in centiseconds.
 * @param {number} stride Event width.
 * @param {number} start Inclusive start in centiseconds.
 * @param {number} end Exclusive end in centiseconds.
 * @param {boolean} duration Whether the second field holds note length.
 * @returns {number[]} Excerpt events in local time.
 */
function sliceTrack(track, stride, start, end, duration) {
  const result = [];
  for (let index = 0; index < track.length; index += stride) {
    const time = track[index];
    if (time < start || time >= end) continue;
    const event = track.slice(index, index + stride);
    event[0] -= start;
    if (duration) event[1] = Math.min(event[1], end - time);
    result.push(...event);
  }
  return result;
}
