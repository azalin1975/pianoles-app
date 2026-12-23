/**
 * Request access to ordinary MIDI input from the browser.
 * @returns {Promise<MIDIAccess>} Browser MIDI access.
 * @throws {Error} A localized status key when MIDI is unavailable or denied.
 */
export async function requestMidiAccess() {
  if (!navigator.requestMIDIAccess) throw new Error("midi_unsupported");
  try {
    return await navigator.requestMIDIAccess({ sysex: false });
  } catch {
    throw new Error("midi_access_failed");
  }
}

const ALSA_MIDI_THROUGH = /^Midi Through(?: Port-\d+)?$/i;

/**
 * Check whether a connected port can stand for an instrument in PianoLes.
 * Web MIDI exposes no transport field. Exclude the known ALSA kernel loopback
 * by name because it is present even when no instrument is plugged in.
 * @param {MIDIInput|undefined} input Browser-reported MIDI input.
 * @returns {boolean} Whether the input is connected and can be offered for practice.
 */
function isInstrumentInput(input) {
  return input?.state === "connected" && !ALSA_MIDI_THROUGH.test(input.name ?? "");
}

/**
 * Find the first connected input without opening its port.
 * @param {MIDIAccess} access Browser MIDI access.
 * @returns {MIDIInput|undefined} A connected instrument, if one is present.
 */
export function connectedInput(access) {
  return Array.from(access.inputs.values()).find(isInstrumentInput);
}

/** Own one live Web MIDI input port for the duration of a practice attempt. */
export class MidiInput {
  #generation = 0;
  #port;
  #access;

  /**
   * Open the first available input and subscribe to note and disconnect events.
   * @param {function(number, number, boolean)} note Receives channel, pitch and pressed state.
   * @param {function(function(function): void): void} disconnected Pauses practice and can watch for a replacement input.
   * @throws {Error} A translation key describing an unavailable connection.
   */
  async open(note, disconnected) {
    this.close();
    const generation = this.#generation;
    const access = await requestMidiAccess();
    if (generation !== this.#generation) return;
    const port = connectedInput(access);
    if (!port) throw new Error("midi_no_device");
    this.#access = access;
    this.#port = port;
    try {
      await port.open();
    } catch {
      if (generation !== this.#generation) return;
      throw new Error("midi_access_failed");
    }
    if (generation !== this.#generation) return;
    if (port.state !== "connected") throw new Error("midi_no_device");
    access.onstatechange = /** Observe removal of the port used by this attempt. */ () => {
      if (generation !== this.#generation || port.state !== "disconnected") return;
      disconnected(/** Keep access for hotplug notifications after the lesson closes its port. */ recovered => {
        this.#watchForReconnect(access, recovered);
      });
    };
    port.onmidimessage = /** Decode complete Web MIDI channel messages. */ ({ data }) => {
      const command = data[0] & 0xf0;
      if (generation !== this.#generation || data.length !== 3 || (command !== 0x80 && command !== 0x90)) return;
      note(data[0] & 0x0f, data[1], command === 0x90 && data[2] > 0);
    };
  }

  /**
   * Watch for a newly connected input without opening it or accepting notes.
   * @param {MIDIAccess} access Browser access granted for the interrupted attempt.
   * @param {function(): void} recovered Clears the disconnection notice.
   */
  #watchForReconnect(access, recovered) {
    this.#access = access;
    const generation = this.#generation;
    access.onstatechange = /** Stop watching once a MIDI input becomes available again. */ ({ port }) => {
      if (generation !== this.#generation || port?.type !== "input" || !isInstrumentInput(port)) return;
      this.close();
      recovered();
    };
  }

  /** Invalidate pending connection work, detach listeners and close the port. */
  close() {
    this.#generation++;
    if (this.#access) this.#access.onstatechange = null;
    if (this.#port) {
      this.#port.onmidimessage = null;
      this.#port.close().catch(/** Ignore an already unavailable port. */ () => {});
    }
    this.#port = undefined;
    this.#access = undefined;
  }
}
