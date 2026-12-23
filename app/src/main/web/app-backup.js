import { listLocalMusic, localMusicRecordId, saveLocalMusic } from "./local-music.js";
import { savePreferences } from "./preferences.js";

export const MAX_BACKUP_BYTES = 24 * 1024 * 1024;
const MAX_MUSIC_BYTES = 16 * 1024 * 1024;
const LANGUAGE_KEY = "pianoles.language";
const TOUR_KEY = "pianoles.tourSeen";
const HASH = /^local:sha256-[a-f0-9]{64}$/;
const SONG = /^[a-z0-9][a-z0-9-]{0,127}$/;
const MIME = { MP3: "audio/mpeg", WAV: "audio/wav", MIDI: "audio/midi" };
const FLAGS = ["countIn", "continuousPractice", "keyboardFocus", "noteLabels", "sheetMusicPreferred", "tourSeen"];
const CHANNELS = { backingVolume: [100, false], guideVolume: [100, false], metronomeVolume: [50, true] };

/** Capture settings in their portable form, resolving local selection through its original file. */
export async function backupSettings(preferences, library) {
  let song = preferences.song || null;
  if (song?.startsWith("local:")) {
    const piece = library.find(/** Match the current browser's library key. */ item => "local:" + item.id === song);
    song = piece ? await localMusicRecordId(piece.file) : null;
  } else if (song && !SONG.test(song)) {
    song = null;
  }
  const settings = {
    song,
    language: localStorage.getItem(LANGUAGE_KEY) ?? "system",
    tourSeen: localStorage.getItem(TOUR_KEY) === "true",
    hands: preferences.hands ?? "1",
    speed: Number(preferences.speed ?? 1),
    practiceInput: preferences.practiceInput === "keyboard" ? "screen" : preferences.practiceInput ?? "microphone",
    fingering: preferences.fingering ?? "off",
    countIn: preferences.countIn !== false,
    continuousPractice: preferences.continuousPractice === true,
    keyboardFocus: preferences.keyboardFocus === true,
    noteLabels: preferences.noteLabels !== false,
    visualBeatPulse: preferences.visualBeatPulse === true,
    notePrediction: preferences.notePrediction ?? preferences.noteLabels !== false,
    noteHighlight: preferences.noteHighlight ?? preferences.noteLabels !== false,
    sheetMusicPreferred: preferences.sheetMusicPreferred === true
  };
  for (const [channel, [volume, muted]] of Object.entries(CHANNELS)) {
    settings[channel] = preferences[channel] ?? { volume, muted };
  }
  return validateBackupSettings(settings);
}

/** Check that every portable setting can be applied on both platforms. */
export function validateBackupSettings(settings) {
  if (!settings || (settings.song !== null && (typeof settings.song !== "string"
    || (!SONG.test(settings.song) && !HASH.test(settings.song))))
    || !["system", "en", "nl", "de", "fr", "es"].includes(settings.language)
    || !["1", "2", "full"].includes(settings.hands) || ![.25, .5, 1, 1.5, 2, 2.5].includes(settings.speed)
    || !["microphone", "screen", "midi"].includes(settings.practiceInput)
    || !["off", "key", "all"].includes(settings.fingering)) throw new Error("Invalid backup settings");
  for (const flag of FLAGS) {
    if (typeof settings[flag] !== "boolean") throw new Error("Invalid backup setting flag");
  }
  for (const channel of Object.keys(CHANNELS)) {
    const value = settings[channel];
    if (!value || !Number.isInteger(value.volume) || value.volume < 0 || value.volume > 100
      || typeof value.muted !== "boolean") throw new Error("Invalid backup mixer setting");
  }
  const { song, language, hands, speed, practiceInput, fingering } = settings;
  const portable = { song, language, hands, speed, practiceInput, fingering };
  const optionalFlags = { visualBeatPulse: false, notePrediction: settings.noteLabels, noteHighlight: settings.noteLabels };
  for (const [flag, fallback] of Object.entries(optionalFlags)) {
    if (Object.hasOwn(settings, flag) && typeof settings[flag] !== "boolean") {
      throw new Error("Invalid optional backup setting flag");
    }
    portable[flag] = settings[flag] ?? fallback;
  }
  for (const flag of FLAGS) portable[flag] = settings[flag];
  for (const channel of Object.keys(CHANNELS)) {
    const { volume, muted } = settings[channel];
    portable[channel] = { volume, muted };
  }
  return portable;
}

/** Encode originals, counting bytes before allocation and retaining their portable record identifiers. */
export async function backupMusic(library) {
  const music = [];
  let total = 0;
  for (const piece of library) {
    total += piece.file.size;
    if (total > MAX_MUSIC_BYTES) throw new Error("Music backup is too large");
    const id = await localMusicRecordId(piece.file);
    if (!id) throw new Error("Could not identify original music");
    const bytes = new Uint8Array(await piece.file.arrayBuffer());
    let binary = "";
    for (let offset = 0; offset < bytes.length; offset += 8192) {
      binary += String.fromCharCode(...bytes.subarray(offset, offset + 8192));
    }
    music.push({ id, title: piece.title, type: piece.type, seconds: piece.seconds ?? null, data: btoa(binary) });
  }
  return music;
}

/** Validate and decode every original before the confirmation dialog can be shown. */
export async function readBackupMusic(music) {
  if (!Array.isArray(music)) throw new Error("Invalid backup library");
  const entries = [];
  let total = 0;
  for (const entry of music) {
    if (!entry || typeof entry.id !== "string" || !HASH.test(entry.id)
      || typeof entry.title !== "string" || !entry.title.trim() || !Object.hasOwn(MIME, entry.type)
      || (entry.seconds !== null && (!Number.isFinite(entry.seconds) || entry.seconds <= 0))
      || typeof entry.data !== "string" || entry.data.length % 4 !== 0) throw new Error("Invalid backup original");
    const binary = atob(entry.data);
    total += binary.length;
    if (!binary.length || total > MAX_MUSIC_BYTES || btoa(binary) !== entry.data) throw new Error("Invalid backup music size or encoding");
    const bytes = Uint8Array.from(binary, /** Recover the original byte from base64 decoding. */ char => char.charCodeAt(0));
    const file = new Blob([bytes], { type: MIME[entry.type] });
    if (await localMusicRecordId(file) !== entry.id) throw new Error("Backup music checksum mismatch");
    entries.push({ id: entry.id, title: entry.title, type: entry.type, seconds: entry.seconds ?? undefined, file });
  }
  return entries;
}

/** Add missing originals without replacing the existing library and resolve any saved selection. */
export async function restoreBackupMusic(entries, selected) {
  if (!entries.length && !HASH.test(selected ?? "")) return selected;
  const originals = new Map();
  const selections = new Map();
  for (const piece of await listLocalMusic()) {
    const id = await localMusicRecordId(piece.file);
    originals.set(JSON.stringify([id, piece.title, piece.type]), piece.id);
    selections.set(id, piece.id);
  }
  for (const { id, title, type, seconds, file } of entries) {
    const key = JSON.stringify([id, title, type]);
    if (originals.has(key)) continue;
    const localId = await saveLocalMusic({ title, type, seconds, file });
    originals.set(key, localId);
    selections.set(id, localId);
  }
  if (!HASH.test(selected ?? "")) return selected;
  return selections.has(selected) ? "local:" + selections.get(selected) : null;
}

/** Publish restored preferences with merged scores, preserving the current selection if unavailable. */
export function restoreBackupSettings(settings, preferences, scores, song) {
  const { language, tourSeen, ...portable } = settings;
  const practiceInput = settings.practiceInput === "screen" ? "keyboard" : settings.practiceInput;
  const next = {
    ...preferences, ...portable, practiceInput, speed: String(settings.speed),
    song: song ?? preferences.song, bestScores: scores
  };
  const oldLanguage = localStorage.getItem(LANGUAGE_KEY);
  const oldTour = localStorage.getItem(TOUR_KEY);
  try {
    localStorage.setItem(LANGUAGE_KEY, language);
    localStorage.setItem(TOUR_KEY, String(tourSeen));
    if (!savePreferences(next)) throw new Error("Could not save restored settings");
  } catch (error) {
    if (oldLanguage === null) localStorage.removeItem(LANGUAGE_KEY);
    else localStorage.setItem(LANGUAGE_KEY, oldLanguage);
    if (oldTour === null) localStorage.removeItem(TOUR_KEY);
    else localStorage.setItem(TOUR_KEY, oldTour);
    throw error;
  }
  Object.assign(preferences, next);
}
