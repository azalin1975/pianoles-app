const HALF_CENTISECOND = .005000001;
const QUARTER_UNITS = 8;
const CLICK_SECONDS = 0.024;
const CLICK_GAIN = 0.45;
const LOOKAHEAD_SECONDS = .18;
const STALE_BEAT_SECONDS = 0.085;

/** Play an optional click at the score's written beat positions. */
export class Metronome {
  #pending = [];
  #beats = [];
  #next = 0;
  #lastLeadInBeat = -Infinity;
  #getContext;
  #getOutput;

  /**
   * Prepare a metronome that uses the lesson's audio context and mixer channel.
   * @param {Function} getContext Read the live audio context.
   * @param {Function} getOutput Read the metronome gain node.
   */
  constructor(getContext, getOutput) {
    this.#getContext = getContext;
    this.#getOutput = getOutput;
  }

  /**
   * Read beat times from the resolved notation, whose bars are already relative
   * to the selected excerpt. Align an anacrusis to the following complete bar.
   * @param {object|null} notation Measure timing for the current catalog arrangement.
   */
  reset(notation) {
    this.cancel();
    this.#beats = [];
    this.#next = 0;
    this.#lastLeadInBeat = -Infinity;
    for (const [index, bar] of (notation?.measures ?? []).entries()) {
      if (bar.marks?.silentTransition) continue;
      let stride = QUARTER_UNITS * 4 / bar.denominator;
      if (bar.denominator === 8 && bar.numerator >= 6 && bar.numerator % 3 === 0) stride *= 3;
      if (!(stride > 0) || !Number.isInteger(stride)) continue;
      const pickup = index === 0 && bar.number === 1 && bar.units < bar.numerator * QUARTER_UNITS * 4 / bar.denominator;
      const first = pickup ? bar.units % stride : 0;
      const beatsInBar = Math.ceil(bar.numerator * QUARTER_UNITS * 4 / bar.denominator / stride);
      let beatNumber = pickup ? beatsInBar - Math.ceil((bar.units - first) / stride) + 1 : 1;
      /**
       * Resolve the written subdivision to score seconds, including nonuniform note timing.
       * @param {number} unit Subdivision within this bar.
       * @returns {number} Score seconds from the lesson origin.
       */
      function timeAt(unit) {
        return (bar.clock?.[unit] ?? (bar.start + (bar.end - bar.start) * unit / bar.units)) / 100;
      }
      for (let unit = first; unit < bar.units; unit += stride) {
        const time = timeAt(unit);
        const end = timeAt(Math.min(unit + stride, bar.units));
        if (time >= 0) this.#beats.push({ time, end, number: beatNumber, count: beatsInBar, accent: unit === 0 && !pickup });
        beatNumber++;
      }
    }
  }

  /**
   * Match beats to guided targets rounded to centiseconds. Otherwise a target
   * at 0.82 s could freeze the transport just before its 0.825 s click.
   * @param {object[]} notes Ordered targets with score times in seconds.
   */
  alignGuidedTargets(notes) {
    let index = 0;
    for (const beat of this.#beats) {
      while (index < notes.length && notes[index].time < beat.time - HALF_CENTISECOND) index++;
      if (index < notes.length && Math.abs(notes[index].time - beat.time) <= HALF_CENTISECOND) {
        beat.time = Math.min(beat.time, notes[index].time);
      }
    }
  }

  /** Return the first measure's beat count, or zero when no timing exists. */
  get initialBeatCount() {
    return this.#beats[0]?.count ?? 0;
  }

  /**
   * Find the current beat without changing which clicks have already played.
   * @param {number} position Original-tempo score seconds.
   * @returns {object|null} Current beat, or null outside the written beat intervals.
   */
  beatAt(position) {
    let low = 0;
    let high = this.#beats.length;
    while (low < high) {
      const index = Math.floor((low + high) / 2);
      if (this.#beats[index].time <= position) low = index + 1;
      else high = index;
    }
    const beat = this.#beats[low - 1];
    return beat && position < beat.end ? beat : null;
  }

  /**
   * Align the start of the countdown to the last downbeat providing enough preparation.
   * @param {number} minimum Minimum countdown duration in wall-clock seconds.
   * @param {number} position Score position immediately after the countdown.
   * @param {number} speed Playback tempo multiplier.
   * @returns {number} Countdown duration in wall-clock seconds.
   */
  pulseCountIn(minimum, position, speed) {
    const first = this.#beats[0];
    if (!first || first.end <= first.time) return minimum;
    const interval = first.end - first.time;
    const downbeat = first.time - (first.number - 1) * interval;
    const measure = first.count * interval;
    const measures = Math.ceil((downbeat - position + minimum * speed) / measure - 1e-9);
    return (position - downbeat + measures * measure) / speed;
  }

  /**
   * Start the roll lead-in on a downbeat while leaving the first note in phase.
   * @param {number} minimum Minimum lead-in in score seconds.
   * @returns {number} The initial score position before the first note.
   */
  leadInStart(minimum) {
    return -this.pulseCountIn(minimum, 0, 1);
  }

  /**
   * Extend the opening beat grid backward through the silent preparation period.
   * Keep the phase anchored to the first written beat, including pickups.
   * @param {number} position Original-tempo score seconds, including the lead-in.
   * @returns {object|null} Current written or extrapolated visual beat.
   */
  pulseBeatAt(position) {
    const first = this.#beats[0];
    if (!first || position >= first.time) return this.beatAt(position);
    const interval = first.end - first.time;
    if (interval <= 0) return null;
    const steps = Math.floor((position - first.time) / interval + 1e-9);
    const time = first.time + steps * interval;
    const index = ((first.number - 1 + steps) % first.count + first.count) % first.count;
    return { time, end: time + interval, number: index + 1, count: first.count, accent: index === 0 };
  }

  /** Cancel future clicks and rewind only the beats that have not sounded yet. */
  cancel() {
    for (const item of this.#pending) {
      if (item.start <= this.#getContext().currentTime) continue;
      item.oscillator.stop();
      this.#next = Math.min(this.#next, item.next);
      this.#lastLeadInBeat = Math.min(this.#lastLeadInBeat, item.lead);
    }
    this.#pending = [];
  }

  /**
   * Fill the same lookahead window as the score renderer. Derive each deadline
   * from the absolute segment end so frame jitter cannot accumulate. Never
   * schedule beyond a guided target, even when it falls inside the window.
   * @param {number} position Current score seconds, including preparation.
   * @param {number} speed Playback tempo multiplier.
   * @param {boolean} audible Whether to synthesize clicks.
   * @param {object} [segment] Score end and corresponding audio deadline in seconds.
   */
  advance(position, speed, audible, segment) {
    if (!this.#beats.length) return;
    const context = audible ? this.#getContext() : null;
    const now = context?.currentTime ?? 0;
    let horizon = position;
    if (segment && audible) {
      horizon = Math.min(segment.end, segment.end + (now + LOOKAHEAD_SECONDS - segment.endsAt) * speed);
    }
    this.#pending = this.#pending.filter(/** Retain only cancellable starts. */ item => item.start > now);
    const first = this.#beats[0];
    const interval = first.end - first.time;
    let lead = this.pulseBeatAt(position);
    while (lead && interval > 0 && lead.time < first.time && lead.time <= horizon) {
      if (lead.time > this.#lastLeadInBeat) {
        this.#schedule(lead, position, speed, context, segment);
        this.#lastLeadInBeat = lead.time;
      }
      if (lead.end <= lead.time || lead.end >= first.time - 1e-9) break;
      lead = this.pulseBeatAt(lead.end);
    }
    while (this.#next < this.#beats.length && this.#beats[this.#next].time <= horizon) {
      this.#schedule(this.#beats[this.#next], position, speed, context, segment);
      this.#next++;
    }
  }

  /** Queue one beat on the audio clock, retaining its cursor for pause or tempo changes. */
  #schedule(beat, position, speed, context, segment) {
    if (!context || (position - beat.time) / speed > STALE_BEAT_SECONDS) return;
    let start = context.currentTime;
    if (segment) start = Math.max(start, segment.endsAt + (beat.time - segment.end) / speed);
    const oscillator = context.createOscillator();
    const gain = context.createGain();
    oscillator.frequency.value = beat.accent ? 1600 : 1100;
    gain.gain.setValueAtTime(CLICK_GAIN, start);
    gain.gain.exponentialRampToValueAtTime(0.001, start + CLICK_SECONDS);
    oscillator.connect(gain);
    gain.connect(this.#getOutput());
    this.#pending.push({ oscillator, start, next: this.#next, lead: this.#lastLeadInBeat });
    oscillator.start(start);
    oscillator.stop(start + CLICK_SECONDS);
  }
}
