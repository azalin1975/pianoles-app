"use strict";

const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { createServer } = require("node:http");
const { once } = require("node:events");
const path = require("node:path");
const test = require("node:test");
const { chromium } = require("playwright-core");

const PREFIX = "/pianoles-public/app/";
const TYPES = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css",
  ".json": "application/json", ".webmanifest": "application/manifest+json", ".png": "image/png",
  ".webp": "image/webp", ".otf": "font/otf", ".wav": "audio/wav" };
const SITE = path.resolve(process.argv[2]);
const VERSION = readFileSync(path.join(__dirname, "../VERSION"), "utf8").trim();

test("public installation survives an offline lesson and an update", { timeout: 60000 },
  /** Serve the exact export at the Pages path and simulate a new worker without editing the checkout. */
  async () => {
    let revision = 1;
    let browser;
    const errors = [];
    const server = createServer(/** Serve only files below the public app directory. */ (request, response) => {
      const url = new URL(request.url, "http://localhost");
      if (!url.pathname.startsWith(PREFIX)) return response.writeHead(404).end();
      const file = url.pathname.slice(PREFIX.length) || "index.html";
      try {
        let data = readFileSync(path.join(SITE, "app", file));
        if (file === "worker.js" && revision === 2) {
          data = data.toString().replace('const BUILD_HASH = "', 'const BUILD_HASH = "updated-');
        }
        response.writeHead(200, { "Content-Type": TYPES[path.extname(file)] ?? "text/plain" }).end(data);
      } catch {
        response.writeHead(404).end();
      }
    });
    try {
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      const url = "http://127.0.0.1:" + server.address().port + PREFIX;
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const context = await browser.newContext({ locale: "nl-NL", viewport: { width: 390, height: 844 } });
      const page = await context.newPage();
      page.on("pageerror", /** Keep unexpected application errors for the final assertion. */ error => errors.push(error.message));
      await page.goto(url);
      await page.getByRole("button", { name: "Overslaan", exact: true }).click();
      await page.click('#introInvitation button[value="later"]');
      await page.waitForFunction(/** Wait for the verified offline cache. */ () => navigator.serviceWorker.controller);
      await context.setOffline(true);
      await page.reload();
      await page.click("#musicToggle");
      await page.click("#showAbout");
      assert.equal(await page.innerText("#aboutVersion"), "v" + VERSION);
      assert.match(await page.innerText("#about"), /Offline oefenen is beschikbaar/);
      await page.locator("#about button").click();
      const results = await page.evaluate(/** Check every offline score, licence and a partial audio response. */ async () => {
        const cache = await caches.open((await caches.keys())[0]);
        const scores = (await cache.keys()).filter(/** Select only catalog scores. */ request => request.url.includes("/songs/"));
        for (const request of scores) {
          const score = await (await fetch(request.url)).json();
          if (Object.keys(score.musicCredits.attribution).length !== 5) throw Error(request.url);
          if (score.source && !score.license) throw Error(request.url);
        }
        const audio = await fetch("intro/example-duet-a.wav", { headers: { Range: "bytes=0-9" } });
        return [scores.length, audio.status, (await audio.arrayBuffer()).byteLength];
      });
      const catalog = JSON.parse(readFileSync(path.join(__dirname, "../app/src/main/assets/song-catalog.json")));
      assert.deepEqual(results, [catalog.flatMap(/** Count the published catalog. */ level => level.songs).length, 206, 10]);
      await page.reload();
      await page.click("#musicToggle");
      await page.click("#screenInput");
      await page.click("#openIntroLessons");
      await page.locator("#introLessons").getByRole("button", { name: "Start les" }).click();
      await page.getByRole("heading", { name: "Zit ontspannen" }).waitFor();
      await page.locator("#introLessons").getByRole("button", { name: "Verder", exact: true }).click();
      await page.waitForFunction(/** Confirm that the lesson image works offline. */ () =>
        document.querySelector('#introBody img[src$="feet.webp"]')?.naturalWidth > 0);
      const progress = await page.evaluate(/** Read actual saved lesson progress. */ () => localStorage.getItem("pianoles.intro-lessons"));
      assert.ok(progress);
      await context.setOffline(false);
      revision++;
      await page.evaluate(/** Trigger a browser check while the lesson remains open. */ async () => {
        const registration = await navigator.serviceWorker.ready;
        await registration.update();
      });
      await page.waitForFunction(/** A pending update must never reload an active lesson. */ () =>
        document.querySelector("#about").textContent.includes("Update beschikbaar"));
      assert.ok(await page.locator("#introLessons").isVisible());
      await page.close();
      const next = await context.newPage();
      await next.goto(url);
      await next.waitForFunction(/** Wait for activation to retire the previous release. */ async () =>
        (await caches.keys()).some(/** Find the new release cache. */ name => name.includes("updated-")));
      assert.equal(await next.evaluate(/** Read the same saved lesson after activation. */ () =>
        localStorage.getItem("pianoles.intro-lessons")), progress);
      assert.deepEqual(errors, []);
    } finally {
      await browser?.close();
      server.close();
    }
  });
