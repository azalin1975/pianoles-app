const AUDIO_START_TIMEOUT_MS = 3000;

/**
 * Unlock Web Audio during the current input gesture, including on WebKit.
 * A silent one-frame source starts synchronously before any awaited work.
 * @param {AudioContext} audio Shared context used by the lesson.
 * @returns {Promise<void>} Resolves when audio is usable, or rejects after a short delay.
 */
export async function resumeLessonAudio(audio) {
  if (audio.state === "running") return;
  let timeout;
  let source;
  try {
    const resumed = audio.resume();
    if (audio.state === "suspended" || audio.state === "interrupted") {
      source = audio.createBufferSource();
      source.buffer = audio.createBuffer(1, 1, audio.sampleRate);
      source.connect(audio.destination);
      source.start();
    }
    const deadline = new Promise(/** Bound a browser resume that never settles. */ (_resolve, reject) => {
      timeout = setTimeout(/** Fail startup so the transport can be retried. */ () => {
        reject(new Error("audio-start-timeout"));
      }, AUDIO_START_TIMEOUT_MS);
    });
    await Promise.race([resumed, deadline]);
  } finally {
    clearTimeout(timeout);
    source?.disconnect();
  }
}
