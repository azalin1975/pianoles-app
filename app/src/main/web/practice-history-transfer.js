import { backupSettings, backupMusic, MAX_BACKUP_BYTES, readBackupMusic, restoreBackupMusic, restoreBackupSettings, validateBackupSettings } from "./app-backup.js";
import { mergeBadges, openBadgeCollection, reconcilePracticeBadges, validateBadges } from "./badges.js";
import { INTRO_EXERCISES } from "./intro-lessons.js";
import { readIntroProgress, restoreIntroProgress, validateIntroProgress } from "./intro-progress.js";
import { recordRows, renderProgress, renderProgressReport } from "./practice-progress.js";
import { showHistoricalBadgeNotice } from "./badge-notices.js";
import { SONG_GROUPS } from "./song-catalog.js";
import { text } from "./translations.js";
import { listLocalMusic, localMusicRecordId } from "./local-music.js";
import { savePreferences } from "./preferences.js";

const FORMAT = "pianoles-practice-history";
const VERSION = 1;
const FULL_VERSION = 2;
const ID = /^(?:[a-f0-9]{32}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})$/;
const SCORE_PIECE = /^[a-z0-9][a-z0-9._:-]{0,127}$/;
const LEGACY_WEB_PIECE = /^local:\d+$/;
const SCORE_TEMPOS = [.25, .5, 1, 1.5, 2, 2.5];
const COUNTS = ["onTime", "early", "late", "missed", "assessed", "extra"];
const COUNTER_FIELDS = ["startedAt", "sessionStartedAt", "updatedAt", "activeMs", "points", "maximum"];

/**
 * Check the shape of saved measure or attack rows and their numeric units.
 * @param {unknown} rows Packed rows from a backup.
 * @param {number} width Expected number of columns.
 * @param {boolean} nullableOffset Whether the last column may represent a missed attack.
 * @returns {boolean} Whether all rows can be used by the timing analysis.
 */
function validRows(rows, width, nullableOffset = false) {
  return Array.isArray(rows) && rows.every(
    /** Verify one row without coercing imported strings. */ row =>
      Array.isArray(row) && row.length === width && row.every(
        /** Accept integer values and, in missed-note rows, the null offset. */
        (value, index) => Number.isSafeInteger(value) || (nullableOffset && index === width - 1 && value === null)));
}

/**
 * Validate a portable record key and its score using the same limits as Android.
 * @param {unknown} key Full-piece or phrase key followed by tempo and maximum.
 * @param {unknown} points Score earned on a completed attempt.
 * @returns {boolean} Whether the entry is a usable personal record.
 */
function validBestScore(key, points) {
  if (!Array.isArray(key) || (key.length !== 4 && key.length !== 6)) return false;
  const [piece, arrangement, phrase, hand] = key;
  const [tempo, maximum] = key.slice(-2);
  if (typeof piece !== "string" || !SCORE_PIECE.test(piece) || !SCORE_TEMPOS.includes(tempo)
    || !Number.isInteger(maximum) || maximum < 1 || maximum > 2147483647
    || !Number.isInteger(points) || points < 0 || points > maximum) return false;
  if (key.length === 4) return ["1", "2", "full"].includes(arrangement);
  return arrangement === "phrase" && Number.isInteger(phrase) && phrase >= 0 && phrase <= 2147483647
    && ["right", "left", "both"].includes(hand);
}

/**
 * Convert the saved score map to a platform-independent list of key and value pairs.
 * @param {object} scores Persisted local score map.
 * @returns {Promise<Array>} Valid score entries, including records that predate the attempt log.
 */
export async function exportBestScores(scores) {
  const records = new Map();
  let localPieces;
  const localIds = new Map();
  for (const [serialized, points] of Object.entries(scores)) {
    let key;
    try {
      key = JSON.parse(serialized);
    } catch {
      continue;
    }
    if (!validBestScore(key, points)) continue;
    if (LEGACY_WEB_PIECE.test(key[0])) {
      const legacyId = key[0];
      localPieces ??= await listLocalMusic();
      if (!localIds.has(legacyId)) {
        const piece = localPieces.find(/** Resolve this browser's original by its legacy ID. */ entry =>
          "local:" + entry.id === legacyId);
        localIds.set(legacyId, piece ? await localMusicRecordId(piece.file) : null);
      }
      const recordId = localIds.get(legacyId);
      if (!recordId) continue;
      key[0] = recordId;
    }
    const id = JSON.stringify(key);
    if (!records.has(id) || records.get(id)[1] < points) records.set(id, [key, points]);
  }
  return [...records.values()];
}

/**
 * Parse and validate a versioned portable practice-history file.
 * @param {string} json Backup document contents.
 * @returns {{attempts: object[], bestScores: Array}} Validated attempts and personal records.
 */
export function parsePracticeHistory(json) {
  const backup = JSON.parse(json);
  if (backup?.format !== FORMAT || ![VERSION, FULL_VERSION].includes(backup.version) || !Array.isArray(backup.attempts)) {
    throw new Error("Unsupported practice history backup");
  }
  const ids = new Set();
  for (const row of backup.attempts) {
    if (!row || row.schema !== VERSION || typeof row.id !== "string" || !ID.test(row.id) || ids.has(row.id)
      || typeof row.sessionId !== "string" || !ID.test(row.sessionId)
      || typeof row.title !== "string" || (row.pieceId !== null && typeof row.pieceId !== "string")
      || !["one", "two", "all", "right", "left", "both"].includes(row.handMode)
      || (row.phraseIndex !== null && (!Number.isSafeInteger(row.phraseIndex) || row.phraseIndex < 0))
      || (row.adaptive !== undefined && typeof row.adaptive !== "boolean")
      || !Number.isFinite(row.tempo) || row.tempo <= 0 || !["screen", "microphone", "midi"].includes(row.input)
      || !["guided", "continuous"].includes(row.mode) || !["completed", "aborted"].includes(row.status)
      || !COUNTER_FIELDS.every(/** Check stored timestamps, duration, and score. */ key => Number.isSafeInteger(row[key]) && row[key] >= 0)
      || row.points > row.maximum || !validRows(row.measures, 3)) throw new Error("Invalid practice attempt");
    const timing = row.timing;
    if (!timing || !COUNTS.every(/** Check all timing counters. */ key => Number.isSafeInteger(timing[key]) && timing[key] >= 0)
      || !validRows(timing.attacks, 3, true) || !validRows(timing.extraAttacks, 2)
      || (timing.guidedAttacks !== undefined && !validRows(timing.guidedAttacks, 3))) {
      throw new Error("Invalid practice timing");
    }
    ids.add(row.id);
  }
  const bestScores = backup.bestScores === undefined ? [] : backup.bestScores;
  const recordKeys = new Set();
  if (!Array.isArray(bestScores)) throw new Error("Invalid personal records");
  for (const entry of bestScores) {
    if (!Array.isArray(entry) || entry.length !== 2 || !validBestScore(entry[0], entry[1])
      || LEGACY_WEB_PIECE.test(entry[0][0])) {
      throw new Error("Invalid personal record");
    }
    const key = JSON.stringify(entry[0]);
    if (recordKeys.has(key)) throw new Error("Duplicate personal record");
    recordKeys.add(key);
  }
  if (backup.version === VERSION) return { attempts: backup.attempts, bestScores };
  const badges = backup.badges === undefined ? undefined : validateBadges(backup.badges);
  const lessonProgress = backup.lessonProgress === undefined ? undefined : validateIntroProgress(backup.lessonProgress);
  return { attempts: backup.attempts, bestScores, settings: validateBackupSettings(backup.settings),
    music: backup.music, badges, lessonProgress };
}

/**
 * Bind the quiet settings entry and its import/export dialog.
 * @param {object} ui Lesson controls indexed by element ID.
 * @param {object} history Practice history store.
 * @param {object} preferences Current lesson settings and personal records.
 * @param {function(): void} refreshBestScore Redraw the current lesson record after import.
 * @param {function(): void} pause Checkpoint any active exercise before exporting.
 * @param {function(object, number, boolean): Promise<boolean>} openAdaptive Load a proposed focus or retest.
 */
export function bindPracticeHistoryTransfer(ui, history, preferences, refreshBestScore, pause, openAdaptive) {
  let pending;
  let fileSelection = 0;
  let progressRequest = 0;
  let reviewedPlan = null;
  let pendingBadgeAwards;

  /**
   * Open the report, optionally keeping the just-retested transition selected.
   * @param {?object} [review] Previously selected adaptive exercise.
   */
  function open(review = null) {
    reviewedPlan = review;
    pendingBadgeAwards = undefined;
    pause();
    ++fileSelection;
    pending = undefined;
    ui.practiceDataFile.value = "";
    ui.practiceDataStatus.textContent = "";
    ui.practiceProgressContent.textContent = text("progress_loading");
    ui.practiceRecordsContent.textContent = text("progress_loading");
    ui.practiceData.showModal();
    void refreshProgress(true);
  }

  /**
   * Refresh the report and optionally announce badges found on opening it.
   * @param {boolean} announce whether to open the historical award notice
   */
  async function refreshProgress(announce = false) {
    const request = ++progressRequest;
    try {
      const [attempts, records] = await Promise.all([
        history.exportAttempts(), exportBestScores(preferences.bestScores)
      ]);
      if (request !== progressRequest || !ui.practiceData.open) return;
      const awards = reconcilePracticeBadges(attempts, records);
      const titles = new Map();
      for (const group of SONG_GROUPS) {
        for (const song of group.songs) titles.set(song.id, text(song.title));
      }
      for (const exercise of INTRO_EXERCISES) {
        const number = text("intro_lesson_number", exercise.courseNumber);
        titles.set(exercise.id, text("progress_lesson_title", number, text(exercise.title)));
      }
      renderProgressReport(ui.practiceProgressContent, attempts, titles, launch, reviewedPlan);
      renderProgress(ui.practiceRecordsContent, recordRows(attempts, records, titles));
      if (announce) pendingBadgeAwards = awards;
      showPendingBadgeNotice();
    } catch {
      if (request === progressRequest && ui.practiceData.open) {
        ui.practiceProgressContent.textContent = text("progress_unavailable");
        ui.practiceRecordsContent.textContent = text("progress_unavailable");
      }
    }
  }

  /** Report historical awards once the practice report is the only open dialog. */
  function showPendingBadgeNotice() {
    if (!pendingBadgeAwards || !ui.practiceData.open || document.querySelectorAll("dialog[open]").length !== 1) return;
    showHistoricalBadgeNotice(ui.badgeNotice, pendingBadgeAwards);
    pendingBadgeAwards = undefined;
  }

  for (const dialog of [ui.practiceRecords, ui.practiceBadges, ui.practiceImport]) {
    dialog.addEventListener("close", showPendingBadgeNotice);
  }

  /** Open the selected exercise, or show a recoverable error in the current panel. */
  async function launch(plan, tempo, focus, buttons) {
    for (const button of buttons) button.disabled = true;
    try {
      if (await openAdaptive(plan, tempo, focus)) {
        ui.practiceData.close();
      } else {
        ui.practiceDataStatus.textContent = text("adaptive_unavailable");
      }
    } finally {
      for (const button of buttons) button.disabled = false;
    }
  }

  /** Download a versioned JSON snapshot through the browser. */
  async function exportBackup() {
    pause();
    ui.exportPracticeData.disabled = true;
    try {
      const attempts = await history.exportAttempts();
      const bestScores = await exportBestScores(preferences.bestScores);
      const includeMusic = ui.includeBackupMusic.checked;
      const library = includeMusic || preferences.song?.startsWith("local:") ? await listLocalMusic() : [];
      const settings = await backupSettings(preferences, library);
      const data = { format: FORMAT, version: FULL_VERSION, attempts, bestScores, settings,
        badges: reconcilePracticeBadges(attempts, bestScores), lessonProgress: readIntroProgress() };
      if (includeMusic) data.music = await backupMusic(library);
      const file = new Blob([JSON.stringify(data)], { type: "application/json" });
      if (file.size > MAX_BACKUP_BYTES) throw new Error("Backup is too large");
      const url = URL.createObjectURL(file);
      const link = document.createElement("a");
      link.href = url;
      link.download = text("practice_data_file");
      document.body.append(link);
      try {
        link.click();
      } finally {
        link.remove();
        setTimeout(/** Release the download URL after the browser opens it. */ () => URL.revokeObjectURL(url), 1000);
      }
      ui.practiceDataStatus.textContent = text("backup_export_summary", attempts.length, bestScores.length, data.music?.length ?? 0);
    } catch {
      ui.practiceDataStatus.textContent = text("export_failed");
    } finally {
      ui.exportPracticeData.disabled = false;
    }
  }

  /** Validate the chosen file and show its preview or validation error in a separate dialog. */
  async function readBackup() {
    const file = ui.practiceDataFile.files[0];
    if (!file) return;
    ui.practiceDataFile.value = "";
    const selection = ++fileSelection;
    let backup;
    let message;
    try {
      if (file.size > MAX_BACKUP_BYTES) throw new Error("Backup is too large");
      backup = parsePracticeHistory(await file.text());
      if (backup.music !== undefined) backup.music = await readBackupMusic(backup.music);
      message = text("import_preview", backup.attempts.length, backup.bestScores.length);
      if (backup.settings) message += " " + text("backup_settings_preview", backup.music?.length ?? 0);
      if (backup.badges !== undefined) message += " " + text("backup_badges_preview", backup.badges.length);
      if (backup.lessonProgress !== undefined) {
        message += " " + text("backup_lessons_preview", Object.keys(backup.lessonProgress).length);
      }
    } catch {
      backup = undefined;
      message = text("invalid_practice_backup");
    }
    if (selection !== fileSelection || !ui.practiceData.open) return;
    pending = backup;
    ui.practiceImportStatus.textContent = message;
    ui.confirmPracticeImport.hidden = !backup;
    ui.confirmPracticeImport.disabled = false;
    ui.practiceImport.showModal();
  }

  /** Import the confirmed file and keep the outcome in the same dialog. */
  async function importBackup() {
    if (!pending) return;
    const { attempts, bestScores, settings, music, badges, lessonProgress } = pending;
    const selection = fileSelection;
    ui.confirmPracticeImport.disabled = true;
    try {
      const added = await history.importAttempts(attempts);
      const scores = { ...preferences.bestScores };
      let improved = 0;
      for (const [recordKey, points] of bestScores) {
        const key = JSON.stringify(recordKey);
        if (Number.isInteger(scores[key]) && scores[key] >= points) continue;
        scores[key] = points;
        improved++;
      }
      if (settings) {
        const song = await restoreBackupMusic(music ?? [], settings.song);
        restoreBackupSettings(settings, preferences, scores, song);
        if (lessonProgress) restoreIntroProgress(lessonProgress);
        if (badges) mergeBadges(badges);
        if (ui.practiceImport.open) {
          ui.practiceImport.addEventListener("close", /** Reinitialize the lesson with restored settings. */
            () => location.reload(), { once: true });
        } else {
          location.reload();
        }
      } else if (improved) {
        if (!savePreferences({ ...preferences, bestScores: scores })) throw new Error("Could not save personal records");
        preferences.bestScores = scores;
        refreshBestScore();
      }
      if (ui.practiceData.open) void refreshProgress(!settings);
      if (selection !== fileSelection || !ui.practiceImport.open) return;
      ui.practiceImportStatus.textContent = text("import_summary", added, attempts.length - added, improved);
      pending = undefined;
      ui.confirmPracticeImport.hidden = true;
    } catch {
      if (selection !== fileSelection || !ui.practiceImport.open) return;
      ui.practiceImportStatus.textContent = text("import_failed_try_again");
    } finally {
      if (selection === fileSelection) ui.confirmPracticeImport.disabled = false;
    }
  }

  ui.openPracticeRecords.addEventListener("click", /** Open the records without closing the selected exercise. */
    () => ui.practiceRecords.showModal());
  ui.openPracticeBadges.addEventListener("click", /** Refresh awards and open the badge collection. */
    () => openBadgeCollection(ui.practiceBadges, ui.practiceBadgeGrid,
      /** Reconcile local and restored evidence when the collection opens. */ async () => {
        const [attempts, records] = await Promise.all([history.exportAttempts(), exportBestScores(preferences.bestScores)]);
        return { awards: reconcilePracticeBadges(attempts, records), attempts, records };
      }));
  ui.showPracticeData.addEventListener("click", /** Open the general practice report. */ () => open());
  ui.exportPracticeData.addEventListener("click", exportBackup);
  ui.choosePracticeImport.addEventListener("click", /** Open the local file selector. */ () => ui.practiceDataFile.click());
  ui.practiceDataFile.addEventListener("change", readBackup);
  ui.confirmPracticeImport.addEventListener("click", importBackup);
  return open;
}
