/**
 * Create a sequential, pitch-preserving renderer for a decoded recording.
 * The input origin is in seconds. Output frames advance uniformly at the input
 * sample rate, while the ideal input position advances by speed times that rate.
 * For each 20 ms hop, search near the ideal position for the waveform that best
 * matches the preceding grain's overlap. Crossfade the matching waveforms in
 * every channel using the same offset to preserve stereo alignment. The search
 * is anchored to the ideal position to prevent timing drift.
 */
export function createRecordingRenderer(context, input, speed, origin) {
  const rate = input.sampleRate;
  const hop = Math.round(rate * 0.02);
  const search = Math.round(rate * 0.008);
  const stride = Math.max(1, Math.floor(rate / 8000));
  const channels = Array.from({ length: input.numberOfChannels },
    /** Read the input samples for one source channel. */ (_, channel) => input.getChannelData(channel));
  const first = Math.round(origin * rate);
  let previous;
  let grain;
  let remaining = 0;

  /**
   * * Find a bounded grain offset by maximizing normalized correlation.
   * Subsampling keeps the search cost bounded, and silence keeps the nominal offset.
   * @param {number} expected Nominal grain start in source frames.
   * @returns {number} Selected grain start in source frames.
   */
  function findGrain(expected) {
    if (previous === undefined) return expected;
    const reference = channels[0];
    const tail = previous + hop;
    let best = expected;
    let bestScore = 0;
    for (let shift = -search; shift <= search; shift += stride) {
      const candidate = expected + shift;
      if (candidate < 0 || candidate >= input.length) continue;
      let dot = 0;
      let energy = 0;
      for (let i = 0; i < hop; i += stride) {
        const value = reference[candidate + i] ?? 0;
        dot += value * (reference[tail + i] ?? 0);
        energy += value * value;
      }
      if (energy === 0) continue;
      const score = dot / Math.sqrt(energy);
      if (score > bestScore) {
        bestScore = score;
        best = candidate;
      }
    }
    return best;
  }

  /**
   * * Return consecutive output frames as an AudioBuffer. The unfinished grain
   * remains in the closure so chunk boundaries do not change the crossfade.
   * @param {number} firstFrame First output frame in this segment.
   * @param {number} frameCount Number of consecutive frames to produce.
   * @returns {object} Guide buffer containing the rendered recording.
   */
  function render(firstFrame, frameCount) {
    const buffer = context.createBuffer(channels.length, frameCount, rate);
    let written = 0;
    const output = Array.from({ length: channels.length },
      /** Read the writable samples for one output channel. */ (_, i) => buffer.getChannelData(i));
    while (written < frameCount) {
      if (!remaining) {
        if (grain !== undefined) previous = grain;
        const expected = first + Math.round((firstFrame + written) * speed);
        grain = findGrain(expected);
        remaining = hop;
      }
      const start = hop - remaining;
      const count = Math.min(frameCount - written, remaining);
      for (const [i, samples] of channels.entries()) {
        for (let j = 0; j < count; j++) {
          const offset = start + j;
          const next = samples[grain + offset] ?? 0;
          let value = next;
          if (previous !== undefined) {
            const tail = samples[previous + hop + offset] ?? 0;
            const weight = offset / hop;
            value = tail * (1 - weight) + next * weight;
          }
          output[i][written + j] = value;
        }
      }
      remaining -= count;
      written += count;
    }
    return { guide: buffer };
  }

  return render;
}
