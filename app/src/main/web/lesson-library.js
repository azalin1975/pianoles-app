import { adaptiveScore } from "./adaptive-score.js";
import { barRangeLabel, passageBars, passageScore } from "./practice-passage.js";
import { currentLanguage, text } from "./translations.js";
import { selectSheetMusic } from "./sheet-music.js";
import { deleteLocalMusic, listLocalMusic, localMusicRecordId, musicType, saveLocalMusic } from "./local-music.js";
import { parseMidiScore } from "./midi-file.js";
import { makePickerIcon, makePickerRow, normalizeSearchText } from "./library-picker.js";
import { prepareRecordingLesson, prepareScoreLesson } from "./lesson-content.js";
import { savePreferences } from "./preferences.js";
import { formatDuration, loadScore } from "./score-library.js";
import dutch from "../assets/languages/nl.json" with { type: "json" };
import { SONG_GROUPS } from "./song-catalog.js";
import { INTRO_EXERCISES } from "./intro-lessons.js";

const CATALOG_SONGS = SONG_GROUPS.flatMap(/** Flatten the difficulty groups into selectable songs. */ ({ level, songs }) =>
  songs.map(
    /** Add difficulty metadata to one song in a catalog group. */ song => ({ ...song, level })));
const SONGS = [...CATALOG_SONGS, ...INTRO_EXERCISES];
const OWN_PASSAGE = "passage";

/**
 * Bind score selection, practice phrases and local audio import.
 * @param {object} options Settings controls and callbacks for the active lesson.
 */
export function bindLessonLibrary({ ui, preferences, getContext, readLesson, setLesson, reset, pause, setFingering }) {
  const titleOrder = new Intl.Collator(currentLanguage(), { numeric: true, sensitivity: "base" });
  const savedSong = SONGS.find(
    /** Match a stable ID or either Dutch title format used by older preferences. */
    song => {
      const legacyTitle = dutch[song.title] ?? song.title;
      return song.id === preferences.song || legacyTitle === preferences.song
        || legacyTitle + " (" + (dutch[song.level] ?? song.level) + ")" === preferences.song;
    });
  let localPieces = [];
  let readingDurations = false;
  let selectedSongId = "";
  let selectedHands = "1";
  let selectedScore;
  let loading = false;
  let activePhrase = "";
  let draftPhrase = "";
  let activePart = "right";
  let activePassage = null;
  let selectableBars = [];

  /**
   * Disable controls during score loading or audio import.
   * @param {boolean} busy Whether a library operation is in progress.
   */
  function setLibraryBusy(busy) {
    const libraryControls = [ui.chooseSong, ui.choosePhrase, ui.hands, ui.file];
    const transportControls = [ui.play, ui.preview, ui.reset];
    const transportDisabled = busy || !readLesson();
    for (const control of libraryControls) control.disabled = busy;
    for (const control of transportControls) control.disabled = transportDisabled;
  }

  /**
   * Run one library operation while the score controls are disabled.
   * Both score loading and audio import share this guard and restore the
   * controls even if decoding or reading the source fails.
   * @param {string} message Status to show while the operation is running.
   * @param {function(): Promise<*>} operation Work that updates the lesson on success.
   * @returns {Promise<*>} result of the operation, if started
   */
  async function loadLesson(message, operation) {
    if (loading) return;
    loading = true;
    try {
      if (readLesson()) reset();
      setLibraryBusy(true);
      ui.status.textContent = message;
      return await operation();
    } finally {
      loading = false;
      setLibraryBusy(false);
    }
  }

  /**
   * Load and select a catalog entry while keeping the previous lesson on failure.
   * @param {object} song Catalog entry containing the score identifier and metadata.
   * @returns {Promise<boolean|undefined>} whether the requested score was installed
   */
  function useSong(song) {
    return loadLesson(text("loading_piece"), /** Read and install the requested catalog score. */ async () => {
      try {
        const score = await loadScore(song.id);
        if (ui.hands.value === "2" && !song.twoHands) ui.hands.value = "1";
        setSongLesson(song, score);
        showPhraseOptions(score, !song.courseId);
        return true;
      } catch {
        if (readLesson()) {
          ui.hands.value = selectedHands;
        }
        ui.status.textContent = text("piece_load_recovery");
        return false;
      }
    });
  }

  /**
   * Reset phrase selection when a new score or recording is loaded.
   * @param {object} [score] Parsed score, omitted for imported audio.
   * @param {boolean} [allowPassage] Whether the learner may choose bars. Course exercises are assessed as a whole.
   */
  function showPhraseOptions(score, allowPassage = false) {
    selectedScore = score;
    activePhrase = "";
    activePart = "right";
    activePassage = null;
    selectableBars = allowPassage ? passageBars(score) : [];
    renderBarChoices();
    ui.phraseTitle.textContent = text("whole_piece");
    const hasPhrases = Boolean(score?.practicePhrases?.length);
    ui.choosePhrase.hidden = !hasPhrases && !selectableBars.length;
  }

  /** Fill both bar pickers for the loaded piece. */
  function renderBarChoices() {
    for (const picker of [ui.passageFirst, ui.passageLast]) {
      picker.replaceChildren(...selectableBars.map(
        /** Use the bar index as the value and its printed number as the label. */ (number, index) => new Option(number, index)));
    }
  }

  /** Render the phrase choices and update the hand and bar controls for the draft choice. */
  function renderPhrases() {
    const phrases = selectedScore.practicePhrases ?? [];
    const choices = [{ title: text("whole_piece"), goal: "", value: "" }];
    for (const [index, { title, goal }] of phrases.entries()) choices.push({ title, goal, value: String(index) });
    if (selectableBars.length) {
      choices.push({ title: text("passage_title"), goal: text("passage_goal"), value: OWN_PASSAGE });
    }
    const ownPassage = draftPhrase === OWN_PASSAGE;
    ui.passageControls.hidden = !ownPassage;
    ui.passageStatus.textContent = "";
    ui.phrasePartControl.hidden = !draftPhrase || ownPassage || !selectedScore.handTargets?.length;
    ui.phraseResults.replaceChildren();
    for (const [index, phrase] of choices.entries()) {
      const { value } = phrase;
      const row = makePickerRow(phrase.title, phrase.goal, value === draftPhrase,
        /** Update the draft choice and keep keyboard focus on its new row. */ () => {
          if (draftPhrase !== value) ui.phrasePart.value = "right";
          draftPhrase = value;
          renderPhrases();
          ui.phraseResults.children[index].focus({ preventScroll: true });
        });
      ui.phraseResults.append(row);
    }
  }

  /**
   * Keep the bar range in order by moving the other end along with the changed picker.
   * @param {HTMLSelectElement} changed Picker the learner just used.
   */
  function keepBarOrder(changed) {
    ui.passageStatus.textContent = "";
    if (Number(ui.passageFirst.value) <= Number(ui.passageLast.value)) return;
    const other = changed === ui.passageFirst ? ui.passageLast : ui.passageFirst;
    other.value = changed.value;
  }

  /**
   * Prepare the chosen bars in the selected hand mode.
   * @param {object} song Catalog metadata.
   * @param {{first: number, last: number, repeat: boolean}} passage Inclusive bar range and repeat choice.
   * @returns {object|null} Prepared lesson, or null if this hand mode has no notes in the bars.
   */
  function preparePassage(song, passage) {
    const hands = ui.hands.value;
    const notation = selectSheetMusic(selectedScore, { hands });
    if (!notation) return null;
    let excerpt;
    try {
      excerpt = passageScore(selectedScore, notation, passage);
    } catch {
      return null;
    }
    const lesson = prepareScoreLesson(song, { ...excerpt.score, seconds: excerpt.seconds }, { hands });
    if (!lesson.notes.length) return null;
    lesson.sheetMusic = excerpt.notation;
    lesson.practiceIdentity = [song.id, hands];
    lesson.passage = passage;
    return lesson;
  }

  /**
   * Install a prepared passage and show its bar numbers.
   * @param {object} song Catalog metadata.
   * @param {object} lesson Result of preparePassage.
   */
  function setPassageLesson(song, lesson) {
    const { first, last, repeat } = lesson.passage;
    activePhrase = OWN_PASSAGE;
    activePart = "right";
    activePassage = lesson.passage;
    selectedHands = ui.hands.value;
    preferences.hands = selectedHands;
    savePreferences(preferences);
    ui.phraseTitle.textContent = barRangeLabel(selectableBars[first], selectableBars[last]);
    ui.subtitle.textContent = repeat ? text("passage_repeating") : formatDuration(song.seconds) + " · " + text(song.author);
    setLesson(lesson);
    reset();
  }

  /** Apply the draft phrase or bars, hand and fingering preference together. */
  function applyPhrase() {
    const song = SONGS.find(/** Resolve the current score entry. */ entry => entry.id === selectedSongId);
    let passageLesson = null;
    if (song && draftPhrase === OWN_PASSAGE) {
      passageLesson = preparePassage(song, {
        first: Number(ui.passageFirst.value), last: Number(ui.passageLast.value), repeat: ui.passageRepeat.checked
      });
      if (!passageLesson) {
        ui.passageStatus.textContent = text("passage_empty");
        return;
      }
    }
    ui.phrasePicker.close();
    if (!song) return;
    if (selectedScore.fingering) {
      const currentFingering = preferences.fingering ?? "off";
      if (ui.phraseFingering.checked && currentFingering === "off") setFingering("all");
      if (!ui.phraseFingering.checked && currentFingering !== "off") setFingering("off");
    }
    if (passageLesson) {
      if (JSON.stringify(activePassage) !== JSON.stringify(passageLesson.passage)) setPassageLesson(song, passageLesson);
      return;
    }
    if (!readLesson()?.adaptive && activePhrase === draftPhrase && activePart === ui.phrasePart.value) return;
    activePassage = null;
    activePhrase = draftPhrase;
    activePart = ui.phrasePart.value;
    const phrase = activePhrase === "" ? null : selectedScore.practicePhrases[Number(activePhrase)];
    ui.phraseTitle.textContent = phrase?.title ?? text("whole_piece");
    setSongLesson(song, selectedScore, phrase);
  }

  /**
   * Prepare a bundled lesson, align its keyboard range and persist its selection.
   * @param {object} song Catalog metadata.
   * @param {object} score Parsed note tracks and arrangements.
   * @param {object} [phrase] Optional excerpt to practice instead of the full piece.
   */
  function setSongLesson(song, score, phrase) {
    const selection = {
      hands: ui.hands.value,
      phrase,
      phrasePart: activePart
    };
    const lesson = prepareScoreLesson(song, score, selection);
    if (song.courseId) lesson.course = song;
    lesson.sheetMusic = selectSheetMusic(score, selection);
    selectedSongId = song.id;
    selectedHands = ui.hands.value;
    preferences.song = song.id;
    preferences.hands = selectedHands;
    savePreferences(preferences);
    ui.title.textContent = text(song.title);
    ui.subtitle.textContent = formatDuration(song.seconds) + " · " + text(song.author);
    if (phrase) ui.subtitle.textContent = phraseInstruction(phrase);
    const arrangement = phrase ? ["phrase", activePhrase, activePart] : [selectedHands];
    lesson.recordKey = [song.id, ...arrangement];
    setLesson(lesson);
    reset();
  }

  /**
   * Return the instruction for the current hand selection within a phrase.
   * @param {object} phrase Practice excerpt with a default goal.
   * @returns {string} Instruction for the chosen hand step.
   */
  function phraseInstruction(phrase) {
    switch (activePart) {
      case "left":
        return text("phrase_bass_tip");
      case "both":
        return text("phrase_both_hands_tip");
      default:
        return phrase.goal;
    }
  }

  /** Render the matching catalog pieces in their difficulty groups. */
  function renderSongResults() {
    const query = normalizeSearchText(ui.songSearch.value.trim());
    ui.songResults.replaceChildren();
    for (const { level } of SONG_GROUPS) {
      const group = document.createElement("section");
      const heading = document.createElement("h3");
      heading.textContent = text(level);
      group.append(heading);
      for (const song of CATALOG_SONGS) {
        if (song.level !== level) continue;
        const title = text(song.title);
        const author = text(song.author);
        if (!normalizeSearchText(title + " " + author).includes(query)) continue;
        let detail = author;
        if (song.hasPhrases) detail += " · " + text("practice_phrases");
        if (ui.hands.value === "2" && !song.twoHands) detail += " · " + text("one_hand_only");
        group.append(makePickerRow(title, detail, song.id === selectedSongId,
          /** Close the picker and load the chosen score if it has changed. */ () => {
            ui.songPicker.close();
            if (song.id !== selectedSongId) useSong(song);
          }, formatDuration(song.seconds)));
      }
      if (group.childElementCount > 1) ui.songResults.append(group);
    }
    renderLocalResults(query);
    const hasResults = ui.songResults.childElementCount > 0;
    ui.songResults.hidden = !hasResults;
    ui.songResultStatus.hidden = hasResults;
  }

  /**
   * Add a searchable section for the user's locally imported pieces.
   * @param {string} query Normalized search query.
   */
  function renderLocalResults(query) {
    const group = document.createElement("section");
    const heading = document.createElement("h3");
    const ordered = [...localPieces].sort(
      /** Keep the user's library in the same title order as the bundled catalog. */
      (first, second) => titleOrder.compare(first.title, second.title));
    heading.textContent = text("my_music");
    group.append(heading);
    for (const piece of ordered) {
      if (!normalizeSearchText(piece.title + " " + piece.type).includes(query)) continue;
      const isSelected = selectedSongId === localPieceId(piece);
      const line = document.createElement("div");
      const remove = document.createElement("button");
      const duration = Number.isFinite(piece.seconds) ? formatDuration(piece.seconds) : "—";
      line.className = "local-music-row";
      line.dataset.localId = piece.id;
      remove.type = "button";
      remove.className = "library-remove";
      remove.append(makePickerIcon("trash"));
      const removeLabel = text("remove_named_piece", piece.title);
      remove.setAttribute("aria-label", removeLabel);
      remove.title = removeLabel;
      remove.addEventListener("click", /** Confirm and remove only this local copy. */ () => removeLocalPiece(piece, remove));
      line.append(remove, makePickerRow(piece.title + " · " + piece.type, "", isSelected,
        /** Load the saved piece without reopening the file picker. */ () => {
          ui.songPicker.close();
          if (!isSelected) useLocalPiece(piece, ui.hands.value);
        }, duration));
      group.append(line);
    }
    if (group.childElementCount > 1) ui.songResults.append(group);
  }

  /**
   * Remove a local copy after confirmation and load a bundled piece if needed.
   * @param {object} piece Stored entry to remove.
   * @param {HTMLButtonElement} button Action to disable during storage work.
   */
  async function removeLocalPiece(piece, button) {
    if (button.disabled || !window.confirm(text("remove_piece", piece.title))) return;
    button.disabled = true;
    ui.songResults.inert = true;
    try {
      await deleteLocalMusic(piece.id);
      localPieces = localPieces.filter(/** Retain the other imported files. */ entry => entry.id !== piece.id);
      if (selectedSongId === localPieceId(piece)) {
        preferences.song = "";
        savePreferences(preferences);
        await loadCompatibleSong("");
      }
      if (ui.songPicker.open) {
        renderSongResults();
        ui.songPickerTitle.focus({ preventScroll: true });
      }
    } catch {
      button.disabled = false;
      window.alert(text("piece_remove_error"));
    } finally {
      ui.songResults.inert = false;
    }
  }

  /** Resolve durations for imports stored before duration metadata was added. */
  async function readMissingDurations() {
    if (readingDurations) return;
    readingDurations = true;
    try {
      for (const piece of localPieces) {
        if (Number.isFinite(piece.seconds)) continue;
        try {
          const bytes = await piece.file.arrayBuffer();
          if (piece.type === "MIDI") piece.seconds = parseMidiScore(bytes).seconds;
          else piece.seconds = (await getContext().decodeAudioData(bytes)).duration;
        } catch {
          // A damaged file can still be removed even when its duration is unavailable.
        }
      }
    } finally {
      readingDurations = false;
    }
  }

  /**
   * Use a separate key namespace for saved files and bundled score IDs.
   * @param {object} piece Saved library entry.
   * @returns {string} Key for restoring the selection.
   */
  function localPieceId(piece) { return "local:" + piece.id; }

  /**
   * Decode an original file into a playable lesson.
   * @param {object} piece Library entry with original data and recognized MIME type.
   * @param {string} requestedMode Selected arrangement, if supported.
   * @returns {Promise<object>} Prepared lesson and its effective arrangement.
   */
  async function prepareLocalPiece(piece, requestedMode) {
    let hands = "1";
    let lesson;
    if (piece.type === "MIDI") {
      if (requestedMode === "full") hands = "full";
      const score = parseMidiScore(await piece.file.arrayBuffer());
      lesson = prepareScoreLesson({ seconds: score.seconds }, score, { hands });
    } else {
      lesson = await prepareRecordingLesson(piece.file, getContext());
    }
    if (!lesson) throw new Error("No playable notes");
    const recordId = await localMusicRecordId(piece.file);
    return { hands, lesson, recordId };
  }

  /**
   * Replace the current lesson and persist its library ID for the next launch.
   * @param {object} piece Saved library entry.
   * @param {object} prepared Lesson and effective hand mode.
   */
  function selectLocalPiece(piece, { hands, lesson, recordId }) {
    selectedSongId = localPieceId(piece);
    selectedHands = ui.hands.value = hands;
    preferences.song = selectedSongId;
    preferences.hands = hands;
    savePreferences(preferences);
    lesson.recordKey = [recordId ?? selectedSongId, hands];
    if (recordId) lesson.legacyRecordKey = [selectedSongId, hands];
    setLesson(lesson);
    ui.title.textContent = piece.title;
    ui.subtitle.textContent = text("my_music") + " · " + piece.type;
    showPhraseOptions();
    reset();
  }

  /**
   * Open a previously saved import and report decoding failures in the main view.
   * @param {object} piece Saved library entry.
   * @param {string} mode Requested arrangement, with a one-hand fallback.
   */
  function useLocalPiece(piece, mode) {
    return loadLesson(text("loading_piece"), /** Decode and open the stored file. */ async () => {
      try {
        selectLocalPiece(piece, await prepareLocalPiece(piece, mode));
      } catch {
        ui.hands.value = selectedHands;
        ui.status.textContent = text("this_saved_file_could_not_be_opened");
      }
    });
  }

  /**
   * Start the current piece in a supported hand mode or pick the first compatible piece.
   * @param {string} previous Preferred catalog ID, if one is available.
   */
  function loadCompatibleSong(previous) {
    const twoHands = ui.hands.value === "2";
    const available = SONGS.filter(/** Limit the fallback to compatible arrangements. */ song => !twoHands || song.twoHands);
    const current = available.find(/** Prefer the requested piece when compatible. */ song => song.id === previous);
    return useSong(current ?? available[0]);
  }

  ui.chooseSong.addEventListener("click", /** Open the catalog without resetting the current lesson. */ () => {
    pause();
    ui.songSearch.value = "";
    renderSongResults();
    ui.songPicker.showModal();
    const selected = ui.songResults.querySelector('[aria-pressed="true"]');
    if (selected) selected.scrollIntoView({ block: "nearest" });
    if (localPieces.some(/** Identify imports made before duration metadata was saved. */ piece => !Number.isFinite(piece.seconds))) {
      readMissingDurations().then(/** Update the list without replacing controls during interaction. */ () => {
        if (!ui.songPicker.open) return;
        for (const piece of localPieces) {
          if (!Number.isFinite(piece.seconds)) continue;
          const duration = ui.songResults.querySelector('[data-local-id="' + piece.id + '"] .library-duration');
          if (duration) duration.textContent = formatDuration(piece.seconds);
        }
      });
    }
  });
  ui.songSearch.addEventListener("input", renderSongResults);
  ui.choosePhrase.addEventListener("click", /** Open the phrase dialog with an editable copy of the selection. */ () => {
    pause();
    draftPhrase = activePhrase;
    ui.phrasePart.value = activePart;
    ui.passageFirst.value = String(activePassage?.first ?? 0);
    ui.passageLast.value = String(activePassage?.last ?? Math.min(1, selectableBars.length - 1));
    ui.passageRepeat.checked = activePassage?.repeat ?? true;
    ui.phraseFingeringControl.hidden = !selectedScore.fingering;
    ui.phraseFingering.checked = (preferences.fingering ?? "off") !== "off";
    renderPhrases();
    ui.phrasePicker.showModal();
  });
  for (const picker of [ui.passageFirst, ui.passageLast]) {
    picker.addEventListener("change", /** Keep the first bar at or before the last bar. */ () => keepBarOrder(picker));
  }
  ui.applyPhrase.addEventListener("click", applyPhrase);
  ui.hands.addEventListener("change", /** Apply a hand mode using the current song when possible. */ () => {
    const piece = localPieces.find(/** Find the current local file. */ entry => localPieceId(entry) === selectedSongId);
    if (piece) useLocalPiece(piece, ui.hands.value);
    else if (!changePassageHands()) loadCompatibleSong(selectedSongId);
  });
  ui.file.addEventListener("change", /** Validate and store the original file before using it. */ () => {
    const file = ui.file.files[0];
    if (!file) return;
    ui.file.value = "";
    ui.songPicker.close();
    const type = musicType(file.type);
    if (!type) {
      ui.status.textContent = text("the_file_has_no_recognised_mime_type_for");
      return;
    }
    const title = file.name.replace(/\.[^.]+$/, "") || file.name;
    const requestedMode = ui.hands.value;
    return loadLesson(text("importing_music"), /** Prepare, persist and select a new local piece. */ async () => {
      const entry = { title, type, file };
      let prepared;
      try {
        prepared = await prepareLocalPiece(entry, requestedMode);
      } catch {
        ui.status.textContent = text("this_file_could_not_be_read_or_contains");
        return;
      }
      try {
        entry.seconds = prepared.lesson.duration;
        entry.id = await saveLocalMusic(entry);
        localPieces.push(entry);
        selectLocalPiece(entry, prepared);
      } catch {
        ui.status.textContent = text("this_file_could_not_be_saved_locally");
      }
    });
  });

  /**
   * Keep the chosen bars when the learner switches to another supported hand mode.
   * @returns {boolean} Whether the passage was prepared with the new hand mode.
   */
  function changePassageHands() {
    if (!activePassage) return false;
    const song = SONGS.find(/** Resolve the current score entry. */ entry => entry.id === selectedSongId);
    if (!song || (ui.hands.value === "2" && !song.twoHands)) return false;
    const lesson = preparePassage(song, activePassage);
    if (!lesson) return false;
    setPassageLesson(song, lesson);
    return true;
  }

  /**
   * Restore the imported library before resolving the most recent selection.
   * Fall back to the bundled catalog if local storage is unavailable.
   */
  async function restoreLibrary() {
    try {
      localPieces = await listLocalMusic();
    } catch {
      localPieces = [];
    }
    const piece = localPieces.find(/** Find the last selected local file. */ entry => localPieceId(entry) === preferences.song);
    if (piece) {
      await useLocalPiece(piece, ui.hands.value);
      if (readLesson()) return;
    }
    loadCompatibleSong(savedSong?.id ?? "");
  }

  /**
   * Load the proposed transition, or the unchanged whole-piece exercise for a comparable retest.
   * @param {object} plan Selected transition and historical arrangement.
   * @param {boolean} focus Whether to use only the two measured bars.
   * @param {function(): void} applySettings Apply tempo, input and practice style after validation.
   * @returns {Promise<boolean>} Whether a playable lesson was installed.
   */
  async function openAdaptive(plan, focus, applySettings) {
    if (loading) return false;
    const source = plan.source;
    const song = SONGS.find(/** Look up only a bundled score. */ entry => entry.id === source.pieceId);
    const hands = { one: "1", two: "2", all: "full" }[source.handMode];
    if (!song || !hands || (hands === "2" && !song.twoHands)) return false;
    let installed = false;
    await loadLesson(text("loading_piece"), /** Validate the current score before applying settings. */ async () => {
      try {
        const score = await loadScore(song.id);
        const notation = selectSheetMusic(score, { hands });
        const excerpt = adaptiveScore(score, notation, plan);
        const lesson = focus
          ? prepareScoreLesson(song, { ...excerpt.score, seconds: excerpt.seconds }, { hands })
          : prepareScoreLesson(song, score, { hands });
        if (!lesson.notes.length) return;
        applySettings();
        ui.hands.value = hands;
        if (focus) {
          showPhraseOptions(score, !song.courseId);
          selectedSongId = song.id;
          selectedHands = hands;
          preferences.song = song.id;
          preferences.hands = hands;
          savePreferences(preferences);
          lesson.sheetMusic = excerpt.notation;
          lesson.practiceIdentity = [song.id, hands];
          lesson.adaptive = true;
          lesson.plan = plan;
          setLesson(lesson);
          ui.title.textContent = text(song.title);
          ui.subtitle.textContent = text("adaptive_bars", plan.lead[0], plan.target[0]);
          ui.phraseTitle.textContent = ui.subtitle.textContent;
          ui.choosePhrase.hidden = false;
          reset();
        } else {
          showPhraseOptions(score, !song.courseId);
          setSongLesson(song, score);
          readLesson().retest = plan;
        }
        installed = true;
      } catch {
        ui.status.textContent = text("adaptive_unavailable");
      }
    });
    return installed;
  }

  if (["1", "2", "full"].includes(preferences.hands)) ui.hands.value = preferences.hands;
  restoreLibrary();
  return { openAdaptive, openIntroExercise };

  /**
   * Open a course score using the same setup as a regular practice piece.
   * @param {string} id stable course exercise identifier
   * @returns {Promise<boolean|undefined>|undefined} result of installing the score if it exists
   */
  function openIntroExercise(id) {
    const song = INTRO_EXERCISES.find(/** Match the selected course exercise. */ entry => entry.id === id);
    if (song) {
      ui.hands.value = song.twoHands ? "2" : "1";
      // Chords need several notes per hand, which only the complete arrangement can ask for.
      if (song.allNotes) ui.hands.value = "full";
      return useSong(song);
    }
  }
}
