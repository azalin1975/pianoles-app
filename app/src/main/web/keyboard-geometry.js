const WHITE_PITCHES = [0, 2, 4, 5, 7, 9, 11];
const WHITE_INDEX = [0, 1, 1, 2, 2, 3, 4, 4, 5, 5, 6, 6];
const MINIMUM_WHITE_KEYS = 10;
const MAXIMUM_WHITE_KEY_WIDTH = 32;
const MAXIMUM_FOCUSED_WHITE_KEY_WIDTH = 56;
const SOLO_CONTEXT_KEYS = 2;
const SOLO_OUTER_CONTEXT_KEYS = 1;
const MINIMUM_SPLIT_SOLO_WIDTH = 560;
export const PIANO_LOW = 21; // A0
export const PIANO_HIGH = 108; // C8
const PIANO_WHITE_KEYS = 52;
const MAXIMUM_KEYBOARD_WIDTH = PIANO_WHITE_KEYS * MAXIMUM_WHITE_KEY_WIDTH;
const BLACK_KEY_OFFSETS = [1, 3, 6, 8, 10];

/**
 * Frame the practice pitches with white keys at both edges so every required
 * black key has its normal position between two visible white keys.
 * @param {number} lowest Lowest required MIDI pitch.
 * @param {number} highest Highest required MIDI pitch.
 * @returns {{low: number, high: number}} Inclusive bounds of the focused keyboard.
 */
export function focusedKeyboardRange(lowest, highest) {
  let low = lowest;
  let high = highest;
  if (BLACK_KEY_OFFSETS.includes(low % 12)) low--;
  if (BLACK_KEY_OFFSETS.includes(high % 12)) high++;
  return { low, high };
}

/**
 * Convert a white key's zero-based index from MIDI C−1 to its MIDI pitch.
 * @param {number} index White key index.
 * @returns {number} MIDI pitch of that white key.
 */
function whiteKeyPitch(index) {
  return Math.floor(index / 7) * 12 + WHITE_PITCHES[index % 7];
}

/**
 * Count white keys below a MIDI pitch.
 * @param {number} midi MIDI pitch.
 * @returns {number} Zero-based index of the pitch among white keys.
 */
function whiteKeyIndex(midi) {
  return Math.floor(midi / 12) * 7 + WHITE_INDEX[midi % 12];
}

/**
 * Choose between prepared ranges, preserving the current hit targets during a touch.
 * @param {object} options Lesson ranges, canvas width in CSS pixels, display mode and active touch state.
 * @returns {{low: number, high: number}} Inclusive MIDI bounds of the visible keyboard.
 */
export function selectKeyboardRange({ lesson, width, preview, focused, previousRange, hasPressedKeys }) {
  if (hasPressedKeys && previousRange) return previousRange;
  const narrowRange = focused && !preview;
  const range = narrowRange ? lesson.focusedKeyboardRange : lesson.fullKeyboardRange;
  const soloRight = lesson.soloClef === "treble";
  const soloLeft = lesson.soloClef === "bass";
  const solo = soloRight || soloLeft;
  const splitSolo = !narrowRange || width >= MINIMUM_SPLIT_SOLO_WIDTH;
  const required = solo ? lesson.focusedKeyboardRange : range;
  const first = whiteKeyIndex(required.low);
  const requiredCount = whiteKeyIndex(required.high) - first + 1;
  const baseCount = whiteKeyIndex(range.high) - whiteKeyIndex(range.low) + 1;
  const minimum = narrowRange ? Math.ceil(width / MAXIMUM_FOCUSED_WHITE_KEY_WIDTH)
    : Math.max(MINIMUM_WHITE_KEYS, Math.ceil(width / MAXIMUM_WHITE_KEY_WIDTH));
  let contextCount = requiredCount;
  if (solo) contextCount = splitSolo ? requiredCount * 2 : requiredCount + SOLO_CONTEXT_KEYS;
  const lower = whiteKeyIndex(Math.min(PIANO_LOW, range.low));
  const upper = whiteKeyIndex(Math.max(PIANO_HIGH, range.high));
  // Outside A0–C8, 52 white keys can span 89 pitches. Reserve one fewer
  // for padding, while always retaining the complete score range.
  const limit = range.low < PIANO_LOW || range.high > PIANO_HIGH ? PIANO_WHITE_KEYS - 1 : PIANO_WHITE_KEYS;
  const count = Math.max(baseCount, Math.min(limit, Math.max(minimum, contextCount)));
  const extra = count - requiredCount;
  if (!solo && extra <= 0) return range;

  // Keep the entire required range. Solo exercises put most spare keys below
  // a right-hand part or above a left-hand part, while other scores center it.
  let before = Math.floor(extra / 2);
  if (soloRight) before = extra - Math.floor(extra / 4);
  if (soloLeft) before = Math.floor(extra / 4);
  // On wide screens and in the full layout, keep the solo entirely on its
  // own half. Compact focus keeps fewer context keys so touches stay usable.
  // In wide focus, leave one context key at the outside when it fits.
  // Put the rest toward the center so the exercise starts away from it.
  if (narrowRange && splitSolo && soloRight) before = extra - SOLO_OUTER_CONTEXT_KEYS;
  if (narrowRange && splitSolo && soloLeft) before = SOLO_OUTER_CONTEXT_KEYS;
  if (splitSolo && soloRight) before = Math.max(before, Math.ceil(count / 2));
  if (splitSolo && soloLeft) before = Math.min(before, Math.floor(count / 2) - requiredCount);
  // A wide solo can occupy more than half the piano. Never hide its outer notes.
  before = Math.max(0, Math.min(before, extra));
  const start = Math.max(lower, Math.min(first - before, upper - count + 1));
  return { low: whiteKeyPitch(start), high: whiteKeyPitch(start + count - 1) };
}

/**
 * Build shared key rectangles for drawing and hit testing in CSS pixels.
 * @param {{low: number, high: number}} range Visible MIDI range.
 * @param {number} width Canvas width in CSS pixels.
 * @param {number} height Canvas height in CSS pixels.
 * @param {boolean} compact Reserve more vertical space for notation on short screens.
 * @returns {object} Key rectangles by MIDI pitch and the top edge of the keyboard.
 */
export function buildKeyboardLayout({ low, high }, width, height, compact = false) {
  const whiteKeys = whiteKeyIndex(high) - whiteKeyIndex(low) + 1;
  const keyboardWidth = Math.min(width, MAXIMUM_KEYBOARD_WIDTH);
  const offset = (width - keyboardWidth) / 2;
  const keyWidth = keyboardWidth / whiteKeys;
  const keyHeight = compact ? Math.min(52, Math.round(height * 0.25)) : Math.min(91, Math.round(height * 0.39));
  const boundary = height - keyHeight;
  const keys = new Map();
  let whiteIndex = 0;
  for (let midi = low; midi <= high; midi++) {
    const black = BLACK_KEY_OFFSETS.includes(midi % 12);
    const size = keyWidth * (black ? 0.62 : 1);
    const keyLength = black ? Math.round(keyHeight * 0.61) : keyHeight;
    keys.set(midi, { x: offset + whiteIndex * keyWidth - (black ? size / 2 : 0), size, height: keyLength, black });
    if (!black) whiteIndex++;
  }
  return { keys, boundary };
}

/**
 * Find the key at a position relative to the keyboard's top-left corner.
 * Black keys take priority where their rectangles overlap white keys.
 * @param {Map} keys Key rectangles indexed by MIDI pitch.
 * @param {number} x Horizontal position in CSS pixels.
 * @param {number} y Vertical position in CSS pixels.
 * @returns {number|undefined} MIDI pitch under the pointer, if any.
 */
export function hitTestKeyboard(keys, x, y) {
  if (y < 0) return;
  for (const black of [true, false]) {
    for (const [midi, key] of keys) {
      if (key.black === black && x >= key.x && x < key.x + key.size && y < key.height) return midi;
    }
  }
}
