import { text } from "./translations.js";

/**
 * Register only in the exported app. The local development preview must never
 * be controlled by a cached build. Leave the current lesson running when a
 * replacement is ready and let the browser activate it after the last tab closes.
 */
export async function enableOfflinePractice() {
  const stamp = document.querySelector('meta[name="pianoles-updated"]');
  if (!stamp) return;
  const details = document.getElementById("aboutBuildId").parentElement;
  const status = document.createElement("span");
  details.append(document.createElement("br"), text("web_updated", stamp.content), status);
  if (!("serviceWorker" in navigator)) return;
  try {
    const registration = await navigator.serviceWorker.register("./worker.js", { updateViaCache: "none" });
    /** Reflect successful installation or a pending release without forcing a reload. */
    function refreshStatus() {
      if (!registration.active) return;
      const key = registration.waiting ? "web_upgrade" : "web_offline";
      status.replaceChildren(document.createElement("br"), text(key));
    }
    /** Observe the worker that is fetching and verifying the next offline copy. */
    function watchInstall() {
      registration.installing?.addEventListener("statechange", refreshStatus);
    }
    registration.addEventListener("updatefound", watchInstall);
    watchInstall();
    await navigator.serviceWorker.ready;
    refreshStatus();
  } catch {
    // Browsers may disable persistent storage. The online lesson still works.
  }
}
