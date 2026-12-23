import { connectedInput, requestMidiAccess } from "./midi-input.js";
import { currentLanguage, text, translateCredits } from "./translations.js";
import { renderMusicSymbols } from "./music-symbols.js";
import musicSourceCredits from "../shared/music-sources.html";
import { savePreferences } from "./preferences.js";

const PRIVACY_SITE = "https://azalin1975.github.io/pianoles-public/";

/**
 * Render the localized privacy sections and the link to the public policy.
 * @param {HTMLElement} container About dialog's privacy area.
 */
function renderAboutPrivacy(container) {
  const language = currentLanguage();
  const path = language === "nl" ? "privacy/" : language + "/privacy/";
  const link = document.createElement("a");
  for (const section of text("privacy_notice").split("\n\n")) {
    const [title, body] = section.split("\n");
    const heading = document.createElement("h3");
    const paragraph = document.createElement("p");
    heading.textContent = title;
    paragraph.textContent = body;
    container.append(heading, paragraph);
  }
  link.textContent = text("privacy_policy_link");
  link.href = PRIVACY_SITE + path;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  const policy = document.createElement("p");
  policy.append(link);
  container.append(policy);
}

/**
 * Observe MIDI for the lesson's lifetime and select it only on a new connection.
 * @param {object} ui Menu elements and input controls.
 * @param {function(): void} selectMidi Select MIDI after a successful check.
 * @returns {function(): Promise<void>} Rechecks previously granted permission.
 */
function bindMidiAvailability(ui, selectMidi) {
  let access;
  let accessRequest;
  let available;
  let selectionRequest = 0;

  /**
   * Show device status and control whether MIDI can be chosen.
   * @param {?string} key Translation key, or null to clear the status.
   * @param {boolean} disabled Whether the MIDI button can be activated.
   */
  function showStatus(key, disabled) {
    ui.midiInput.disabled = disabled;
    ui.midiAvailability.hidden = !key;
    ui.midiAvailability.classList.toggle("midi-missing", key === "midi_not_detected");
    ui.midiAvailability.textContent = key ? text(key) : "";
  }

  /** Select MIDI only when the input list changes from empty to available. */
  function update() {
    const previouslyAvailable = available;
    available = Boolean(connectedInput(access));
    showStatus(available ? null : "midi_not_detected", !available);
    if (previouslyAvailable === false && available) selectMidi();
  }

  /**
   * Request MIDI access once for both the menu and background discovery.
   * @returns {Promise<void>} Resolves after the initial input state is observed.
   */
  async function observe() {
    if (access) return;
    if (!accessRequest) accessRequest = requestMidiAccess();
    try {
      const granted = await accessRequest;
      if (access) return;
      access = granted;
      access.addEventListener("statechange", update);
      update();
    } finally {
      accessRequest = undefined;
    }
  }

  /** Ask for permission if necessary and apply the explicit MIDI choice if available. */
  async function chooseMidi() {
    const request = ++selectionRequest;
    if (!access) showStatus("midi_checking", true);
    try {
      await observe();
      if (request === selectionRequest && available) selectMidi();
    } catch (error) {
      if (request === selectionRequest) showStatus(error.message, error.message === "midi_unsupported");
    }
  }

  /** Detect instruments with existing permission without triggering a prompt. */
  async function refreshPermission() {
    if (!navigator.requestMIDIAccess) {
      showStatus("midi_unsupported", true);
      return;
    }
    if (access || accessRequest) return;
    try {
      const permission = await navigator.permissions.query({ name: "midi", sysex: false });
      if (permission.state === "granted" && !accessRequest) await observe();
    } catch {
      // The MIDI button can still request access when permission cannot be queried.
    }
  }

  /** Preserve a different input choice made while a permission request was open. */
  function cancelChoice() {
    selectionRequest++;
    if (!access && accessRequest) showStatus(null, false);
  }

  ui.midiInput.addEventListener("click", chooseMidi);
  ui.microphoneInput.addEventListener("click", cancelChoice);
  ui.screenInput.addEventListener("click", cancelChoice);
  ui.musicSidebar.addEventListener("close", cancelChoice);
  refreshPermission();
  return refreshPermission;
}

/**
 * Bind settings visibility, orientation-dependent transport and channel volume.
 * @param {object} options UI controls, preferences, mute state and live gain callback.
 * @returns {object} Settings visibility and fingering selection actions.
 */
export function bindLessonSettings({ ui, preferences, mutedChannels, updateVolume, selectMidi, refreshSheetFeedback, pauseForReference }) {
  const fingerChoices = [
    ["off", ui.fingeringOff], ["key", ui.fingeringKey], ["all", ui.fingeringAll]
  ];
  const aids = [
    [ui.countInEnabled, "countIn"], [ui.noteLabels, "noteLabels"],
    [ui.noteHighlight, "noteHighlight"], [ui.keyboardFocus, "keyboardFocus"], [ui.visualBeatPulse, "visualBeatPulse"]
  ];
  preferences.noteHighlight ??= preferences.noteLabels !== false;
  for (const [control, key] of aids) {
    const enabledByDefault = key === "countIn" || key === "noteLabels";
    control.checked = preferences[key] ?? enabledByDefault;
    control.addEventListener("change", /** Persist this aid without changing the others. */ () => {
      preferences[key] = control.checked;
      savePreferences(preferences);
      refreshVisualAids();
      if (control === ui.noteLabels) refreshSheetFeedback();
    });
  }
  ui.allVisualAids.addEventListener("change", /** Apply the same state to all visual aids. */ () => {
    const enabled = ui.allVisualAids.checked;
    for (const [control, key] of aids) preferences[key] = control.checked = enabled;
    setFingering(enabled ? "all" : "off");
    refreshSheetFeedback();
  });

  /** Reflect whether every available visual aid is enabled. */
  function refreshVisualAids() {
    ui.allVisualAids.checked = aids.every(/** Read the current aid state. */ ([control]) => control.checked)
      && (!fingeringAvailable || (preferences.fingering ?? "off") !== "off");
  }

  let fingeringAvailable = false;

  /** Reflect the stored visibility level and expose availability to assistive technology. */
  function refreshFingering() {
    refreshVisualAids();
    for (const [mode, button] of fingerChoices) {
      button.disabled = !fingeringAvailable;
      button.setAttribute("aria-pressed", String(fingeringAvailable && mode === (preferences.fingering ?? "off")));
    }
  }

  /**
   * Match the menu to the active arrangement without overwriting the preference.
   * @param {boolean} available Whether the active practice track has finger markers.
   */
  function setFingeringAvailable(available) {
    fingeringAvailable = available;
    ui.fingeringInformation.hidden = !available;
    ui.fingeringUnavailable.hidden = available;
    if (available) ui.fingeringChoices.removeAttribute("aria-describedby");
    else ui.fingeringChoices.setAttribute("aria-describedby", "fingeringUnavailable");
    refreshFingering();
  }

  /**
   * Persist the chosen amount of fingering assistance and sync the menu buttons.
   * @param {string} mode Visibility level selected in the menu or phrase picker.
   */
  function setFingering(mode) {
    preferences.fingering = mode;
    savePreferences(preferences);
    refreshFingering();
  }

  for (const [mode, button] of fingerChoices) {
    button.addEventListener("click", /** Select an assistance level. */ () => setFingering(mode));
  }
  setFingeringAvailable(false);
  const landscapeLayout = matchMedia("(orientation: landscape)");
  const refreshMidiMenu = bindMidiAvailability(ui, selectMidi);

  /**
   * Move the same transport controls into the landscape header or back below
   * the lesson. Retaining the elements preserves their state and handlers.
   */
  function placeTransportControls() {
    const focused = document.activeElement;
    const restoreFocus = ui.transportControls.contains(focused);
    if (landscapeLayout.matches) ui.appBar.insertBefore(ui.transportControls, ui.appActions);
    else ui.lesson.after(ui.transportControls);
    if (restoreFocus) focused.focus({ preventScroll: true });
  }

  /**
   * Show settings above the lesson and synchronize the opener.
   * @param {boolean} open Whether to display the settings overlay.
   * @param {boolean} [duringTour] Whether the tour already owns modal interaction.
   */
  function setSettingsOpen(open, duringTour = false) {
    if (ui.musicSidebar.open !== open) {
      if (!open) {
        if (ui.settingsHelp.open) ui.settingsHelp.close();
        ui.musicSidebar.close();
      } else if (duringTour) ui.musicSidebar.show();
      else {
        ui.musicSidebar.showModal();
        refreshMidiMenu();
      }
    }
    syncSettingsButton();
  }

  /** Reflect the actual dialog state after explicit close or Escape. */
  function syncSettingsButton() {
    ui.musicToggle.setAttribute("aria-expanded", String(ui.musicSidebar.open));
  }

  /** Read the device year when displaying the copyright notice. */
  function updateCopyrightYear() {
    ui.copyrightYear.textContent = new Date().getFullYear();
  }

  for (const button of ui.musicSidebar.querySelectorAll("[data-help-message]")) {
    const title = text(button.dataset.helpTitle);
    button.setAttribute("aria-label", text("settings_help_label", title));
    button.addEventListener("click", /** Show contextual help above the still-open menu. */ () => {
      ui.settingsHelpTitle.textContent = title;
      ui.settingsHelpText.textContent = text(button.dataset.helpMessage);
      ui.settingsHelp.showModal();
    });
  }

  ui.showMusicSources.addEventListener("click", /** Open the music attribution in a modal. */ () => {
    // The bundle includes this static project-owned document for offline use.
    if (!ui.musicSourcesContent.hasChildNodes()) ui.musicSourcesContent.innerHTML = translateCredits(musicSourceCredits);
    ui.musicSources.showModal();
  });
  ui.showPracticeMethod.addEventListener("click", /** Open the explanation of the practice method. */ () => {
    ui.practiceMethod.showModal();
  });
  renderAboutPrivacy(ui.aboutPrivacy);
  ui.aboutVersion.textContent = "v" + PIANOLES_VERSION;
  ui.aboutBuildId.textContent = PIANOLES_BUILD_ID === "unknown" ? text("unknown_build") : PIANOLES_BUILD_ID;
  /** Open the offline reference from the menu or the lesson's reference controls. */
  function showMusicSymbols() {
    pauseForReference();
    renderMusicSymbols(ui.musicSymbolsContent);
    ui.musicSymbols.showModal();
  }

  ui.showMusicSymbols.addEventListener("click", showMusicSymbols);
  ui.lessonMusicSymbols.addEventListener("click", showMusicSymbols);
  ui.showAbout.addEventListener("click", /** Refresh the device year and open About. */ () => {
    updateCopyrightYear();
    ui.about.showModal();
  });

  landscapeLayout.addEventListener("change", placeTransportControls);
  placeTransportControls();
  ui.musicToggle.addEventListener("click", /** Open the modal settings overlay. */ () => setSettingsOpen(true));
  ui.musicSidebar.addEventListener("close", syncSettingsButton);
  for (const [slider, readout, mute] of [
    [ui.backingVolume, ui.backingVolumeValue, ui.backingMute],
    [ui.guideVolume, ui.guideVolumeValue, ui.guideMute],
    [ui.metronomeVolume, ui.metronomeVolumeValue, ui.metronomeMute]
  ]) {
    const saved = preferences[slider.id];
    if (Number.isFinite(saved?.volume) && saved.volume >= 0 && saved.volume <= 100) slider.value = saved.volume;
    if (saved?.muted ?? (slider === ui.metronomeVolume)) mutedChannels.add(slider);
    /**
     * Update the readout, mute indicator and live gain for the current volume channel.
     */
    function syncVolume() {
      const muted = mutedChannels.has(slider);
      slider.disabled = muted || mute.disabled;
      readout.value = slider.value + "%";
      mute.setAttribute("aria-pressed", String(muted));
      updateVolume(slider);
      preferences[slider.id] = { volume: Number(slider.value), muted };
    }
    slider.addEventListener("input", /** Apply and persist a change to the channel slider. */ () => {
      syncVolume();
      savePreferences(preferences);
    });
    mute.addEventListener("click", /** Toggle the channel mute and persist the new state without changing its slider. */ () => {
      if (mutedChannels.has(slider)) mutedChannels.delete(slider);
      else mutedChannels.add(slider);
      syncVolume();
      savePreferences(preferences);
    });
    syncVolume();
  }

  return { setSettingsOpen, setFingering, setFingeringAvailable };
}
