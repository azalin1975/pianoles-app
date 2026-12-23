import { createRecordingRenderer } from "./recording-renderer.js";
import { renderScoreChunk, scoreSampleRate } from "./score-renderer.js";

/**
 * Manage the audio clock, scheduled chunks and channel gain nodes for one lesson.
 * Score positions remain at 1x, while each audio source uses real seconds.
 */
export class PlaybackSession {
  #volumeBuses = new Map();
  #segment;
  #audioContext;
  #effectiveVolume;
  #guideVolume;
  #backingVolume;

  /**
   * Share the lesson audio context and associate each mixer bus with its UI control.
   * @param {object} options Audio context provider, gain reader and channel controls.
   */
  constructor({ getContext, effectiveVolume, guideVolume, backingVolume }) {
    this.#audioContext = getContext;
    this.#effectiveVolume = effectiveVolume;
    this.#guideVolume = guideVolume;
    this.#backingVolume = backingVolume;
  }

  /**
   * Cancel scheduled audio sources and clear the active playback segment.
   */
  stopSegment() {
    if (!this.#segment) return;
    const segment = this.#segment;
    this.#segment = null;
    for (const playback of segment.sources) playback.source.stop();
  }

  /**
   * Read the current score position in seconds at the original tempo.
   * Use the position already stored when playback is waiting or paused.
   * @param {number} position Stored score position in seconds.
   * @returns {number} Current position in original-tempo seconds.
   */
  currentTime(position) {
    if (!this.#segment) return position;
    const context = this.#audioContext();
    const elapsed = Math.max(0, context.currentTime - this.#segment.clock);
    return Math.min(this.#segment.end, this.#segment.start + elapsed * this.#segment.speed);
  }

  /**
   * Start a segment ending at an absolute score position in seconds at 1x.
   * The audio clock determines the score position even during silent lead-in.
   * Synthesized music and stretched recordings schedule bounded chunks.
   * @param {object} options Score, tempo, input mode and start/end positions in score seconds.
   * @throws {Error} If preparing or scheduling the segment fails.
   */
  playUntil({ end, position, lesson, speed, practicing, silence = false }) {
    this.stopSegment();
    if (end <= position) return;
    const context = this.#audioContext();
    const clock = context.currentTime + 0.015;
    const origin = Math.max(0, position);
    const audioStart = clock + (origin - position) / speed;
    const playGuide = !practicing;
    const hasBacking = !lesson.buffer && Boolean(lesson.backingNotes?.length);
    const audible = !silence && end > origin && !(lesson.full && practicing) && (playGuide || hasBacking);
    this.#segment = { start: position, clock, end, speed, origin, audioStart, audible, playGuide, recording: lesson.buffer, sources: [], nextFrame: 0 };
    if (!audible) return;

    try {
      if (lesson.buffer && speed === 1) {
        const source = this.#startVoice(lesson.buffer, this.#guideVolume, audioStart, origin, end - origin);
        this.#segment.sources.push({ source, until: audioStart + end - origin });
        return;
      }

      if (lesson.buffer) {
        this.#segment.rate = lesson.buffer.sampleRate;
        this.#segment.render = createRecordingRenderer(context, lesson.buffer, speed, origin);
      } else {
        this.#segment.rate = scoreSampleRate;
        this.#segment.render =
          /** Render the requested frame range using the current score and tempo. */ (firstFrame, count) => renderScoreChunk(context, lesson, speed, origin, firstFrame, count);
      }
      this.#segment.totalFrames = Math.round((end - origin) * this.#segment.rate / speed);
      this.scheduleAudio();
    } catch (error) {
      this.stopSegment();
      throw error;
    }
  }

  /**
   * Schedule a few short chunks ahead of the audio clock. Each chunk is capped
   * at 80 ms, so a longer score or a slower tempo does not grow the working
   * set. If the UI thread misses a deadline, drop the expired frames.
   */
  scheduleAudio() {
    const segment = this.#segment;
    if (!segment?.render) return;
    const context = this.#audioContext();
    const now = context.currentTime;
    segment.sources = segment.sources.filter(
      /** Keep sources with scheduled audio remaining after the current clock time. */ item => item.until > now);
    const { audioStart, rate, totalFrames } = this.#segment;
    if (audioStart > now + 0.18) return;
    const elapsedFrames = Math.max(0, Math.ceil((now - audioStart) * rate));
    if (elapsedFrames > segment.nextFrame) {
      segment.nextFrame = elapsedFrames;
      if (segment.recording) {
        const { recording, speed, origin } = this.#segment;
        segment.render = createRecordingRenderer(context, recording, speed, origin);
      }
    }

    const horizon = Math.min(totalFrames, Math.ceil((now + 0.18 - audioStart) * rate));
    while (segment.nextFrame < horizon) {
      const firstFrame = segment.nextFrame;
      const count = Math.min(totalFrames - firstFrame, Math.round(rate * 0.08));
      const { guide, backing } = segment.render(firstFrame, count);
      const start = audioStart + firstFrame / rate;
      const until = start + count / rate;
      if (segment.playGuide) segment.sources.push({ source: this.#startVoice(guide, this.#guideVolume, start), until });
      if (backing) {
        segment.sources.push({ source: this.#startVoice(backing, this.#backingVolume, start), until });
      }
      segment.nextFrame += count;
    }
  }

  /**
   * Schedule a buffer at its original pitch through the selected volume bus.
   * Start, offset and duration are in audio seconds. An omitted duration plays
   * the complete remainder of the buffer.
   * @param {AudioBuffer} buffer Audio samples for the voice.
   * @param {HTMLInputElement} slider Channel volume control.
   * @param {number} start Start time on the audio clock in seconds.
   * @param {number} [offset=0] Source offset in seconds.
   * @param {number} [duration] Source duration in seconds.
   * @returns {AudioBufferSourceNode} Started source owned by the segment.
   */
  #startVoice(buffer, slider, start, offset = 0, duration = buffer.duration - offset) {
    const context = this.#audioContext();
    const source = context.createBufferSource();
    source.buffer = buffer;
    source.connect(this.volumeBus(slider));
    source.start(start, offset, duration);
    return source;
  }

  /**
   * Return the gain node shared by sources controlled by the given slider.
   * Screen keys share the guide channel, so its mute also silences finger taps.
   * @param {HTMLInputElement} slider Channel volume control.
   * @returns {GainNode} Shared channel bus.
   */
  volumeBus(slider) {
    let bus = this.#volumeBuses.get(slider);
    if (bus) return bus;
    const context = this.#audioContext();
    bus = context.createGain();
    bus.gain.value = this.#effectiveVolume(slider);
    bus.connect(context.destination);
    this.#volumeBuses.set(slider, bus);
    return bus;
  }

  /**
   * Smoothly apply the current gain to an existing audio bus.
   * @param {HTMLInputElement} slider Channel volume control.
   */
  updateVolume(slider) {
    const bus = this.#volumeBuses.get(slider);
    if (!bus) return;
    bus.gain.setTargetAtTime(this.#effectiveVolume(slider), this.#audioContext().currentTime, 0.012);
  }

  /**
   * Expose the rendering boundary without exposing the scheduler's mutable state.
   * @returns {{end: number, audible: boolean, endsAt: number}|undefined} Active score boundary and audio state.
   */
  getSegment() {
    if (!this.#segment) return undefined;
    const { start, clock, end, speed, audible } = this.#segment;
    return { end, audible, endsAt: clock + (end - start) / speed };
  }

}
