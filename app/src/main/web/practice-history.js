const CHECKPOINT_MS = 10000;
const DATABASE = "pianoles.practice-history";
const STORE = "attempts";

/** Save one record per attempt locally and group attempts by the running session. */
export class PracticeHistory {
  #sessionId = identity();
  #sessionStartedAt;
  #attempt = null;
  #activeSince = null;
  #nextCheckpoint = 0;
  #database;
  #opening;
  #snapshot;

  /**
   * Bind the current lesson's numeric score snapshot.
   * @param {function(boolean): object} snapshot Returns result data for the current attempt.
   */
  constructor(snapshot) {
    this.#snapshot = snapshot;
  }

  /**
   * Start or resume a practice attempt after permission and count-in.
   * @param {object} lesson Stable piece, arrangement, tempo, input and measure metadata.
   */
  resume(lesson) {
    if (this.#activeSince !== null) return;
    if (!this.#attempt) {
      const startedAt = Date.now();
      this.#sessionStartedAt ??= startedAt;
      this.#attempt = {
        schema: 1, id: identity(), sessionId: this.#sessionId,
        startedAt, sessionStartedAt: this.#sessionStartedAt, activeMs: 0, ...lesson
      };
    }
    this.#activeSince = performance.now();
    this.#save("aborted");
  }

  /** Periodically persist an unfinished attempt so a shutdown retains earlier progress. */
  checkpoint() {
    if (this.#activeSince !== null && performance.now() >= this.#nextCheckpoint) this.#save("aborted");
  }

  /** Freeze active time and persist progress while leaving the attempt resumable. */
  pause() {
    if (this.#activeSince === null) return;
    this.#attempt.activeMs += performance.now() - this.#activeSince;
    this.#activeSince = null;
    this.#save("aborted");
  }

  /**
   * Save the final state and release the current attempt.
   * @param {boolean} completed Whether the user reached the end.
   * @returns {string|undefined} identifier of the finished attempt, if one existed
   */
  finish(completed = false) {
    if (!this.#attempt) return;
    const id = this.#attempt.id;
    this.#save(completed ? "completed" : "aborted");
    this.#activeSince = null;
    this.#attempt = null;
    return id;
  }

  /** Read all committed attempts for a portable backup. */
  async exportAttempts() {
    const database = await this.#open();
    if (!database) throw new Error("Practice history is unavailable");
    return new Promise(/** Read a consistent snapshot of the local store. */ (resolve, reject) => {
      const request = database.transaction(STORE).objectStore(STORE).getAll();
      request.onsuccess = /** Return the persisted attempts. */ () => resolve(request.result);
      request.onerror = /** Report a storage read failure. */ () => reject(request.error);
    });
  }

  /**
   * Add validated backup records while preserving any existing attempt.
   * @param {object[]} attempts Validated records with unique identifiers.
   * @returns {Promise<number>} Number of added records.
   */
  async importAttempts(attempts) {
    const database = await this.#open();
    if (!database) throw new Error("Practice history is unavailable");
    return new Promise(/** Merge the whole backup in one transaction. */ (resolve, reject) => {
      const transaction = database.transaction(STORE, "readwrite");
      const store = transaction.objectStore(STORE);
      let added = 0;
      transaction.oncomplete = /** Report only committed imports. */ () => resolve(added);
      transaction.onabort = /** Report a failed or rolled-back import. */ () => reject(transaction.error);
      for (const attempt of attempts) {
        const lookup = store.getKey(attempt.id);
        lookup.onsuccess = /** Add the record if this attempt is new to this device. */ () => {
          if (lookup.result !== undefined) return;
          store.add(attempt);
          added++;
        };
      }
    });
  }

  /**
   * Capture an immutable checkpoint before the controller changes its lesson.
   * @param {"completed"|"aborted"} status State to restore if practice stops here.
   */
  #save(status) {
    const now = performance.now();
    const active = this.#activeSince === null ? 0 : now - this.#activeSince;
    const row = {
      ...this.#attempt, status, updatedAt: Date.now(), activeMs: Math.round(this.#attempt.activeMs + active),
      ...this.#snapshot(status === "completed")
    };
    this.#nextCheckpoint = now + CHECKPOINT_MS;
    if (this.#database) this.#write(this.#database, row);
    else this.#open().then(/** Write the queued checkpoint in request order. */ database => {
      if (database) this.#write(database, row);
    });
  }

  /**
   * Open the local database and create its attempt store once.
   * @returns {Promise<IDBDatabase|null>} Database, or null when browser storage is unavailable.
   */
  #open() {
    this.#opening ??= new Promise(/** Resolve once the versioned attempt store is ready. */ resolve => {
      try {
        const request = indexedDB.open(DATABASE, 1);
        request.onupgradeneeded = /** Create the attempt store for a fresh installation. */ () => {
          request.result.createObjectStore(STORE, { keyPath: "id" });
        };
        request.onerror = /** Leave practice available when history storage is denied. */ () => resolve(null);
        request.onsuccess = /** Retain the open connection for lifecycle checkpoints. */ () => {
          this.#database = request.result;
          resolve(this.#database);
        };
      } catch {
        resolve(null);
      }
    });
    return this.#opening;
  }

  /**
   * Replace one attempt atomically without rewriting prior practice.
   * @param {IDBDatabase} database Open history connection.
   * @param {object} row Immutable record for this checkpoint.
   */
  #write(database, row) {
    try {
      const transaction = database.transaction(STORE, "readwrite");
      transaction.objectStore(STORE).put(row);
      transaction.commit?.();
    } catch {
      // Browser storage can be unavailable without preventing the lesson.
    }
  }
}

/** Return a unique identifier without requiring a secure web origin. */
function identity() {
  return Array.from(crypto.getRandomValues(new Uint32Array(4)),
    /** Pad each random word to keep the identifier unambiguous. */ word => word.toString(16).padStart(8, "0")).join("");
}
