import { playKeyboardNote } from "./audio.js";

/**
 * Attach independent mouse, pen and touch handlers to the keyboard surface.
 * Keep contact identity and voice cleanup private to the attached keyboard.
 * @param {object} options Canvas, hit testing and audio hooks.
 * @returns {object} Access to active attack data and a method to release all voices.
 */
export function attachKeyboardInput({
  roll, keyboardNoteAt, getContext, getDestination,
  targetForScreenAttack, onRelease, inputBlocked, environment = window, playNote = playKeyboardNote
}) {
  const pressedKeys = new Map();
  const supportsTouchEvents = "ontouchstart" in environment;
  let hoverPosition;

  /**
   * Track the location of a hover-capable pointer without starting a voice.
   * @param {PointerEvent} event Current mouse or pen position.
   */
  function updateHover(event) {
    if (event.pointerType !== "mouse" && event.pointerType !== "pen") return;
    hoverPosition = { clientX: event.clientX, clientY: event.clientY };
    roll.classList.toggle("over-key", keyboardNoteAt(hoverPosition) !== undefined);
  }

  /** Remove the hover feedback and pointer cursor. */
  function clearHover() {
    hoverPosition = undefined;
    roll.classList.remove("over-key");
  }

  /**
   * Resolve the pointer against the currently visible keyboard layout.
   * @returns {number|undefined} MIDI pitch under the hover position.
   */
  function readHoveredKey() {
    if (!hoverPosition) return undefined;
    return keyboardNoteAt(hoverPosition);
  }
  /**
   * Release the sound tied to one contact and remove its pressed-key state.
   * @param {string} contactId Namespaced touch or pointer identifier.
   */
  function releaseKeyboardKey(contactId) {
    const pressed = pressedKeys.get(contactId);
    if (!pressed) return;
    pressedKeys.delete(contactId);
    onRelease?.(pressed.attack.midi);
    pressed.release();
  }

  /** Release all screen voices and discard their pending practice attacks. */
  function releaseScreenKeys() {
    for (const contactId of pressedKeys.keys()) releaseKeyboardKey(contactId);
  }

  /**
   * Start a separate voice for one contact and associate it with the current
   * practice target. Touch and pointer IDs use distinct namespaces.
   *
   * @param {string} contactId Identifier stable until release or cancellation.
   * @param {number} midi MIDI pitch under the contact.
   */
  function pressKeyboardKey(contactId, midi) {
    if (pressedKeys.has(contactId) || inputBlocked?.()) return;
    const audio = getContext();
    const resumed = audio.resume();
    const release = playNote(audio, midi, getDestination());
    const target = targetForScreenAttack(midi);
    const attack = Object.freeze({ midi, target, startedAt: audio.currentTime });
    pressedKeys.set(contactId, { attack, release });
    resumed.catch(/** Release the voice if audio startup failed and its contact still owns it. */ () => {
      if (pressedKeys.get(contactId)?.release === release) releaseKeyboardKey(contactId);
    });
  }


  /**
   * * Start every finger in the changed touch list, including multiple contacts
   * delivered in one event. Prevent compatibility mouse events on the keys.
   * @param {TouchEvent} event Batch containing the new finger contacts.
   */
  function startKeyboardTouches(event) {
    for (const touch of event.changedTouches) {
      const midi = keyboardNoteAt(touch);
      if (midi === undefined) continue;
      event.preventDefault();
      pressKeyboardKey("touch:" + touch.identifier, midi);
    }
  }

  /**
   * Release only the fingers that ended or were canceled in this touch event.
   * @param {TouchEvent} event Batch containing the ended or canceled contacts.
   */
  function endKeyboardTouches(event) {
    for (const touch of event.changedTouches) releaseKeyboardKey("touch:" + touch.identifier);
  }

  /**
   * * Handle mouse, pen and touch pointers on browsers without Touch Events.
   * The mouse button check applies only to mouse and pen input.
   * @param {PointerEvent} event Contact to hit-test and capture.
   */
  function startKeyboardPointer(event) {
    if (event.pointerType === "touch") {
      if (supportsTouchEvents) return;
    } else if (event.button !== 0) {
      return;
    }
    const midi = keyboardNoteAt(event);
    if (midi === undefined) return;
    event.preventDefault();
    roll.setPointerCapture(event.pointerId);
    pressKeyboardKey("pointer:" + event.pointerId, midi);
  }

  /**
   * Iterate active attacks for rendering and note matching without exposing
   * contact identifiers or voice cleanup callbacks.
   * @returns {IterableIterator<object>} Active pitches and their attack times.
   */
  function* readPresses() {
    for (const { attack } of pressedKeys.values()) yield attack;
  }

  /**
   * Report whether the keyboard range must stay fixed during a touch or click.
   * @returns {boolean} Whether any active contact remains.
   */
  function hasPressedKeys() {
    return pressedKeys.size > 0;
  }

  if (supportsTouchEvents) {
    roll.addEventListener("touchstart", startKeyboardTouches, { passive: false });
    roll.addEventListener("touchend", endKeyboardTouches);
    roll.addEventListener("touchcancel", endKeyboardTouches);
  }
  roll.addEventListener("pointerdown", startKeyboardPointer);
  for (const eventType of ["pointerup", "pointercancel", "lostpointercapture"]) {
    roll.addEventListener(eventType,
      /** Release the voice belonging to the ending pointer. */ event => releaseKeyboardKey("pointer:" + event.pointerId));
  }
  roll.addEventListener("pointerenter", updateHover);
  roll.addEventListener("pointermove", updateHover);
  roll.addEventListener("pointerup", updateHover);
  roll.addEventListener("pointerleave", clearHover);
  roll.addEventListener("pointercancel", clearHover);
  environment.addEventListener("blur", clearHover);
  environment.addEventListener("blur", releaseScreenKeys);

  return { releaseScreenKeys, readPresses, hasPressedKeys, readHoveredKey };
}
