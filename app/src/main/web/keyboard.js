import { drawFingerBadge, visibleFinger } from "./fingering.js";
import { drawSheetMusic } from "./sheet-music.js";
import { noteName } from "./audio.js";
import { firstNoteAtOrAfter } from "./score-arrangement.js";
import { targetPitches } from "./score-library.js";

import { buildKeyboardLayout, hitTestKeyboard, selectKeyboardRange } from "./keyboard-geometry.js";

const noteBevelWidth = 3;
const noteStripeSpacing = 84;
const noteStripeWidth = 30;
const noteStripeSlope = 1;
const ROLL_HIT_LINE_COLOR = "#594e72";

/**
 * Create the piano canvas renderer and retain the latest visible range and layout.
 * The controller supplies the live lesson frame and active touches.
 * @param {object} options Canvas, rendering preferences and live lesson data readers.
 * @returns {object} Drawing, hit-testing and range-reset operations.
 */
export function createKeyboardView({ roll, lead, noteLabels, noteHighlight, keyboardFocus, getFrame, readPresses, readHoveredKey, hasPressedKeys, backingVolume }) {
  const canvas = roll.getContext("2d");
  const theme = getComputedStyle(document.documentElement);
  const keyboardAccent = theme.getPropertyValue("--accent").trim();
  const leftHandNoteColor = theme.getPropertyValue("--left-hand-note").trim();
  let keyboardLayout;
  let keyboardRange;

  /**
   * * Trace a rectangle in canvas pixels, clamping its radius to fit narrow keys
   * and short notes. Leave the upper corners square for connected piano keys.
   * @param {number} x Horizontal origin in pixels.
   * @param {number} y Vertical origin in pixels.
   * @param {number} width Shape width in pixels.
   * @param {number} height Shape height in pixels.
   * @param {number} radius Requested corner radius in pixels.
   * @param {boolean} roundTop Whether to round the top corners as well.
   */
  function traceRoundedShape(x, y, width, height, radius, roundTop) {
    const corner = Math.min(radius, width / 2, height / 2);
    const right = x + width;
    const bottom = y + height;
    let topCorner = 0;
    if (roundTop) topCorner = corner;

    canvas.beginPath();
    canvas.moveTo(x + topCorner, y);
    canvas.arcTo(right, y, right, bottom, topCorner);
    canvas.arcTo(right, bottom, x, bottom, corner);
    canvas.arcTo(x, bottom, x, y, corner);
    canvas.arcTo(x, y, right, y, topCorner);
    canvas.closePath();
  }

  /**
   * Draw note bars without changing the appearance of the keys below them.
   * @param {object[]} notes Events ordered by onset in score seconds.
   * @param {Map} keys Visible keyboard geometry by MIDI pitch.
   * @param {number} boundary Hit line in canvas pixels.
   * @param {number} [backingOpacity=0] Opacity for accompaniment bars.
   * @param {Map} [active] On-time attacks still held, indexed by pitch.
   */
  function drawNoteTrack(notes, keys, boundary, backingOpacity = 0, active) {
    const { lesson, position } = getFrame();
    if (!notes?.length) return;
    const pixelsPerSecond = boundary / lead;
    const first = firstNoteAtOrAfter(notes, position - lesson.longestNote);
    for (let cursor = first; cursor < notes.length; cursor++) {
      const note = notes[cursor];
      if (note.time > position + lead) break;
      const key = keys.get(note.midi);
      if (!key) continue;
      const bottom = boundary - (note.time - position) * pixelsPerSecond;
      const noteTop = bottom - note.duration * pixelsPerSecond;
      const top = Math.max(0, noteTop);
      const height = Math.min(boundary, bottom) - top;
      if (height <= 0) continue;
      const gold = active && note.time <= position && Math.abs(active.get(note.midi) - note.time) <= 0.030001;
      drawNoteGlass(note.hand, key, noteTop, bottom, top, height, backingOpacity, gold);
      if (noteLabels.checked && note.hand && height >= 9) {
        drawPitchLabel(note.midi, key, top + height - Math.min(height / 2, 9),
          !gold && note.hand === "left" ? "#ffffff" : "#180e29", 10);
      }
    }
  }

  /**
   * Draw glass with a vertical tint and light bevels on the right and bottom.
   * The gradient follows the note's full height. The bottom bevel appears
   * only when the note's actual bottom edge is visible on the roll.
   * @param {string} hand Practice hand, or no hand for accompaniment.
   * @param {object} key Piano lane geometry.
   * @param {number} noteTop Unclipped top of the note.
   * @param {number} noteBottom Unclipped bottom of the note.
   * @param {number} top Visible top of the note.
   * @param {number} height Visible height of the note.
   * @param {number} backingOpacity Accompaniment opacity.
   * @param {boolean} gold Whether this note is being played on time.
   */
  function drawNoteGlass(hand, key, noteTop, noteBottom, top, height, backingOpacity, gold) {
    const left = key.x + 1;
    const width = Math.max(1, key.size - 2);
    const bevel = Math.min(noteBevelWidth, width / 3);
    const bottom = top + height;
    const gradient = canvas.createLinearGradient(left, noteTop, left, noteBottom);

    if (gold) {
      gradient.addColorStop(0, "#fff3a1");
      gradient.addColorStop(1, "#ffb31a");
    } else if (hand === "left") {
      gradient.addColorStop(0, "#d57a95");
      gradient.addColorStop(1, leftHandNoteColor);
    } else if (hand === "right") {
      gradient.addColorStop(0, "#c4abf2");
      gradient.addColorStop(1, "#8461bd");
    } else {
      gradient.addColorStop(0, "#7957a4");
      gradient.addColorStop(1, "#4a2c71");
    }

    traceRoundedShape(left, top, width, height, 4, true);
    canvas.save();
    canvas.globalAlpha = hand ? 1 : backingOpacity;
    canvas.fillStyle = gradient;
    canvas.fill();
    canvas.clip();
    drawNoteStripes(left, top, width, height, noteBottom);
    const horizontalBevel = Math.min(noteBevelWidth, height / 2);
    canvas.fillStyle = "#f2e8ff88";
    canvas.fillRect(left + width - bevel, top, bevel, height);
    if (noteBottom <= bottom + 0.01) {
      canvas.fillRect(left, bottom - horizontalBevel, width - bevel, horizontalBevel);
    }
    canvas.restore();
  }

  /**
   * Draw a low-contrast diagonal pattern inside the clipped note.
   * Anchor it to the written note edge so it moves with the gradient.
   * @param {number} left Visible left edge in canvas pixels.
   * @param {number} top Visible top in canvas pixels.
   * @param {number} width Visible width.
   * @param {number} height Visible height.
   * @param {number} origin Unclipped bottom edge that phases the pattern.
   */
  function drawNoteStripes(left, top, width, height, origin) {
    if (width < 3 || height < 4) return;
    const first = top + (origin - top) % noteStripeSpacing - noteStripeSpacing;
    const rise = width * noteStripeSlope;
    const overhang = noteStripeWidth * noteStripeSlope;
    canvas.beginPath();
    for (let y = first; y <= top + height + rise + noteStripeWidth; y += noteStripeSpacing) {
      canvas.moveTo(left - noteStripeWidth, y + overhang);
      canvas.lineTo(left + width + noteStripeWidth, y - rise - overhang);
    }
    canvas.strokeStyle = "#25143e36";
    canvas.lineWidth = noteStripeWidth;
    canvas.stroke();
  }

  /**
   * Draw a centered note name, reducing its font to fit the key width.
   * The position and font size are measured in canvas pixels.
   * @param {number} midi MIDI pitch whose name is shown.
   * @param {object} key Key geometry including its horizontal position and width.
   * @param {number} y Vertical label position in canvas pixels.
   * @param {string} color Canvas fill color for the text.
   * @param {number} maximumSize Upper font-size limit in pixels.
   */
  function drawPitchLabel(midi, key, y, color, maximumSize) {
    const fontSize = Math.max(7, Math.min(maximumSize, key.size * 0.8));
    canvas.fillStyle = color;
    canvas.font = "700 " + fontSize + "px system-ui";
    canvas.textAlign = "center";
    canvas.textBaseline = "middle";
    canvas.fillText(noteName(midi), key.x + key.size / 2, y, Math.max(1, key.size - 3));
  }

  /**
   * Render the current piano roll and keyboard and publish their hit-test geometry.
   * Logical canvas coordinates remain independent of the device pixel ratio.
   */
  function draw() {
    const { lesson, index, preview, sheet, sheetHints, keyboardVisible, position, practicing, heldOnsets,
      practiceStarted, fingeringMode, readingCheck, hideKeyLabels, practiceLeadStart } = getFrame();
    const { clientWidth: width, clientHeight: height } = roll;
    if (!width || !height) return;
    const scale = window.devicePixelRatio || 1;
    const pixelWidth = Math.round(width * scale);
    const pixelHeight = Math.round(height * scale);
    if (roll.width !== pixelWidth || roll.height !== pixelHeight) {
      roll.width = pixelWidth;
      roll.height = pixelHeight;
    }
    canvas.setTransform(scale, 0, 0, scale, 0, 0);
    canvas.fillStyle = "#131622";
    canvas.fillRect(0, 0, width, height);
    const target = preview ? null : lesson.notes[index];
    keyboardRange = selectKeyboardRange({
      lesson, width, preview,
      focused: keyboardFocus.checked,
      previousRange: keyboardRange,
      hasPressedKeys: hasPressedKeys()
    });

    const compactKeys = sheet && window.innerHeight <= 420 && window.innerWidth > window.innerHeight;
    const { keys, boundary } = buildKeyboardLayout(keyboardRange, width, height, compactKeys);
    keyboardLayout = keyboardVisible ? { keys, boundary } : undefined;
    const active = practicing && noteHighlight.checked ? heldOnsets : null;
    if (sheet) {
      const showCursor = preview || practicing;
      drawSheetMusic(canvas, lesson.sheetMusic, width, keyboardVisible ? boundary : height,
        position, sheetHints, active, preview && noteHighlight.checked, showCursor, practiceLeadStart,
        fingeringMode, lesson.practiceNotes, lesson.full);
    }
    if (!keyboardVisible) return;
    const touched = new Set(Array.from(readPresses(), /** Read each held pitch. */ press => press.midi));
    const hovered = readHoveredKey();

    const fingers = [];
    if (!sheet && target && fingeringMode !== "off") {
      if (target.finger) fingers.push([target.midi, target.finger, target.hand === "left"]);
      if (target.left) fingers.push([target.left, target.leftFinger, true]);
      if (target.right) fingers.push([target.right, target.rightFinger, false]);
    }
    const nextPitches = new Set(practiceStarted && target ? targetPitches(target) : []);

    if (!sheet) {
      for (const [midi, key] of keys) {
        if (key.black) continue;
        if (midi % 12 === 0) {
          canvas.fillStyle = "#1c2030";
          canvas.fillRect(key.x, 0, key.size, boundary);
        }
        canvas.fillStyle = midi % 12 === 0 ? "#46405d" : "#262a3b";
        canvas.fillRect(key.x, 0, 1, boundary);
      }
      canvas.fillStyle = "#2b2e42";
      for (let line = 1; line < 4; line++) {
        canvas.fillRect(0, Math.round(boundary * line / 4), width, 1);
      }
      const backingOpacity = 0.5 * backingVolume();
      if (backingOpacity > 0) drawNoteTrack(lesson.backingNotes, keys, boundary, backingOpacity);
      drawNoteTrack(preview ? (lesson.previewGuideNotes ?? lesson.practiceNotes) : lesson.practiceNotes,
        keys, boundary, 0, active);
    }
    canvas.fillStyle = keyboardAccent;
    if (!sheet && !preview) canvas.fillStyle = ROLL_HIT_LINE_COLOR;
    canvas.fillRect(0, boundary - 2, width, 2);
    for (const black of [false, true]) {
      for (const [midi, key] of keys) {
        if (key.black !== black) continue;
        const pressed = touched.has(midi);
        const heightOfKey = key.height;
        const keyX = key.x + 0.5;
        const keyWidth = Math.max(1, key.size - 1);
        traceRoundedShape(keyX, boundary, keyWidth, heightOfKey, 3, false);
        canvas.fillStyle = black ? "#222537" : "#f3f1fa";
        if (pressed) canvas.fillStyle = keyboardAccent;
        else if (hovered === midi) canvas.fillStyle = black ? "#33374d" : "#dedbe9";
        canvas.fill();

        canvas.save();
        canvas.clip();
        canvas.fillStyle = black ? "#ffffff22" : "#26234526";
        canvas.fillRect(keyX, boundary + heightOfKey - 3, keyWidth, 3);
        canvas.restore();
        if (!hideKeyLabels && noteLabels.checked && (readingCheck || pressed || nextPitches.has(midi) || (!black && midi % 12 === 0))) {
          const labelColor = black && !pressed ? "#f4f2fa" : "#332348";
          drawPitchLabel(midi, key, boundary + heightOfKey - 9, labelColor, 11);
        }
      }
    }
    // Stagger the badges so adjacent white and black keys can be marked together.
    // Leave the final approach to the hit line clear in both rows.
    for (const [midi, marker, leftHand] of fingers) {
      const finger = visibleFinger(marker, fingeringMode);
      const key = keys.get(midi);
      if (!key || !finger) continue;
      const radius = Math.min(11, key.size * 0.42);
      const centerY = boundary - (key.black ? 50 : 25);
      if (centerY - radius < 0) continue;
      drawFingerBadge(canvas, finger, key.x + key.size / 2, centerY, radius, leftHand);
    }
  }

  /**
   * Translate viewport coordinates and hit-test the latest drawn layout.
   * @param {{clientX: number, clientY: number}} event Pointer or touch position.
   * @returns {number|undefined} MIDI pitch under the contact, if any.
   */
  function keyboardNoteAt(event) {
    if (!keyboardLayout) return undefined;
    const rect = roll.getBoundingClientRect();
    const { keys, boundary } = keyboardLayout;
    return hitTestKeyboard(keys, event.clientX - rect.left, event.clientY - rect.top - boundary);
  }

  /** Clear the viewport before drawing a reset lesson. */
  function resetRange() {
    keyboardRange = null;
    keyboardLayout = null;
  }

  return { draw, keyboardNoteAt, resetRange };
}
