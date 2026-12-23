import { firstNoteAtOrAfter } from "./score-arrangement.js";
import { visibleFinger } from "./fingering.js";
import { text } from "./translations.js";
import { noteName } from "./audio.js";
import { savePreferences } from "./preferences.js";

const PAPER = "#f5f1e8";
const INK = "#282438";
const CURSOR = "#8b4cc2bf";
const timedGlowWindow = 35;
const TREBLE_SHARPS = [8, 5, 9, 6, 3, 7, 4];
const BASS_SHARPS = [6, 3, 7, 4, 1, 5, 2];
const TREBLE_FLATS = [4, 7, 3, 6, 2, 5, 1];
const BASS_FLATS = [2, 5, 1, 4, 0, 3, -1];
const DOTTED = new Set([3, 6, 12, 24, 48]);
const CLEFS = { treble: 0xe050, bass: 0xe062 };

/**
 * Resolve the engraved layout for the exact guided practice arrangement.
 * @param {object} score Bundled score with optional sheet music.
 * @param {object} selection Active hand mode, excerpt and excerpt hand.
 * @returns {object|null} Notation and its measure timing, when available.
 */
export function selectSheetMusic(score, { hands, phrase, phrasePart }) {
  const notation = score.sheetMusic;
  if (!notation) return null;
  let key = "one";
  if (phrase) key = score.practicePhrases.indexOf(phrase) + ":" + phrasePart;
  else if (hands === "2") key = "two";
  else if (hands === "full") key = "full";
  const layout = notation.layouts[key];
  if (!layout) return null;
  const measures = layout.measures.map(
    /** Attach the source signature and clock to each engraved bar. */
    ([number, start, end, symbols, numerator, denominator, keySignature, units, clock, marks]) =>
      ({ number, start, end, symbols, numerator, denominator, keySignature, units, clock, marks }));
  return { measures, staves: layout.staves, origin: phrase?.start ?? 0 };
}

/**
 * Link settings to the optional notation stage. Both views read the same pitch hint switch.
 * @param {object} ui Lesson DOM elements.
 * @param {object} preferences Shared saved preferences.
 * @param {function(): boolean} usesScreenKeys Whether keyboard input is selected.
 * @param {function(): void} onChange Refresh the associated practice cues.
 * @returns {object} Methods to publish availability and read the active display.
 */
export function bindSheetView(ui, preferences, usesScreenKeys, onChange) {
  let available = false;
  let active = false;
  let courseSheet;
  let readingCheck = false;

  /** Update the mode, optional aids and microphone-only keyboard control. */
  function refresh() {
    const showSheet = available && (readingCheck || (courseSheet ?? preferences.sheetMusicPreferred === true));
    if (showSheet && !active) {
      document.fonts?.load("20px Bravura").catch(/** Leave fallback rendering available. */ () => {});
    }
    active = showSheet;
    ui.rollMode.setAttribute("aria-pressed", String(!active));
    ui.sheetMode.setAttribute("aria-pressed", String(active));
    ui.sheetMode.disabled = !available;
    ui.rollMode.disabled = readingCheck;
    ui.sheetKeyboardControl.hidden = !active || usesScreenKeys();
    ui.lesson.classList.toggle("sheet-active", active);
    ui.roll.setAttribute("aria-label", active ? text("sheet_music_and_playback_position") : text("falling_notes_and_piano_keys"));
  }

  /**
   * Reconcile the toggle with the newly selected score or arrangement.
   * @param {object|null} notation Available notation for the selection.
   * @param {boolean} [preferSheet] override the default display for a course exercise
   * @param {boolean} [lockReading=false] require notation and hide pitch cues for sight-reading
   */
  function setNotation(notation, preferSheet, lockReading = false) {
    available = Boolean(notation);
    courseSheet = preferSheet;
    readingCheck = lockReading;
    refresh();
  }

  /** @returns {object} Current sheet visibility, aids, and piano keyboard visibility. */
  function read() {
    return {
      sheet: active,
      sheetHints: ui.noteLabels.checked && !readingCheck,
      keyboardVisible: !active || usesScreenKeys() || ui.sheetKeyboard.checked
    };
  }

  /**
   * Select a view without interrupting the current practice clock.
   * @param {boolean} showSheet Whether notation is requested.
   */
  function setDisplay(showSheet) {
    if (readingCheck || active === showSheet || (showSheet && !available)) return;
    courseSheet = undefined;
    preferences.sheetMusicPreferred = showSheet;
    savePreferences(preferences);
    refresh();
    onChange();
  }

  ui.rollMode.addEventListener("click", /** Select the piano roll. */ () => setDisplay(false));
  ui.sheetMode.addEventListener("click", /** Select sheet music. */ () => setDisplay(true));
  return { setNotation, read, refresh };
}

/**
 * Draw the current system and, when there is room, the next one.
 * @param {CanvasRenderingContext2D} canvas Score surface in logical pixels.
 * @param {object} sheet Notation for the current arrangement.
 * @param {number} width Available width.
 * @param {number} height Available vertical space above the keyboard.
 * @param {number} position Current elapsed score seconds.
 * @param {boolean} hints Whether pitch names should accompany the noteheads.
 * @param {Map|null} active Held onsets by MIDI pitch, or null outside practice.
 * @param {boolean} timed Whether to follow the playback clock instead of the guided target.
 * @param {boolean} showCursor Whether transport has started and its position marker should be visible.
 * @param {number} leadStart Start of the practice lead-in, in score seconds.
 * @param {string} fingeringMode Selected amount of finger assistance.
 * @param {object[]} notes Practice notes ordered by onset in seconds.
 * @param {boolean} [full] Whether performance events lack hand assignments.
 */
export function drawSheetMusic(canvas, sheet, width, height, position, hints, active, timed, showCursor, leadStart, fingeringMode, notes, full = false) {
  const { measures, staves } = sheet;
  const columns = Math.max(1, Math.min(4, Math.floor(width / 220)));
  const perSystem = staves.length === 2 ? 204 : 119;
  const rows = height >= perSystem * 2 ? 2 : 1;
  const rowHeight = height / rows;
  const now = position * 100;
  let current = measures.findIndex(/** Find the bar containing the score position. */ measure => now < measure.end);
  if (current < 0) current = measures.length - 1;
  let section = current;
  while (section > 0 && sameSignature(measures[section - 1], measures[current])) section--;
  let start = section + Math.floor((current - section) / columns) * columns;
  let glowing = null;
  if (timed && position >= 0) glowing = timedNoteAt(sheet, current, now);
  canvas.fillStyle = PAPER;
  canvas.fillRect(0, 0, width, height);
  for (let row = 0; row < rows; row++) {
    if (start >= measures.length) break;
    let count = 1;
    while (count < columns && start + count < measures.length &&
        sameSignature(measures[start], measures[start + count])) count++;
    drawSystem(canvas, sheet, start, count, width, rowHeight, row * rowHeight, now, showCursor ? current : -1, leadStart * 100, hints, glowing, active, fingeringMode, notes, full);
    start += count;
  }
}

/**
 * Compare two bars to decide whether they can share a system signature.
 * @param {object} left First printed bar.
 * @param {object} right Next printed bar.
 * @returns {boolean} Whether the key and meter are identical.
 */
function sameSignature(left, right) {
  return left.numerator === right.numerator && left.denominator === right.denominator
    && left.keySignature === right.keySignature;
}

/**
 * Position the cursor on the written subdivision clock for a single measure.
 * @param {object} measure Measure with an optional nonuniform tempo map.
 * @param {number} now Transport centiseconds.
 * @returns {number} Fractional position, extrapolated before the bar at its opening tempo.
 */
function measureFraction(measure, now) {
  const { start, end, clock, units } = measure;
  if (now < start) {
    const openingDuration = clock.length >= 2 && clock[1] > clock[0]
      ? (clock[1] - clock[0]) * units : end - start;
    return (now - start) / openingDuration;
  }
  if (now >= end) return 1;
  if (!clock.length) return (now - start) / (end - start);
  for (let index = 1; index < clock.length; index++) {
    if (now >= clock[index]) continue;
    const previous = clock[index - 1];
    return (index - 1 + Math.max(0, now - previous) / (clock[index] - previous)) / units;
  }
  return 1;
}

/**
 * Find the latest written attack at the playback cursor. Check neighboring
 * bars as an attack can be rounded onto the next beat in the printed layout.
 * @param {object} sheet Notation and original phrase offset in centiseconds.
 * @param {number} current Index of the cursor's measure.
 * @param {number} now Playback position relative to the selected arrangement.
 * @returns {object|null} Recent attack to highlight, or null between phrases.
 */
function timedNoteAt(sheet, current, now) {
  const scoreTime = now + sheet.origin;
  let latest = -1;
  for (let index = Math.max(0, current - 1); index <= Math.min(sheet.measures.length - 1, current + 1); index++) {
    for (const symbol of sheet.measures[index].symbols) {
      const attack = symbol[7];
      if (attack >= 0 && attack <= scoreTime && attack > latest) latest = attack;
    }
  }
  if (latest < 0 || scoreTime - latest >= timedGlowWindow) return null;
  return { time: latest - sheet.origin, pitches: null };
}

/**
 * Lay out adjacent bars and clip them to one system so ledger lines stay inside it.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {object} sheet Engraved score.
 * @param {number} start First measure index of the system.
 * @param {number} columns Measures per system.
 * @param {number} width System width.
 * @param {number} height System height.
 * @param {number} top System top.
 * @param {number} now Score position in centiseconds.
 * @param {number} current Current measure index, or -1 to omit the cursor.
 * @param {boolean} hints Whether to show pitch names.
 * @param {object|null} preview Current listening cue in centiseconds.
 * @param {Map|null} active Held onsets by MIDI pitch.
 * @param {number} leadStart Start of the practice lead-in, in score centiseconds.
 * @param {string} fingeringMode Selected fingering visibility.
 * @param {object[]} notes Onset-ordered practice notes.
 * @param {boolean} full Whether performance events lack hand assignments.
 */
function drawSystem(canvas, sheet, start, columns, width, height, top, now, current, leadStart, hints, preview, active, fingeringMode, notes, full = false) {
  const { staves, measures } = sheet;
  const signature = measures[start];
  const bounds = staffBounds(measures.slice(start, start + columns), staves.length);
  const staffUnits = bounds.reduce(/** Sum each staff extent. */ (sum, range) => sum + range.high - range.low, 0);
  const unitsHigh = staffUnits + (staves.length - 1) * 4;
  const step = Math.min(5.5, Math.max(1, (height - 12) / unitsHigh));
  let nextTop = top + (height - unitsHigh * step) / 2;
  const bases = [];
  for (const range of bounds) {
    bases.push(nextTop + range.high * step);
    nextTop += (range.high - range.low + 4) * step;
  }
  const margin = 12;
  const lead = step * (10 + Math.abs(signature.keySignature) * 2.6 + String(signature.numerator).length * 2);
  const left = margin + lead;
  const right = width - margin;
  // Reserve the lead-in as a fraction of a measure, using the same opening
  // clock segment as the cursor. This preserves its speed across score time zero.
  const leadMeasures = start === 0 ? Math.max(0, -measureFraction(signature, leadStart)) : 0;
  const measureWidth = (right - left) / (columns + leadMeasures);
  const notationLeft = left + leadMeasures * measureWidth;
  if (measureWidth <= 0) return;

  canvas.save();
  canvas.beginPath();
  canvas.rect(0, top, width, height);
  canvas.clip();
  for (const [staff, clef] of staves.entries()) {
    const baseline = bases[staff];
    drawStaff(canvas, margin, right, baseline, step, clef, signature);
  }
  for (let column = 0; column < columns; column++) {
    const measure = measures[start + column];
    if (!measure) break;
    const { number, symbols, units } = measure;
    const barLeft = notationLeft + column * measureWidth;
    const barRight = barLeft + measureWidth;
    const inset = Math.min(step * 2.5, measureWidth * 0.08);
    const contentWidth = measureWidth - 2 * inset;
    const firstBase = bases[0];
    const lastBase = bases.at(-1);
    line(canvas, barRight, firstBase - step * 8, barRight, lastBase, INK);
    canvas.font = "10px system-ui";
    canvas.fillStyle = "#625b68";
    canvas.textAlign = "left";
    canvas.textBaseline = "alphabetic";
    canvas.fillText(String(number), barLeft + 2, firstBase - step * 11);
    drawMeasureMarks(canvas, measure.marks, barLeft, barRight, firstBase, step, inset);
    for (const [staff, offset, pitch, accidental, duration, midi, tied, attack, displayOffset = offset] of symbols) {
      const x = barLeft + inset + displayOffset / units * contentWidth;
      const y = bases[staff];
      const due = preview && attack >= 0 && Math.abs(attack - sheet.origin - preview.time) <= 3;
      let hand;
      // Full performance events have no authored hand assignment.
      if (!full && staves.length === 2) hand = staff === 0 ? "right" : "left";
      let note;
      if (attack >= 0 && midi >= 0 && notes?.length && (active?.has(midi) || fingeringMode !== "off")) {
        note = sheetPracticeNote(notes, (attack - sheet.origin) / 100, midi, hand);
      }
      const gold = note && now >= note.time * 100 && now < (note.time + note.duration) * 100
        && Math.abs(active?.get(midi) - note.time) <= 0.030001;
      drawSymbol(canvas, x, y, step, pitch, accidental, duration, midi, tied,
        Math.min(barRight, x + duration / units * contentWidth), hints, due, gold);
      if (midi >= 0 && measure.marks?.staccato) {
        glyph(canvas, 0xe4a2, x, y - (pitch + 2.7) * step, step);
      }
      if (note && fingeringMode !== "off") {
        const finger = visibleFinger(note.finger, fingeringMode);
        if (finger) {
          canvas.fillStyle = note.hand === "left" ? "#8f3157" : "#51307d";
          canvas.textAlign = "center";
          canvas.textBaseline = "alphabetic";
          canvas.font = `bold ${Math.max(7, step * 1.8)}px system-ui`;
          const offset = pitch < 4 || hints ? -2.4 : 3.2;
          canvas.fillText(String(finger), x + step, y + (offset - pitch) * step);
        }
      }
    }
    if (start + column === current) {
      const fraction = measureFraction(measure, now);
      const x = barLeft + inset + fraction * contentWidth - step;
      line(canvas, x, firstBase - step * 10, x, lastBase + step * 3, CURSOR, 4);
    }
  }
  canvas.restore();
}

/**
 * Match a written attack to its practice finger, allowing the notation projection's
 * three-centisecond quantization tolerance. Sustained continuation symbols are skipped.
 * @param {object[]} notes Onset-ordered practice track.
 * @param {number} time Local attack time in seconds.
 * @param {number} midi Written pitch.
 * @param {string|undefined} hand Restrict the match in two-staff notation.
 * @returns {object|undefined} Matching practice note with its hand and finger marker.
 */
function sheetPracticeNote(notes, time, midi, hand) {
  let nearest;
  let distance = 0.030001;
  for (let index = firstNoteAtOrAfter(notes, time - distance); index < notes.length; index++) {
    const note = notes[index];
    if (note.time > time + 0.030001) break;
    const error = Math.abs(note.time - time);
    if (note.midi !== midi || (hand && note.hand !== hand) || error >= distance) continue;
    nearest = note;
    distance = error;
  }
  return nearest;
}

/**
 * Account for ledger lines outside the five staff lines in a system.
 * @param {Array} measures Visible measures.
 * @param {number} count Staff count.
 * @returns {object[]} Upper and lower bounds in staff steps.
 */
function staffBounds(measures, count) {
  const bounds = Array.from({ length: count }, /** Reserve room for clefs and measure numbers. */ () => ({ low: -4, high: 13 }));
  for (const measure of measures) {
    for (const [staff, , pitch] of measure.symbols) {
      bounds[staff].low = Math.min(bounds[staff].low, pitch - 4);
      bounds[staff].high = Math.max(bounds[staff].high, pitch + 4);
    }
  }
  return bounds;
}

/**
 * Draw staff lines, clef, key signature and meter.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {number} left Staff start.
 * @param {number} right Staff end.
 * @param {number} base Bottom line.
 * @param {number} step Half a staff-line interval.
 * @param {string} clef Treble or bass.
 * @param {object} signature First measure with the meter and signed key signature.
 */
function drawStaff(canvas, left, right, base, step, clef, signature) {
  const { keySignature, numerator, denominator } = signature;
  const count = Math.abs(keySignature);
  const flat = keySignature < 0;
  let positions = TREBLE_SHARPS;
  if (clef === "bass") positions = BASS_SHARPS;
  if (flat) positions = clef === "treble" ? TREBLE_FLATS : BASS_FLATS;

  for (let i = 0; i < 5; i++) line(canvas, left, base - i * 2 * step, right, base - i * 2 * step, INK);
  glyph(canvas, CLEFS[clef], left + step, base - (clef === "treble" ? 2 : 6) * step, step);
  for (let index = 0; index < count; index++) {
    glyph(canvas, flat ? 0xe260 : 0xe262, left + (5.5 + index * 2.6) * step, base - positions[index] * step, step);
  }
  const timeX = left + (6.3 + count * 2.6) * step;
  meterNumber(canvas, numerator, timeX, base - 6 * step, step);
  meterNumber(canvas, denominator, timeX, base - 2 * step, step);
}

/**
 * Draw each digit of a time signature with SMuFL numerals.
 * @param {CanvasRenderingContext2D} canvas Destination.
 * @param {number} value Time signature numerator or denominator.
 * @param {number} x Left edge of the first digit.
 * @param {number} y Baseline.
 * @param {number} step Half a staff-line interval.
 */
function meterNumber(canvas, value, x, y, step) {
  for (const digit of String(value)) {
    glyph(canvas, 0xe080 + Number(digit), x, y, step);
    x += step * 2.3;
  }
}

/**
 * Draw one note or rest, including ledger lines, accidentals, dots and ties.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {number} x Symbol onset.
 * @param {number} base Bottom staff line.
 * @param {number} step Half a staff-line interval.
 * @param {number} pitch Diatonic pitch relative to the bottom line.
 * @param {number} accidental Zero, sharp, or natural.
 * @param {number} duration Written value in eighths of a quarter.
 * @param {number} midi MIDI pitch or -1 for a rest.
 * @param {number} tied Whether the note continues into another value.
 * @param {number} endX Tie endpoint near the next written onset.
 * @param {boolean} hints Whether to print the pitch name.
 * @param {boolean} gold Whether this pitch is held on time.
 * @param {boolean} due Whether the highlighted pitch needs to be played now.
 */
function drawSymbol(canvas, x, base, step, pitch, accidental, duration, midi, tied, endX, hints, due, gold) {
  const dotted = DOTTED.has(duration);
  const value = dotted ? duration * 2 / 3 : duration;
  const y = base - pitch * step;
  if (midi < 0) {
    const rest = Math.min(0xe4e8, 0xe4e3 + Math.round(Math.log2(32 / value)));
    glyph(canvas, rest, x, base - 4 * step, step);
  } else {
    if (due || gold) drawNoteGlow(canvas, x + step * 1.2, y, step, gold);
    for (let ledger = -2; ledger >= pitch; ledger -= 2) {
      line(canvas, x - step * 0.6, base - ledger * step, x + step * 2.8, base - ledger * step, INK);
    }
    for (let ledger = 10; ledger <= pitch; ledger += 2) {
      line(canvas, x - step * 0.6, base - ledger * step, x + step * 2.8, base - ledger * step, INK);
    }
    if (accidental) {
      let sign = 0xe261;
      if (accidental === 1) sign = 0xe262;
      if (accidental === -1) sign = 0xe260;
      glyph(canvas, sign, x - step * 1.85, y, step);
    }
    glyph(canvas, value >= 32 ? 0xe0a2 : value >= 16 ? 0xe0a3 : 0xe0a4, x, y, step);
    if (value < 32) {
      const up = pitch < 4;
      const stem = x + (up ? step * 2.15 : step * 0.15);
      const tip = y + (up ? -7 : 7) * step;
      line(canvas, stem, y, stem, tip, INK);
      if (value < 8) glyph(canvas, 0xe240 + 2 * Math.round(Math.log2(4 / value)) + (up ? 0 : 1), stem, tip, step);
    }
    if (tied && endX > x + step * 2) {
      canvas.beginPath();
      canvas.moveTo(x + step, y + step);
      canvas.quadraticCurveTo((x + endX) / 2, y + step * 3, endX, y + step);
      canvas.strokeStyle = INK;
      canvas.lineWidth = 0.9;
      canvas.stroke();
    }
    if (hints) {
      canvas.fillStyle = "#51307d";
      canvas.textAlign = "center";
      canvas.textBaseline = "alphabetic";
      canvas.font = Math.max(7, step * 1.8) + "px system-ui";
      canvas.fillText(noteName(midi), x + step, y + step * 3);
    }
  }
  if (dotted) glyph(canvas, 0xe1e7, x + step * 3, y - step * 0.55, step);
}

/**
 * Draw a gold practice or lilac preview halo that fades into the paper around the notehead.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {number} x Center of the notehead.
 * @param {number} y Center of the notehead.
 * @param {number} step Staff spacing scale.
 * @param {boolean} gold Whether the player is holding this note on time.
 */
function drawNoteGlow(canvas, x, y, step, gold) {
  const color = gold ? "#ffb300" : "#aa7add";
  const radius = step * 3;
  const halo = canvas.createRadialGradient(x, y, 0, x, y, radius);
  halo.addColorStop(0, color + "bf");
  halo.addColorStop(0.52, color + "a6");
  halo.addColorStop(0.76, color + "66");
  halo.addColorStop(1, color + "00");
  canvas.fillStyle = halo;
  canvas.fillRect(x - radius, y - radius, radius * 2, radius * 2);
}

/**
 * Place an offline SMuFL glyph sized to the staff spacing.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {number} code Glyph Unicode codepoint.
 * @param {number} x Horizontal origin.
 * @param {number} y Baseline origin.
 * @param {number} step Half a staff-line interval.
 */
function glyph(canvas, code, x, y, step) {
  canvas.font = step * 8 + "px Bravura";
  canvas.fillStyle = INK;
  canvas.textAlign = "left";
  canvas.textBaseline = "alphabetic";
  canvas.fillText(String.fromCodePoint(code), x, y);
}

/**
 * Stroke a single line without changing the current display transform.
 * @param {CanvasRenderingContext2D} canvas Destination surface.
 * @param {number} x1 Start x.
 * @param {number} y1 Start y.
 * @param {number} x2 End x.
 * @param {number} y2 End y.
 * @param {string} color Stroke color.
 * @param {number} [weight] Stroke thickness.
 */
function line(canvas, x1, y1, x2, y2, color, weight = 0.8) {
  canvas.beginPath();
  canvas.moveTo(x1, y1);
  canvas.lineTo(x2, y2);
  canvas.strokeStyle = color;
  canvas.lineWidth = weight;
  canvas.stroke();
}


/**
 * Draw optional beginner notation above and below a written measure.
 * @param {CanvasRenderingContext2D} canvas score drawing context
 * @param {object|undefined} marks authored repeat, ending or expressive marks
 * @param {number} left left barline in pixels
 * @param {number} right right barline in pixels
 * @param {number} base bottom staff line in pixels
 * @param {number} step half the staff line spacing in pixels
 * @param {number} inset note margin in pixels
 */
function drawMeasureMarks(canvas, marks, left, right, base, step, inset) {
  if (!marks) return;
  if (marks.startRepeat) glyph(canvas, 0xe040, left + step * .2, base, step);
  if (marks.endRepeat) glyph(canvas, 0xe041, right - step * 2.3, base, step);
  if (marks.ending) {
    const top = base - 10 * step;
    const start = left + inset;
    line(canvas, start, top, right - step, top, INK);
    line(canvas, start, top, start, top + step, INK);
    canvas.fillText(String(marks.ending) + ".", start + step, top + 1.8 * step);
  }
  if (marks.dynamic) glyph(canvas, marks.dynamic === "p" ? 0xe520 : 0xe522, left + inset, base + 3 * step, step);
  if (marks.legato) {
    canvas.beginPath();
    canvas.moveTo(left + inset, base - 7 * step);
    canvas.quadraticCurveTo((left + right) / 2, base - 11 * step, right - inset, base - 7 * step);
    canvas.strokeStyle = INK;
    canvas.lineWidth = 1.5;
    canvas.stroke();
  }
}
