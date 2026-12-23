const SVG_NS = "http://www.w3.org/2000/svg";
const GLOW_MS = 110;
const DOWNBEAT_GLOW_MS = 145;

/** Draw the optional silent beat dial from the same score clock as the metronome. */
export class VisualBeatPulse {
  #ring;
  #arc;
  #number;
  #markers;
  #motion;
  #beat;
  #markerCount = 0;
  #glowUntil = 0;

  /**
   * Bind the dial's persistent parts. The ring is hidden before the setting is read.
   * @param {HTMLElement} ring Feedback dial container.
   */
  constructor(ring) {
    this.#ring = ring;
    this.#arc = ring.querySelector(".visual-beat-arc");
    this.#number = ring.querySelector(".visual-beat-number");
    this.#markers = ring.querySelector(".visual-beat-markers");
    this.#motion = matchMedia("(prefers-reduced-motion: reduce)");
  }

  /**
   * Paint one sample without advancing the lesson or triggering audio.
   * @param {number} initialCount Initial measure beat count, or zero when hidden.
   * @param {object|null} beat Current score beat, or null while idle or counting in.
   * @param {number} position Current score seconds.
   * @param {boolean} running Whether transport is playing.
   * @param {number} now Monotonic wall time in milliseconds for the accent.
   */
  paint(initialCount, beat, position, running, now) {
    const visible = initialCount > 0;
    if (this.#ring.hidden === visible) this.#ring.hidden = !visible;
    if (!visible) {
      this.#beat = null;
      this.#glowUntil = 0;
      return;
    }
    if (!running || !beat) this.#glowUntil = 0;
    else if (beat.time !== this.#beat?.time || beat.number !== this.#beat?.number) {
      this.#glowUntil = now + (beat.accent ? DOWNBEAT_GLOW_MS : GLOW_MS);
    }
    this.#beat = beat;

    const count = beat?.count ?? initialCount;
    if (count !== this.#markerCount) this.#drawMarkers(count);
    const label = beat ? String(beat.number) : "–";
    if (this.#number.textContent !== label) this.#number.textContent = label;
    let fraction = 0;
    if (beat) {
      const elapsed = this.#motion.matches ? 0 : Math.max(0, Math.min(1, (position - beat.time) / (beat.end - beat.time)));
      fraction = (beat.number - 1 + elapsed) / count;
    }
    const offset = String(100 * (1 - fraction));
    if (this.#arc.style.strokeDashoffset !== offset) this.#arc.style.strokeDashoffset = offset;
    this.#ring.classList.toggle("visual-beat-first", beat?.accent === true);
    this.#ring.classList.toggle("visual-beat-glow", !this.#motion.matches && now < this.#glowUntil);
  }

  /**
   * Space the gold markers along the same outline used for progress.
   * @param {number} count Number of beats in the active measure.
   */
  #drawMarkers(count) {
    this.#markers.replaceChildren();
    this.#markerCount = count;
    const perimeter = this.#arc.getTotalLength();
    for (let index = 0; index < count; index++) {
      const { x, y } = this.#arc.getPointAtLength(perimeter * index / count);
      const half = index === 0 ? 4.25 : 2.8;
      const diamond = document.createElementNS(SVG_NS, "polygon");
      diamond.setAttribute("points", `${x},${y - half} ${x + half},${y} ${x},${y + half} ${x - half},${y}`);
      diamond.classList.add(index === 0 ? "visual-beat-downbeat" : "visual-beat-tick");
      this.#markers.append(diamond);
    }
  }
}
