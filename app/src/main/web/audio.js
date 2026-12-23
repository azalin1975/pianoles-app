const NOTE_NAMES = ["C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"];
/**
 * Format a MIDI pitch as a chromatic note name with its octave.
 */
export const noteName = midi => NOTE_NAMES[midi % 12] + (Math.floor(midi / 12) - 1);
/**
 * Convert an equal-tempered MIDI pitch to hertz with A4 tuned to 440 Hz.
 */
export const toFrequency = midi => 440 * 2 ** ((midi - 69) / 12);

/**
 * Start a simple piano voice for a touched screen key.
 * @param {AudioContext} context Audio clock and output destination.
 * @param {number} midi MIDI pitch to synthesize.
 * @param {AudioNode} destination Volume bus for the screen piano.
 * @returns {Function} Releases the voice with a short decay.
 */
export function playKeyboardNote(context, midi, destination) {
  const start = context.currentTime;
  const oscillator = context.createOscillator();
  const volume = context.createGain();
  oscillator.frequency.value = toFrequency(midi);
  oscillator.setPeriodicWave(context.createPeriodicWave(
    new Float32Array(4), new Float32Array([0, 1, 0.25, 0.1])
  ));
  volume.gain.setValueAtTime(0, start);
  volume.gain.linearRampToValueAtTime(0.16, start + 0.009);
  volume.gain.setTargetAtTime(0.021, start + 0.012, 0.55);
  oscillator.connect(volume);
  volume.connect(destination);
  oscillator.start(start);

  return /** Fade out this voice and release its oscillator. */ () => {
    const release = Math.max(context.currentTime, start + 0.024);
    volume.gain.setTargetAtTime(0, release, 0.032);
    oscillator.stop(release + 0.16);
  };
}
