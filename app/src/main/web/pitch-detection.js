import { toFrequency } from "./audio.js";

/**
 * Create a monophonic pitch detector using a normalized lag-difference curve.
 * Downsample towards 11 kHz to bound the cost of the lag search. The first
 * suitable trough estimates the fundamental and interpolation refines it.
 * @param {number} sampleRate PCM input rate in hertz.
 * @returns {object} Frame size in samples and a detector callback.
 */
export function createPitchDetector(sampleRate) {
  const step = Math.max(1, Math.round(sampleRate / 11025));
  const rate = sampleRate / step;
  const minLag = Math.floor(rate / 2200);
  const maxLag = Math.ceil(rate / 55);
  const windowSize = Math.round(rate * 0.022);
  const samples = new Float32Array(windowSize + maxLag);
  const difference = new Float32Array(maxLag + 1);
  const size = samples.length * step;

  /** Estimate MIDI pitch and RMS from a complete PCM analysis frame at the given offset. */
  function detect(input, offset = 0) {
    let power = 0;
    let mean = 0;
    for (let index = 0; index < samples.length; index++) {
      let sum = 0;
      for (let part = 0; part < step; part++) sum += input[offset + index * step + part];
      samples[index] = sum / step;
      mean += samples[index];
      power += samples[index] ** 2;
    }
    mean /= samples.length;
    const rms = Math.sqrt(Math.max(0, power / samples.length - mean ** 2));
    if (rms < 0.003) return { midi: null, rms };

    let total = 0;
    let candidate = 0;
    for (let lag = 1; lag <= maxLag; lag++) {
      let sum = 0;
      for (let index = 0; index < windowSize; index++) {
        const delta = samples[index] - samples[index + lag];
        sum += delta * delta;
      }
      total += sum;
      difference[lag] = total ? sum * lag / total : 1;
      if (lag > minLag && difference[lag - 1] < 0.18 && difference[lag] >= difference[lag - 1]) {
        candidate = lag - 1;
        break;
      }
    }
    if (!candidate) return { midi: null, rms };
    const left = difference[candidate - 1];
    const center = difference[candidate];
    const right = difference[candidate + 1];
    const adjustment = (left - right) / (2 * (left - 2 * center + right));
    const frequency = rate / (candidate + (Number.isFinite(adjustment) ? adjustment : 0));
    const pitch = 69 + 12 * Math.log2(frequency / 440);
    const midi = Math.round(pitch);
    return { midi: midi >= 33 && midi <= 96 && Math.abs(pitch - midi) < 0.42 ? midi : null, rms };
  }

  return { size, detect };
}

/**
 * Build a two-pitch detector for an expected left and right note.
 * A Hann window and a Goertzel recurrence estimate target and neighbor energy.
 * @param {number} sampleRate PCM input rate in hertz.
 */
export function createPairDetector(sampleRate) {
  const size = Math.round(sampleRate * 0.085);
  const window = Float32Array.from({ length: size }, /** Compute one Hann window weight by sample index. */ (_, index) =>
    0.5 - 0.5 * Math.cos(2 * Math.PI * index / (size - 1)));
  const samples = new Float32Array(size);
  const coefficients = Array.from({ length: 128 }, /** Calculate a Goertzel coefficient for one MIDI pitch. */ (_, midi) =>
    2 * Math.cos(2 * Math.PI * toFrequency(midi) / sampleRate));

  /** Estimate the windowed spectral power around one MIDI pitch. */
  function powerAt(midi) {
    const coefficient = coefficients[midi];
    let previous = 0;
    let beforePrevious = 0;
    for (const sample of samples) {
      const value = sample + coefficient * previous - beforePrevious;
      beforePrevious = previous;
      previous = value;
    }
    return Math.max(0, previous ** 2 + beforePrevious ** 2 - coefficient * previous * beforePrevious);
  }

  /** Measure the pair in the newest PCM samples and return detected pitches with RMS. */
  function detect(input, left, right) {
    let energy = 0;
    const offset = input.length - size;
    for (let index = 0; index < size; index++) {
      samples[index] = input[offset + index] * window[index];
      energy += samples[index] ** 2;
    }
    const rms = Math.sqrt(energy / size);
    if (rms < 0.0018) return { pitches: [], rms };
    const pitches = [left, right].filter(/** Retain a candidate pitch when its power clears the noise and neighbor checks. */ midi => {
      const power = powerAt(midi);
      return power > (0.0022 * size) ** 2 && power > energy * size * 0.006 &&
        power > 1.07 * Math.max(powerAt(midi - 1), powerAt(midi + 1));
    });
    return { pitches, rms };
  }

  return { size, detect };
}

/**
 * Build a detector for a set of simultaneous expected pitches.
 * A longer input window improves low-note separation. Adjacent low candidates
 * use a joint fit where the standard frequency peak test is ambiguous.
 * @param {number} sampleRate PCM input rate in hertz.
 */
export function createChordDetector(sampleRate) {
  const step = Math.max(1, Math.round(sampleRate / 12000));
  const rate = sampleRate / step;
  const count = Math.round(rate * 0.19);
  const size = count * step;
  const samples = new Float32Array(count);
  const window = Float32Array.from({ length: count }, /** Compute one Hann weight for the chord analysis window. */ (_, index) =>
    0.5 - 0.5 * Math.cos(2 * Math.PI * index / (count - 1)));
  const coefficients = Array.from({ length: 130 },
    /** Calculate a coefficient for one pitch in the downsampled chord window. */ (_, midi) =>
    2 * Math.cos(2 * Math.PI * toFrequency(midi) / rate));

  /** Return detected levels by expected MIDI pitch from the newest complete PCM frame. */
  function detect(input, expected) {
    const offset = input.length - size;
    let energy = 0;
    for (let index = 0; index < count; index++) {
      let sum = 0;
      for (let part = 0; part < step; part++) sum += input[offset + index * step + part];
      const sample = sum / step * window[index];
      samples[index] = sample;
      energy += sample ** 2;
    }
    const levels = new Map();
    if (energy < count * 0.0018 ** 2) return levels;

    // Adjacent low pitches can share one spectral peak in a 190 ms window.
    // Fit their sine/cosine components jointly so each pitch is measured
    // after accounting for leakage from the other expected pitches.
    const closePitches = new Set();
    for (const midi of expected) {
      if (toFrequency(midi + 1) - toFrequency(midi) >= 12) continue;
      for (const neighbor of expected) {
        if (neighbor !== midi && Math.abs(toFrequency(neighbor) - toFrequency(midi)) < 14) {
          closePitches.add(midi);
          closePitches.add(neighbor);
        }
      }
    }
    const fittedLevels = fitClosePitches(samples, window, rate, closePitches);

    const powers = new Map();
    /** Reuse spectral power calculations for overlapping target and harmonic comparisons. */
    function powerAt(midi) {
      if (powers.has(midi)) return powers.get(midi);
      let previous = 0;
      let beforePrevious = 0;
      const coefficient = coefficients[midi];
      for (const sample of samples) {
        const value = sample + coefficient * previous - beforePrevious;
        beforePrevious = previous;
        previous = value;
      }
      const power = Math.max(0, previous ** 2 + beforePrevious ** 2 - coefficient * previous * beforePrevious);
      powers.set(midi, power);
      return power;
    }

    for (const midi of expected) {
      if (closePitches.has(midi)) {
        const level = fittedLevels.get(midi);
        if (level >= Math.max(0.0016, Math.sqrt(energy / count) * 0.05)) levels.set(midi, level);
        continue;
      }
      const power = powerAt(midi);
      if (power < Math.max((0.0016 * count) ** 2, energy * count * 0.0025) ||
          power < 1.025 * Math.max(powerAt(midi - 1), powerAt(midi + 1))) continue;
      let harmonic = false;
      for (const interval of [12, 19, 24]) {
        const lower = midi - interval;
        if (lower < 21) continue;
        const fundamental = powerAt(lower);
        if (fundamental > power * (interval === 12 ? 2.2 : 4.4) &&
            fundamental > 1.025 * Math.max(powerAt(lower - 1), powerAt(lower + 1))) {
          harmonic = true;
          break;
        }
      }
      if (!harmonic) levels.set(midi, Math.sqrt(power) / count);
    }
    return levels;
  }

  return { size, detect };
}

/**
 * Estimate amplitudes for overlapping pitches using a joint least-squares fit.
 * The input is Hann-windowed PCM. Each candidate contributes a windowed sine
 * and cosine, allowing arbitrary phase. Coordinate descent subtracts each
 * fitted component from the residual before fitting the next one. A fixed
 * sweep budget bounds the work per microphone frame.
 */
function fitClosePitches(samples, window, rate, pitches) {
  const levels = new Map();
  if (!pitches.size) return levels;

  const components = [];
  // At these low frequencies, every fourth sample is sufficient for the fit.
  const step = 4;
  const size = Math.ceil(samples.length / step);
  for (const midi of pitches) {
    const phaseStep = 2 * Math.PI * toFrequency(midi) * step / rate;
    const sine = new Float32Array(size);
    const cosine = new Float32Array(size);
    let sineEnergy = 0;
    let cosineEnergy = 0;
    for (let i = 0; i < size; i++) {
      sine[i] = Math.sin(phaseStep * i) * window[i * step];
      cosine[i] = Math.cos(phaseStep * i) * window[i * step];
      sineEnergy += sine[i] ** 2;
      cosineEnergy += cosine[i] ** 2;
    }
    components.push({ midi, sine, cosine, sineEnergy, cosineEnergy, a: 0, b: 0 });
  }

  const residual = Float32Array.from({ length: size },
    /** Copy the downsampled signal into the residual used for the pitch fit. */ (_, i) => samples[i * step]);
  for (let sweep = 0; sweep < 10; sweep++) {
    for (const component of components) {
      let sineDot = 0;
      let cosineDot = 0;
      for (let i = 0; i < size; i++) {
        sineDot += residual[i] * component.sine[i];
        cosineDot += residual[i] * component.cosine[i];
      }
      const deltaA = sineDot / component.sineEnergy;
      const deltaB = cosineDot / component.cosineEnergy;
      for (let i = 0; i < size; i++) {
        residual[i] -= deltaA * component.sine[i] + deltaB * component.cosine[i];
      }
      component.a += deltaA;
      component.b += deltaB;
    }
  }
  for (const { midi, a, b } of components) levels.set(midi, Math.hypot(a, b) / 4);
  return levels;
}
