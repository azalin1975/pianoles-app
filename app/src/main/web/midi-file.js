const DEFAULT_TEMPO = 500000;
const MAX_MIDI_BYTES = 16 * 1024 * 1024;

/** Read one Standard MIDI chunk without allowing events to run into the next chunk. */
class MidiReader {
  /**
   * @param {DataView} data Input bytes.
   * @param {number} [start] Chunk start.
   * @param {number} [end] Exclusive chunk boundary.
   */
  constructor(data, start = 0, end = data.byteLength) {
    this.data = data;
    this.offset = start;
    this.end = end;
  }

  /**
   * Advance over a checked byte range.
   * @param {number} count Number of bytes.
   * @returns {number} Starting index.
   */
  take(count) {
    if (count > this.end - this.offset) throw new Error("Truncated MIDI file");
    const start = this.offset;
    this.offset += count;
    return start;
  }

  /** @returns {number} Next unsigned byte. */
  byte() { return this.data.getUint8(this.take(1)); }

  /** @returns {number} Next unsigned big-endian 16-bit value. */
  word() { return this.data.getUint16(this.take(2)); }

  /** @returns {number} Next unsigned big-endian 32-bit value. */
  uint() { return this.data.getUint32(this.take(4)); }

  /** @returns {number} MIDI variable-length integer, encoded in at most four bytes. */
  variable() {
    let value = 0;
    for (let index = 0; index < 4; index++) {
      const byte = this.byte();
      value = value * 128 + (byte & 127);
      if (byte < 128) return value;
    }
    throw new Error("Invalid MIDI variable-length value");
  }
}

/**
 * Collect timed channel notes and tempo changes from one track.
 * @param {MidiReader} track Bounded track input.
 * @param {object[]} notes Destination for completed notes.
 * @param {object[]} tempos Destination for tempo events.
 */
function readTrack(track, notes, tempos) {
  const held = new Map();
  let tick = 0;
  let running = 0;
  while (track.offset < track.end) {
    tick += track.variable();
    let status = track.byte();
    if (status < 128) {
      if (!running) throw new Error("Missing MIDI running status");
      track.offset--;
      status = running;
    }
    if (status === 255) {
      running = 0;
      const type = track.byte();
      const length = track.variable();
      if (type === 47) break;
      if (type === 81 && length === 3) {
        const tempo = track.byte() * 65536 + track.byte() * 256 + track.byte();
        if (tempo) tempos.push({ tick, tempo });
      } else track.take(length);
      continue;
    }
    if (status === 240 || status === 247) {
      running = 0;
      track.take(track.variable());
      continue;
    }
    if (status >= 240) throw new Error("Unsupported MIDI status");
    running = status;
    const command = status >> 4;
    const pitch = track.byte();
    if (command === 12 || command === 13) continue;
    const velocity = track.byte();
    if (pitch > 127 || velocity > 127) throw new Error("Invalid MIDI channel data");
    if (command !== 8 && command !== 9) continue;
    const key = (status & 15) * 128 + pitch;
    if (command === 9 && velocity > 0) {
      if (!held.has(key)) held.set(key, []);
      held.get(key).push({ tick, pitch, velocity });
    } else {
      const note = held.get(key)?.shift();
      if (note && tick > note.tick) notes.push({ ...note, end: tick });
    }
  }
}

/**
 * Convert score ticks to centiseconds using tempo changes or a SMPTE division.
 * @param {number} division MIDI header timing division.
 * @param {object[]} tempos Timed tempo changes.
 * @returns {function(number): number} Timestamp lookup.
 */
function createClock(division, tempos) {
  if (division & 32768) {
    let fps = 256 - (division >> 8);
    if (fps === 29) fps = 30000 / 1001;
    const ticksPerSecond = fps * (division & 255);
    if (!ticksPerSecond) throw new Error("Invalid MIDI time division");
    return /** Convert a SMPTE tick position. */ tick => Math.round(tick * 100 / ticksPerSecond);
  }
  const segments = [{ tick: 0, time: 0, tempo: DEFAULT_TEMPO }];
  for (const event of tempos.sort(/** Order tempo changes by tick. */ (a, b) => a.tick - b.tick)) {
    const previous = segments.at(-1);
    const time = previous.time + (event.tick - previous.tick) * previous.tempo;
    segments.push({ ...event, time });
  }
  return /** Find the latest tempo change at or before the position. */ tick => {
    let low = 0;
    let high = segments.length;
    while (low + 1 < high) {
      const middle = Math.floor((low + high) / 2);
      if (segments[middle].tick <= tick) low = middle;
      else high = middle;
    }
    const segment = segments[low];
    return Math.round((segment.time + (tick - segment.tick) * segment.tempo) / division / 10000);
  };
}

/**
 * Parse a Standard MIDI format 0 or 1 file into packed piano lesson note tracks.
 * @param {ArrayBuffer} bytes Original MIDI data.
 * @returns {object} Full performance and a highest-note practice line.
 */
export function parseMidiScore(bytes) {
  if (bytes.byteLength > MAX_MIDI_BYTES) throw new Error("MIDI file is too large");
  const reader = new MidiReader(new DataView(bytes));
  const notes = [];
  const tempos = [];
  const playback = [];
  const targets = [];
  if (reader.uint() !== 0x4d546864) throw new Error("Missing MIDI header");
  const headerSize = reader.uint();
  if (headerSize < 6) throw new Error("Invalid MIDI header");
  const format = reader.word();
  const count = reader.word();
  const division = reader.word();
  if (format > 1 || !count || !division) throw new Error("Unsupported MIDI format");
  reader.take(headerSize - 6);
  for (let index = 0; index < count; index++) {
    if (reader.uint() !== 0x4d54726b) throw new Error("Missing MIDI track");
    const length = reader.uint();
    const start = reader.take(length);
    readTrack(new MidiReader(reader.data, start, start + length), notes, tempos);
  }
  const clock = createClock(division, tempos);
  let previousStart = -1;
  let end = 0;
  for (const note of notes.sort(/** Order notes by attack, highest pitch first. */ (a, b) => a.tick - b.tick || b.pitch - a.pitch)) {
    const start = clock(note.tick);
    const duration = Math.max(1, clock(note.end) - start);
    playback.push(start, duration, note.pitch, note.velocity);
    if (start !== previousStart) targets.push(start, duration, note.pitch);
    previousStart = start;
    end = Math.max(end, start + duration);
  }
  if (!targets.length) throw new Error("MIDI file contains no notes");
  return { targets, playback, seconds: end / 100 };
}
