const DATABASE = "pianoles.localMusic";
const STORE = "pieces";
const TYPES = new Map([
  ["audio/mpeg", "MP3"], ["audio/mp3", "MP3"], ["audio/x-mp3", "MP3"],
  ["audio/wav", "WAV"], ["audio/wave", "WAV"], ["audio/x-wav", "WAV"], ["audio/vnd.wave", "WAV"],
  ["audio/midi", "MIDI"], ["audio/mid", "MIDI"], ["audio/x-midi", "MIDI"],
  ["audio/sp-midi", "MIDI"], ["application/x-midi", "MIDI"]
]);

/**
 * Resolve a supported type using the MIME value supplied by the browser.
 * @param {string} mime File media type.
 * @returns {string|undefined} Display type, or undefined for an unrecognized MIME value.
 */
export function musicType(mime) {
  return TYPES.get(mime.split(";")[0].trim().toLowerCase());
}

/**
 * Run an IndexedDB request and resolve only once the transaction commits.
 * @param {string} mode Transaction access mode.
 * @param {function(IDBObjectStore): IDBRequest} operation Store operation.
 * @returns {Promise<*>} Committed request result.
 */
function accessMusic(mode, operation) {
  return new Promise(/** Open local storage and report database and transaction failures. */ (resolve, reject) => {
    const open = indexedDB.open(DATABASE, 1);
    open.onupgradeneeded = /** Create the library on first use. */ () => {
      open.result.createObjectStore(STORE, { keyPath: "id", autoIncrement: true });
    };
    open.onerror = /** Forward database errors. */ () => reject(open.error);
    open.onsuccess = /** Run the request in the open database. */ () => {
      const database = open.result;
      const transaction = database.transaction(STORE, mode);
      const request = operation(transaction.objectStore(STORE));
      transaction.oncomplete = /** Close the database after a committed operation. */ () => {
        database.close();
        resolve(request.result);
      };
      transaction.onabort = /** Close the database after an unsuccessful operation. */ () => {
        database.close();
        reject(transaction.error ?? request.error);
      };
    };
  });
}

/** @returns {Promise<object[]>} Imported pieces and their original local files. */
export function listLocalMusic() {
  return accessMusic("readonly", /** Read all saved pieces. */ store => store.getAll());
}

/**
 * Save a validated import locally, including its original contents.
 * @param {object} piece Title, type and original file.
 * @returns {Promise<number>} Assigned library ID.
 */
export function saveLocalMusic(piece) {
  return accessMusic("readwrite", /** Insert the new piece. */ store => store.add(piece));
}

/**
 * Remove one original from the private library in a committed transaction.
 * @param {number} id Stored music ID.
 * @returns {Promise<void>} Resolves after the deletion is committed.
 */
export function deleteLocalMusic(id) {
  return accessMusic("readwrite", /** Delete the file and its metadata together. */ store => store.delete(id));
}


/**
 * Identify the same original on another installation without exporting the original.
 * @param {Blob} file Saved music file.
 * @returns {Promise<string|null>} Content-derived record ID, or null without digest support.
 */
export async function localMusicRecordId(file) {
  if (!globalThis.crypto?.subtle) return null;
  const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
  const hex = Array.from(new Uint8Array(digest),
    /** Encode one byte of the digest. */ byte => byte.toString(16).padStart(2, "0")).join("");
  return "local:sha256-" + hex;
}
