// The exporter injects the release-specific cache key and file hashes.
// A staging failure must leave the previous version and user data intact.
const PREFIX = "pianoles:" + self.registration.scope;
const CACHE = PREFIX + BUILD_HASH;
const ROOT = new URL(self.registration.scope);

/** Verify every response before activation, including when a CDN serves mixed releases. */
async function installRelease() {
  const cache = await caches.open(CACHE);
  const files = Object.entries(BUILD_FILES);
  // Limit concurrent requests and memory use on mobile connections.
  for (let start = 0; start < files.length; start += 6) {
    await Promise.all(files.slice(start, start + 6).map(cacheVerifiedFile));
  }

  /** Cache one public asset only if its bytes match the exported SHA-256. */
  async function cacheVerifiedFile([path, expected]) {
    const url = new URL(path, ROOT);
    const response = await fetch(url, { cache: "reload", redirect: "error" });
    if (!response.ok) throw new Error("Missing file: " + path);
    const bytes = await response.clone().arrayBuffer();
    const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
    if (btoa(String.fromCharCode(...digest)) !== expected) throw new Error("Unexpected content: " + path);
    await cache.put(url, response);
  }
}

/** Remove obsolete caches for this app only after a complete installation. */
async function activateRelease() {
  for (const name of await caches.keys()) {
    if (name.startsWith(PREFIX) && name !== CACHE) await caches.delete(name);
  }
  await self.clients.claim();
}

/** Serve verified files, including the byte ranges requested by mobile audio players. */
async function serveFile(request, path) {
  const cache = await caches.open(CACHE);
  const response = await cache.match(new URL(path, ROOT));
  if (!response) return fetch(request);
  const range = request.headers.get("Range");
  if (!range) return response;
  const match = /^bytes=(\d+)-(\d*)$/.exec(range);
  if (!match) return response;
  const blob = await response.blob();
  const start = Number(match[1]);
  const end = match[2] ? Math.min(Number(match[2]), blob.size - 1) : blob.size - 1;
  if (start > end) return new Response(null, { status: 416, headers: { "Content-Range": "bytes */" + blob.size } });
  return new Response(blob.slice(start, end + 1, blob.type), {
    status: 206,
    headers: { "Accept-Ranges": "bytes", "Content-Length": String(end - start + 1),
      "Content-Range": "bytes " + start + "-" + end + "/" + blob.size }
  });
}

self.addEventListener("install", /** Wait until the entire release is available. */ event => {
  event.waitUntil(installRelease());
});
self.addEventListener("activate", /** Retire the last release once no lesson uses it. */ event => {
  event.waitUntil(activateRelease());
});
self.addEventListener("fetch", /** Ignore other sites, user imports and paths outside this build. */ event => {
  const url = new URL(event.request.url);
  if (event.request.method !== "GET" || url.origin !== ROOT.origin || !url.pathname.startsWith(ROOT.pathname)) return;
  const path = url.pathname.slice(ROOT.pathname.length) || "index.html";
  if (Object.hasOwn(BUILD_FILES, path)) event.respondWith(serveFile(event.request, path));
});
