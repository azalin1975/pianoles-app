const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Evaluate awards for repertoire, hand coordination, accuracy and ordered practice.
 * @param {object[]} attempts versioned practice history
 * @param {Array} records portable [score key, points] records without dates or timing
 * @param {Map<string, object>} catalog bundled pieces by stable ID
 * @param {Map<string, object>} rules shared thresholds and scale identifiers
 * @returns {Set<string>} awarded milestone identifiers
 */
export function additionalPracticeMilestones(attempts, records, catalog, rules) {
  const earned = new Set();
  const repertoire = new Set();
  const progress = new Map();
  const duo = rules.get("full-duet");
  const five = rules.get("five-pieces");
  const replay = rules.get("still-remembered");
  const linking = rules.get("link-phrases");
  const clean = rules.get("no-misses");
  const scales = rules.get("three-scales").pieces;

  /**
   * Check awards that need only a score from a full catalog piece.
   * @param {object} song bundled catalog piece
   * @param {string} hand saved hand mode
   * @param {number} points earned points
   * @param {number} maximum available points
   */
  function checkRepertoire(song, hand, points, maximum) {
    if (maximum <= 0) return;
    if (100 * points >= five.percent * maximum) repertoire.add(song.id);
    if (song.twoHands && hand === "two" && 100 * points >= duo.percent * maximum) earned.add(duo.id);
  }

  for (const [key, points] of records) {
    const song = catalog.get(key[0]);
    if (key.length !== 4 || !song || scales.includes(song.id)) continue;
    checkRepertoire(song, key[1] === "2" ? "two" : "", points, key[3]);
  }

  const ordered = [...attempts].sort(/** Sort by start, breaking ties by the portable attempt ID. */ (a, b) =>
    a.startedAt - b.startedAt || (a.id > b.id) - (a.id < b.id));
  for (const attempt of ordered) {
    const finished = attempt.status === "completed" && attempt.maximum > 0;
    const timing = attempt.timing;
    if (finished && attempt.mode === "continuous" && attempt.maximum >= clean.minimumNotes
      && timing?.assessed === attempt.maximum && timing.missed === 0 && timing.extra === 0) {
      earned.add(clean.id);
    }
    const song = catalog.get(attempt.pieceId);
    if (!song || scales.includes(song.id)) continue;
    const whole = attempt.phraseIndex == null && !attempt.adaptive;
    if (finished && whole) checkRepertoire(song, attempt.handMode, attempt.points, attempt.maximum);
    if (!Number.isSafeInteger(attempt.startedAt)) continue;
    if (!progress.has(song.id)) {
      progress.set(song.id, { lastEnd: null, returning: false, remembered: new Map(), phrases: new Map() });
    }
    const piece = progress.get(song.id);
    const end = Math.max(attempt.startedAt, attempt.updatedAt ?? attempt.startedAt);
    if (piece.lastEnd !== null && attempt.startedAt - piece.lastEnd >= replay.minimumDays * DAY_MS) piece.returning = true;
    piece.lastEnd = Math.max(piece.lastEnd ?? end, end);
    if (!finished) continue;

    const replayKey = JSON.stringify([attempt.handMode, attempt.tempo]);
    const silverReplay = whole && 100 * attempt.points >= replay.percent * attempt.maximum;
    if (piece.returning && silverReplay && piece.remembered.get(replayKey) <= attempt.startedAt) earned.add(replay.id);
    // An abandoned attempt is still practice, but only the first completed return decides the award.
    piece.returning = false;
    if (silverReplay) piece.remembered.set(replayKey, Math.min(piece.remembered.get(replayKey) ?? end, end));
    if (attempt.adaptive || 100 * attempt.points < linking.percent * attempt.maximum) continue;
    checkLinkedPhrases(attempt, song, piece.phrases, whole, end, earned, linking.id);
  }
  if (repertoire.size >= five.minimumPieces) earned.add(five.id);
  return earned;
}

/**
 * Check that an earlier pair of consecutive authored phrases matches the whole-piece arrangement.
 * Phrase mode stores explicit hands while the whole-track selector stores arrangement IDs.
 * @param {object} attempt completed attempt with at least the qualifying score
 * @param {object} song catalog information about available hands
 * @param {Map<string, Map<number, number>>} phrases earliest qualifying end times by tempo and hand
 * @param {boolean} whole whether the attempt used the complete arrangement
 * @param {number} end timestamp when the attempt ended
 * @param {Set<string>} earned awards found so far
 * @param {string} id phrase-linking badge identifier
 */
function checkLinkedPhrases(attempt, song, phrases, whole, end, earned, id) {
  if (!song.phraseLinks?.length) return;
  let hand = attempt.handMode;
  if (song.twoHands) {
    if (hand === "both") hand = "two";
    if (hand === "right" && song.rightMatchesSolo) hand = "one";
  } else if (["right", "left", "both"].includes(hand)) {
    hand = "one";
  }
  const key = JSON.stringify([hand, attempt.tempo]);
  if (whole) {
    const earlier = phrases.get(key);
    if (!earlier) return;
    for (const index of song.phraseLinks) {
      if (earlier.get(index) <= attempt.startedAt && earlier.get(index + 1) <= attempt.startedAt) {
        earned.add(id);
        return;
      }
    }
  } else if (Number.isSafeInteger(attempt.phraseIndex) && attempt.phraseIndex >= 0) {
    if (!phrases.has(key)) phrases.set(key, new Map());
    const earlier = phrases.get(key);
    earlier.set(attempt.phraseIndex, Math.min(earlier.get(attempt.phraseIndex) ?? end, end));
  }
}
