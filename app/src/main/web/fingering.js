/**
 * Rebase an attack-aligned marker sequence by keeping the score rows within a range.
 * @param {string|undefined} markers One character per target triple.
 * @param {number[]} targets Packed onset, duration and pitch triples.
 * @param {number} start Inclusive centisecond onset.
 * @param {number} end Exclusive centisecond onset.
 * @returns {string|undefined} Markers for the retained rows, if present.
 */
export function sliceFingerTrack(markers, targets, start, end) {
  if (!markers) return undefined;
  let selected = "";
  for (let index = 0; index < targets.length; index += 3) {
    if (targets[index] >= start && targets[index] < end) selected += markers[index / 3];
  }
  return selected;
}

/**
 * Decode a score finger, respecting whether the learner wants only key moments.
 * Digits are regular attacks, A–E are key moments for fingers 1–5, and 0 is a rest.
 * @param {string|undefined} marker Encoded finger for one practice attack.
 * @param {string} mode Visibility preference: off, key or all.
 * @returns {number} Finger number, or zero when no digit should be drawn.
 */
export function visibleFinger(marker, mode) {
  if (!marker || mode === "off") return 0;
  if (marker >= "A" && marker <= "E") return marker.charCodeAt(0) - 64;
  if (mode === "all" && marker >= "1" && marker <= "5") return Number(marker);
  return 0;
}

/**
 * Draw a finger in the PianoLes keyboard badge, fitted to the visible key width.
 * @param {CanvasRenderingContext2D} canvas Drawing surface in logical pixels.
 * @param {number} finger Finger number from thumb (1) to little finger (5).
 * @param {number} x Horizontal center in pixels.
 * @param {number} y Vertical center in pixels.
 * @param {number} radius Half the badge width in pixels.
 * @param {boolean} leftHand Whether to draw the square, rose-colored left-hand badge.
 */
export function drawFingerBadge(canvas, finger, x, y, radius, leftHand) {
  if (radius < 3) return;
  canvas.save();
  canvas.beginPath();
  if (leftHand) canvas.rect(x - radius, y - radius, radius * 2, radius * 2);
  else canvas.arc(x, y, radius, 0, 2 * Math.PI);
  canvas.fillStyle = "#281638";
  canvas.fill();
  canvas.strokeStyle = leftHand ? "#ff81bd" : "#d2b5ff";
  canvas.lineWidth = Math.min(1.5, radius / 4);
  canvas.stroke();
  canvas.fillStyle = "#ffd76a";
  canvas.font = `bold ${radius * 1.48}px system-ui`;
  canvas.textAlign = "center";
  canvas.textBaseline = "middle";
  canvas.fillText(String(finger), x, y);
  canvas.restore();
}
