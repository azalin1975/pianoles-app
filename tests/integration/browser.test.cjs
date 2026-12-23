"use strict";

const assert = require("node:assert/strict");
const { execFileSync } = require("node:child_process");
const { once } = require("node:events");
const { mkdtempSync, rmSync } = require("node:fs");
const { readFile } = require("node:fs/promises");
const { createServer } = require("node:http");
const { tmpdir } = require("node:os");
const path = require("node:path");
const test = require("node:test");
const { chromium } = require("playwright-core");

const PROJECT = path.resolve(__dirname, "../..");
const ASSETS = path.join(PROJECT, "app/src/main/assets");
const TYPES = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".otf": "font/otf", ".webp": "image/webp", ".wav": "audio/wav" };

/**
 * Serve only the lesson assets needed for the browser integration test.
 * @param {string} bundle Path to the generated JavaScript bundle.
 * @returns {import("node:http").Server} Unbound loopback test server.
 */
function createLessonServer(bundle) {
  return createServer(/** Send the matching local asset or a 404 response. */ async (request, response) => {
    const pathname = new URL(request.url, "http://127.0.0.1").pathname;
    const asset = pathname === "/" ? "/index.html" : pathname;
    const type = TYPES[path.extname(asset)];
    if (!type || !/^\/(index\.html|style\.css|app\.min\.js|songs\/[a-z0-9-]+\.json|intro\/[a-z0-9-]+\.(json|webp|wav)|fonts\/Bravura\.otf)$/.test(asset)) {
      response.writeHead(404).end();
      return;
    }
    try {
      const bytes = await readFile(asset === "/app.min.js" ? bundle : path.join(ASSETS, asset.slice(1)));
      response.writeHead(200, { "Content-Type": type }).end(bytes);
    } catch {
      response.writeHead(404).end();
    }
  });
}

test("a browser can practice, listen, track progress and restore a backup", { timeout: 60000 },
  /** Exercise the real lesson UI using the production web bundle. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-browser-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    const errors = [];
    let browser;

    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const origin = "http://127.0.0.1:" + server.address().port;
      for (const [locale, language, welcome, skip, menuLabel, languageTitle] of [
        ["fr-CA", "fr", "Bienvenue dans PianoLes", "Passer", "Menu", "Langue"],
        ["es-MX", "es", "Te damos la bienvenida a PianoLes", "Omitir", "Menú", "Idioma"],
        ["de-AT", "de", "Willkommen bei PianoLes", "Überspringen", "Menü", "Sprache"]
      ]) {
        const localizedPage = await browser.newPage({ locale });
        await localizedPage.goto(origin);
        await localizedPage.getByRole("heading", { name: welcome, exact: true }).waitFor();
        assert.equal(await localizedPage.locator("html").getAttribute("lang"), language);
        await localizedPage.getByRole("button", { name: skip, exact: true }).click();
        await localizedPage.locator('#introInvitation button[value="later"]').click();
        const menu = localizedPage.getByRole("button", { name: menuLabel, exact: true });
        assert.equal(await menu.getAttribute("aria-expanded"), "false");
        const lesson = await localizedPage.locator("#lesson").boundingBox();
        await menu.click();
        assert.equal(await menu.getAttribute("aria-expanded"), "true");
        assert.deepEqual(await localizedPage.locator("#lesson").boundingBox(), lesson);
        await localizedPage.locator("#closeSettings").click();
        await localizedPage.locator('#musicToggle[aria-expanded="false"]').waitFor();
        await menu.click();
        await localizedPage.locator("#languagePreference").click();
        const languages = localizedPage.getByRole("dialog", { name: languageTitle, exact: true });
        await languages.getByRole("button", { name: "Français", exact: true }).waitFor();
        await languages.getByRole("button", { name: "Español", exact: true }).waitFor();
        await languages.getByRole("button", { name: "Deutsch", exact: true }).waitFor();
        await localizedPage.close();
      }

      const fallbackPage = await browser.newPage({ locale: "it-IT" });
      await fallbackPage.goto(origin);
      await fallbackPage.getByRole("heading", { name: "Welcome to PianoLes" }).waitFor();
      assert.equal(await fallbackPage.locator("html").getAttribute("lang"), "en");
      await fallbackPage.getByRole("button", { name: "Skip", exact: true }).click();
      await fallbackPage.locator('#introInvitation button[value="later"]').click();
      await fallbackPage.locator("#chooseSong").click();
      const catalogueInEnglish = fallbackPage.getByRole("dialog", { name: "Choose a piece" });
      await catalogueInEnglish.getByRole("button", { name: /Frère Jacques/ }).click();
      await fallbackPage.getByRole("heading", { name: "Frère Jacques", exact: true }).waitFor();
      await fallbackPage.locator("#choosePhrase").click();
      const phrasePickerInEnglish = fallbackPage.getByRole("dialog", { name: "Choose a section to practise" });
      await phrasePickerInEnglish.getByText("Practise the C–D–E–C movement with a relaxed hand.").waitFor();
      await phrasePickerInEnglish.getByRole("button", { name: "Cancel" }).click();
      await fallbackPage.route("**/songs/vader-jacob.json", /** Simulate a stale score containing Dutch literals. */ async route => {
        const response = await route.fetch();
        const score = await response.json();
        const phrase = score.practicePhrases[1];
        phrase.title = "Slaapt gij nog?";
        phrase.goal = "Houd de lange G iets langer vast dan de voorafgaande korte noten.";
        await route.fulfill({ response, json: score });
      });
      await fallbackPage.reload();
      await fallbackPage.locator("#choosePhrase").click();
      await phrasePickerInEnglish.getByText("Are you sleeping?", { exact: true }).waitFor();
      await phrasePickerInEnglish.getByText("Hold the long G a little longer than the short notes before it.").waitFor();
      await phrasePickerInEnglish.getByRole("button", { name: "Cancel" }).click();
      await fallbackPage.unroute("**/songs/vader-jacob.json");
      await fallbackPage.getByRole("button", { name: "Menu", exact: true }).click();
      await fallbackPage.getByRole("button", { name: "Mute backing track", exact: true }).waitFor();
      await fallbackPage.getByRole("button", { name: "Music sources", exact: true }).click();
      const sources = fallbackPage.getByRole("dialog", { name: "Music sources" });
      await sources.getByRole("heading", { name: "Licence terms" }).waitFor();
      assert.equal(await sources.locator("[data-song-id]").count(), 83);
      await sources.getByRole("button", { name: "OK" }).click();
      await fallbackPage.locator("#languagePreference").click();
      await fallbackPage.getByRole("dialog", { name: "Language" }).getByRole("button", { name: "Nederlands" }).click();
      await fallbackPage.locator('html[lang="nl"]').waitFor();
      await fallbackPage.reload();
      await fallbackPage.getByRole("button", { name: "Menu", exact: true }).click();
      assert.equal(await fallbackPage.locator("#languagePreference").innerText(), "Nederlands");
      await fallbackPage.locator("#languagePreference").click();
      await fallbackPage.getByRole("dialog", { name: "Taal" }).getByRole("button", { name: "Systeemtaal" }).click();
      await fallbackPage.locator('html[lang="en"]').waitFor();
      await fallbackPage.close();

      const page = await browser.newPage({ locale: "nl-NL" });
      page.setDefaultTimeout(5000);
      page.on("pageerror", /** Collect unexpected script errors during the workflow. */ error => errors.push(error));

      /** Find a transport or settings button by its visible label. */
      function button(name) {
        return page.getByRole("button", { name, exact: true });
      }

      await page.goto("http://127.0.0.1:" + server.address().port);
      const tour = page.getByRole("dialog", { name: "Wegwijs in PianoLes" });
      await tour.getByRole("heading", { name: "Welkom bij PianoLes" }).waitFor();
      await tour.getByRole("button", { name: "Volgende" }).click();
      await tour.getByRole("heading", { name: "Kies een stuk" }).waitFor();
      await page.keyboard.press("Escape");
      await tour.waitFor({ state: "hidden" });
      await page.locator('#introInvitation button[value="later"]').click();
      await page.reload();
      await tour.getByRole("heading", { name: "Welkom bij PianoLes" }).waitFor();
      await tour.getByRole("button", { name: "Overslaan" }).click();
      assert.equal(await page.locator("#introInvitation").evaluate(dialog => dialog.open), false);
      await page.reload();
      assert.equal(await tour.isVisible(), false);
      await button("Menu").click();
      await button("Wegwijs in PianoLes").click();
      await tour.getByRole("heading", { name: "Welkom bij PianoLes" }).waitFor();
      await page.evaluate(/** Clear the skip marker to verify completion saves its own marker. */ () => {
        localStorage.removeItem("pianoles.tourSeen");
      });
      await tour.getByRole("button", { name: "Volgende" }).click();
      await tour.getByRole("button", { name: "Vorige" }).click();
      await tour.getByRole("heading", { name: "Welkom bij PianoLes" }).waitFor();
      for (const [title, target] of [
        ["Kies een stuk", "#trackPickers"],
        ["Luister en speel mee", "#transportControls"],
        ["Muziektekens", "#musicToggle"],
        ["Kies hoe je speelt", "#tourInputTarget"],
        ["Kies een oefenstand", "#tourPracticeTarget"],
        ["Oefen op jouw manier", "#tourTempoTarget"],
        ["Kies je weergave", "#tourDisplayTarget"],
        ["Pianolessen", "#openIntroLessons"],
        ["Oefengegevens", "#showPracticeData"]
      ]) {
        await tour.getByRole("button", { name: "Volgende" }).click();
        await tour.getByRole("heading", { name: title }).waitFor();
        const controlBounds = await page.locator(target).boundingBox();
        const spotlightBounds = await tour.locator("#tourSpotlight").boundingBox();
        const cardBounds = await tour.locator("#tourCard").boundingBox();
        assert.ok(controlBounds && spotlightBounds && cardBounds, title);
        assert.ok(spotlightBounds.y <= controlBounds.y &&
          spotlightBounds.y + spotlightBounds.height >= controlBounds.y + controlBounds.height, title);
        assert.ok(cardBounds.y + cardBounds.height <= spotlightBounds.y ||
          spotlightBounds.y + spotlightBounds.height <= cardBounds.y, title);
      }
      await tour.getByRole("button", { name: "Aan de slag" }).click();
      await button("Menu").waitFor();
      await page.reload();
      assert.equal(await tour.isVisible(), false);
      await button("Menu").click();
      await button("Muziekbronnen").click();
      const musicSources = page.getByRole("dialog", { name: "Muziekbronnen" });
      const credits = musicSources.locator("[data-song-id]");
      const catalog = JSON.parse(await readFile(path.join(ASSETS, "song-catalog.json"), "utf8"));
      const [beginner, easy, difficult, advanced, extraHard] = catalog;
      assert.deepEqual(catalog.map(group => group.songs.length), [9, 10, 30, 25, 9]);
      assert.ok(beginner.songs.some(/** Confirm the familiar melody is an entry piece. */ song => song.id === "vader-jacob"));
      assert.ok(difficult.songs.some(/** Keep the rhythmic Schubert arrangement out of Easy. */ song => song.id === "ave-maria-d-839"));
      assert.ok(advanced.songs.some(/** Place the rapid Schubert arrangement above Difficult. */ song => song.id === "impromptu-in-ges-d-899-nr-3"));
      assert.ok(extraHard.songs.some(/** Include the demanding Liszt étude alongside the longer works. */ song => song.id === "la-campanella"));
      const songIds = catalog.flatMap(
        /** Read all catalog song IDs. */ group => group.songs.map(song => song.id));
      for (const songId of songIds) {
        const score = JSON.parse(await readFile(path.join(ASSETS, "songs", songId + ".json"), "utf8"));
        assert.ok(score.sheetMusic?.layouts?.full?.measures?.length, `Missing whole-piece notation for ${songId}`);
      }
      assert.deepEqual((await credits.evaluateAll(
        /** Verify that both catalogs expose exactly the same IDs. */ rows => rows.map(row => row.dataset.songId))).sort(),
        songIds.sort());
      assert.doesNotMatch(await musicSources.innerText(), /Piano MIDI Page|Bernd Krüger/);
      assert.match(await musicSources.locator('[data-song-id="winterwindetude-op-25-nr-11"]').innerText(), /CC BY 4\.0/);
      assert.match(await musicSources.locator('[data-song-id="air-bwv-1068"]').innerText(), /Bron\/app: 516\/516 aanslagen/);
      await musicSources.getByRole("button", { name: "OK" }).click();
      await page.locator("#closeSettings").click();
      const songPicker = page.getByRole("dialog", { name: "Kies een stuk" });
      const phrasePicker = page.getByRole("dialog", { name: "Kies een oefenfrase" });
      await page.locator("#chooseSong").click();
      assert.equal(await songPicker.locator("section").filter({ has: page.getByRole("heading", { name: "Beginner", exact: true }) }).getByRole("button").count(), beginner.songs.length);
      await songPicker.getByRole("searchbox").fill("johann sebastian bach");
      await songPicker.getByRole("button", { name: /Toccata en fuga/ }).waitFor();
      assert.equal(await songPicker.getByRole("button", { name: /Vader Jacob/ }).count(), 0);
      await songPicker.getByRole("button", { name: /Toccata en fuga/ }).click();
      await page.getByRole("heading", { name: /Toccata en fuga/ }).waitFor();
      await page.locator("#choosePhrase").click();
      assert.deepEqual(await phrasePicker.locator(".library-row strong").allInnerTexts(), ["Hele stuk", "Eigen fragment"]);
      await phrasePicker.getByRole("button", { name: "Annuleren" }).click();
      for (const song of [...beginner.songs, ...easy.songs]) {
        const score = JSON.parse(await readFile(path.join(ASSETS, "songs", song.id + ".json"), "utf8"));
        assert.equal(song.hasPhrases, true, song.id);
        assert.ok(score.practicePhrases.length >= 2, song.id);
      }

      /**
       * Load a piece through the visible catalog and choose its first practice phrase.
       * @param {string} title Exact catalog title.
       * @param {RegExp} instruction Expected practice instruction on the main view.
       */
      async function chooseFirstPhrase(title, instruction) {
        await page.locator("#chooseSong").click();
        await songPicker.getByRole("searchbox").fill(title);
        const row = songPicker.getByRole("button").filter({ has: page.getByText(title, { exact: true }) });
        assert.match(await row.innerText(), /Oefenfrasen/);
        await row.click();
        await page.getByRole("heading", { name: title, exact: true }).waitFor();
        await page.locator("#choosePhrase").click();
        await phrasePicker.locator(".library-row").nth(1).click();
        await phrasePicker.getByRole("button", { name: "Toepassen" }).click();
        assert.match(await page.locator("#subtitle").innerText(), instruction);
      }

      await chooseFirstPhrase("Toonladder C majeur · rechterhand", /duim onder je middelvinger/);
      await chooseFirstPhrase("Toonladder C majeur · linkerhand", /middelvinger over je duim/);
      await chooseFirstPhrase("Toonladder G majeur · rechterhand", /duim onder je middelvinger/);
      await chooseFirstPhrase("Toonladder G majeur · linkerhand", /middelvinger over je duim/);
      await chooseFirstPhrase("Toonladder F majeur · rechterhand", /duim onder je ringvinger/);
      await chooseFirstPhrase("Toonladder F majeur · linkerhand", /middelvinger over je duim/);
      await chooseFirstPhrase("Prelude in C, BWV 846", /gebroken akkoorden/);
      await button("Menu").click();
      assert.equal(await button("Bladmuziek").isEnabled(), true);
      assert.equal(await button("Vallende noten").getAttribute("aria-pressed"), "true");
      await page.locator("#closeSettings").click();
      await chooseFirstPhrase("Melodie, op. 68 nr. 1", /dalende melodienoten/);
      await button("Menu").click();
      await page.getByRole("switch", { name: "Nootnamen", exact: true }).press("Space");
      await button("Bladmuziek").click();
      assert.equal(await page.locator("#roll").getAttribute("aria-label"), "Bladmuziek en speelpositie");
      assert.equal(await page.locator("#noteLabels").isChecked(), false);
      assert.equal(await page.locator("#notePrediction").count(), 0);
      assert.equal(await page.locator("#noteHighlight").isChecked(), true);
      assert.equal(await page.locator("#sheetKeyboard").isChecked(), false);
      assert.equal(await page.evaluate(
        /** Verify that notation glyphs load without a network request to a third party. */
        async () => (await document.fonts.load("20px Bravura")).length), 1);
      await button("Vallende noten").click();
      assert.equal(await page.locator("#noteLabels").isChecked(), false);
      await page.getByRole("switch", { name: "Nootnamen", exact: true }).press("Space");
      await page.locator("#closeSettings").click();
      await chooseFirstPhrase("Vader Jacob", /Oefen de beweging/);
      await button("Menu").click();
      await button("Scherm").click();
      await page.locator("#closeSettings").click();
      await button("Start oefenen").click();
      await page.locator("#countIn").waitFor({ state: "visible" });
      assert.equal(await page.locator("#countInNumber").innerText(), "3");
      const frozenRoll = await page.locator("#roll").evaluate(
        /** Save the score and key pixels at the start of the count-in. */ roll => roll.toDataURL());
      await page.waitForFunction(
        /** Wait for the count-in to progress while practice remains frozen. */
        () => document.querySelector("#countInNumber").textContent === "2");
      assert.equal(await page.locator("#roll").evaluate(
        /** Compare the score and key pixels before the count-in ends. */ roll => roll.toDataURL()), frozenRoll);
      await button("Pauze").click();
      const interim = page.getByRole("dialog", { name: "Tussentijdse analyse" });
      await interim.waitFor();
      assert.match(await interim.innerText(), /0 \/ 0 op tijd · 0 te vroeg · 0 te laat · 0 gemist · 0 extra/);
      await interim.getByRole("button", { name: "OK" }).click();
      assert.equal(await page.locator("#roll").evaluate(
        /** Keep the same target visible when pausing. */ roll => roll.toDataURL()), frozenRoll);
      await button("Verder oefenen").click();
      assert.equal(await button("Luisteren").locator("use").getAttribute("href"), "#icon-play");
      await button("Luisteren").click();
      assert.equal(await button("Pauze luisteren").locator("use").getAttribute("href"), "#icon-pause");
      await button("Pauze luisteren").click();
      assert.equal(await button("Verder luisteren").locator("use").getAttribute("href"), "#icon-play");
      assert.equal(await button("Opnieuw").locator("use").getAttribute("href"), "#icon-rotate-right");
      await button("Opnieuw").click();
      assert.equal(await page.locator("#status").innerText(), "Klaar om te oefenen");

      // The pixel and pointer checks below use a two-octave layout. Keep the
      // canvas narrow enough that responsive padding does not add more keys.
      await page.setViewportSize({ width: 448, height: 900 });
      await page.route("**/songs/vader-jacob.json",
        /** Load three ascending white keys so the target moves between visible lanes. */
        route => route.fulfill({ json: { targets: [0, 20, 60, 40, 20, 62, 80, 20, 64], seconds: 1 } }));
      await page.reload();
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      await button("Start oefenen").click();
      await page.locator("#countIn").waitFor({ state: "visible" });
      await page.locator("#countIn").waitFor({ state: "hidden" });
      assert.equal(await page.locator("#status").innerText(), "Volg de vallende noten");
      const canvas = page.locator("#roll");
      const bounds = await canvas.boundingBox();

      /**
       * Wait for a white key face to be painted in the expected color.
       * @param {number[]} rgb Expected red, green and blue channels.
       * @param {number} lane White-key index in the two-octave test layout.
       */
      async function waitForKeyColor(rgb, lane) {
        await page.waitForFunction(
          /** Read a key face pixel near its top, away from the pitch label. */
          ({ rgb, lane }) => {
            const roll = document.querySelector("#roll");
            const boundary = roll.clientHeight - Math.min(91, Math.round(roll.clientHeight * .39));
            const x = Math.round((lane + .5) * roll.width / 14);
            const y = Math.round((boundary + 8) * roll.height / roll.clientHeight);
            const pixel = roll.getContext("2d").getImageData(x, y, 1, 1).data;
            return pixel[0] === rgb[0] && pixel[1] === rgb[1] && pixel[2] === rgb[2];
          }, { rgb, lane });
      }

      for (const [lane, pitch] of ["C4", "D4", "E4"].entries()) {
        await page.mouse.move(bounds.x + (lane + .5) * bounds.width / 14, bounds.y + bounds.height - 14);
        await waitForKeyColor([222, 219, 233], lane);
        await page.waitForFunction(
          /** Wait until the current note is blocked at its onset. */
          note => document.querySelector("#status").textContent === "Speel " + note + " om verder te gaan", pitch);
        // The waiting lane stays dark. Only the played bar may turn gold.
        const red = await canvas.evaluate(/** Sample above the first bar. */ (roll, lane) =>
          roll.getContext("2d").getImageData(Math.round((lane + .5) * roll.width / 14), 14, 1, 1).data[0], lane);
        assert.ok(red < 50);
        if (lane > 0) await page.waitForTimeout(350);
        await page.mouse.down();
        if (lane === 0) await waitForKeyColor([242, 200, 121], lane);
        if (lane < 2) {
          await page.waitForFunction(/** Check the bar edge away from the printed pitch. */ lane => {
            const roll = document.querySelector("#roll");
            const boundary = roll.clientHeight - Math.min(91, Math.round(roll.clientHeight * .39));
            const x = Math.round((lane + .2) * roll.width / 14);
            const y = Math.round((boundary - 5) * roll.height / roll.clientHeight);
            const [r, g, b] = roll.getContext("2d").getImageData(x, y, 1, 1).data;
            if (lane === 0) return r > 190 && g > b + 40;
            return b > r && r > 80;
          }, lane);
        }
        if (lane < 2) {
          await page.waitForFunction(
            /** Confirm that the score now displays the following pitch before releasing. */
            next => document.querySelector("#note").textContent === next, lane === 0 ? "D4" : "E4");
        } else {
          await page.getByRole("dialog", { name: "Oefenresultaat" }).waitFor();
        }
        await page.mouse.up();
        if (lane === 0) {
          await waitForKeyColor([222, 219, 233], lane);
          await page.mouse.move(bounds.x + bounds.width / 2, bounds.y + 10);
          await waitForKeyColor([243, 241, 250], lane);
        }
      }
      await button("OK").click();
      await page.unroute("**/songs/vader-jacob.json");

      await page.route("**/songs/vader-jacob.json",
        /** Use a one-note arrangement to exercise the full scoring flow. */
        route => route.fulfill({ json: {
          targets: [0, 20, 60], seconds: .2,
          sheetMusic: { layouts: { one: { staves: ["treble"], measures: [[1, 0, 20, [], 4, 4, 0, 4, []]] } } }
        } }));
      await page.reload();
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      await button("Menu").click();
      await page.locator("#speed").selectOption("2.5");
      await button("Vallende noten").click();
      await page.locator("#closeSettings").click();
      await button("Start oefenen").click();
      const roll = await page.locator("#roll").boundingBox();
      await page.mouse.move(roll.x + roll.width / 28, roll.y + roll.height - 12);
      await page.waitForFunction(/** Wait at the exact scoring line before striking C4. */
        () => document.querySelector("#status").textContent === "Speel C4 om verder te gaan");
      await page.mouse.down();
      const result = page.getByRole("dialog", { name: "Oefenresultaat" });
      await result.waitFor();
      await page.mouse.up();
      const medal = result.locator("#resultMedal");
      assert.equal(await medal.innerText(), "🥇");
      assert.ok((await medal.boundingBox()).height >= 64);
      assert.match(await result.innerText(), /1\/1 \(100%\) · 2.5x · Goud/);
      const firstPieceSticker = result.locator(".result-awards .award-sticker");
      await firstPieceSticker.getByText("Eerste stuk", { exact: true }).waitFor();
      const stickerBox = await firstPieceSticker.boundingBox();
      const resultBox = await result.boundingBox();
      assert.ok(stickerBox.y < resultBox.y && stickerBox.y + stickerBox.height > resultBox.y);
      assert.match(await result.innerText(), /Nieuw record/);
      assert.match(await result.innerText(), /[01] \/ 1 op tijd · \d te vroeg · \d te laat · \d gemist · \d extra/);
      assert.deepEqual(await result.getByRole("button").allTextContents(), ["OK"]);
      await button("OK").click();
      await button("Nog een keer").click();
      await page.waitForFunction(/** Reach the practice gate before aborting a second attempt. */
        () => document.querySelector("#status").textContent === "Speel C4 om verder te gaan");
      await button("Opnieuw").click();
      await button("Menu").click();
      await page.locator("#speed").selectOption("0.25");
      assert.equal(await page.locator("#bestScore").innerText(), "Nog geen score op 0.25x");
      await page.locator("#speed").selectOption("2.5");
      await page.reload();
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      assert.match(await page.locator("#bestScore").innerText(), /2.5x · 1\/1 \(100%\) · 🥇 Goud/);
      assert.equal(await page.evaluate(/** Read the platform-local input preference after import. */ () =>
        JSON.parse(localStorage.getItem("pianoles.preferences")).practiceInput), "keyboard");
      const history = await page.evaluate(/** Read the saved local attempts after reload. */ () => new Promise(
        /** Open a read-only history transaction. */ (resolve, reject) => {
          const open = indexedDB.open("pianoles.practice-history", 1);
          /** Report a database open failure to the test. */
          open.onerror = () => reject(open.error);
          /** Read all attempts from the opened store. */
          open.onsuccess = () => {
            const db = open.result;
            const request = db.transaction("attempts").objectStore("attempts").getAll();
            /** Report a read failure to the test. */
            request.onerror = () => reject(request.error);
            /** Close the connection and return the persisted records. */
            request.onsuccess = () => {
              db.close();
              resolve(request.result);
            };
          };
        }));
      const completed = history.find(/** Select the one-note gold attempt. */ row => row.pieceId === "vader-jacob" && row.tempo === 2.5
        && row.status === "completed" && row.maximum === 1);
      assert.ok(completed);
      assert.equal(completed.mode, "guided");
      assert.equal(completed.input, "screen");
      assert.equal(completed.handMode, "one");
      assert.equal(completed.points, 1);
      assert.equal(completed.timing.assessed, 1);
      assert.deepEqual(completed.timing.attacks[0].slice(0, 2), [0, 60]);
      assert.deepEqual(completed.measures, [[1, 0, 200]]);
      assert.ok(completed.activeMs > 0 && completed.startedAt > 0 && completed.sessionId);
      assert.ok(history.some(/** Check the separately persisted attempt that the user reset. */
        row => row.status === "aborted" && row.activeMs > 0 && row.sessionId === completed.sessionId));
      await button("Menu").click();
      assert.equal(await button("Gewoon oefenen").getAttribute("aria-pressed"), "true");
      await page.locator("#speed").selectOption("1.5");
      await button("Doorspelen op tempo").click();
      assert.equal(await button("Gewoon oefenen").getAttribute("aria-pressed"), "false");
      await page.locator("#closeSettings").click();
      await button("Speel op tempo").click();
      assert.match(await page.locator("#status").innerText(), /^Aftellen 3/);
      const performance = page.getByRole("dialog", { name: "Resultaat op tempo" });
      await performance.waitFor();
      assert.match(await performance.innerText(), /0 \/ 1 op tijd.*1 gemist/);
      assert.match(await performance.innerText(), /0\.0 s: C4 gemist/);
      assert.match(await page.locator("#bestScore").innerText(), /0\/1 \(0%\)/);
      assert.equal(await performance.getByText("Nieuw record").isVisible(), true);
      await performance.getByRole("button", { name: "Sluiten" }).click();
      await button("Menu").click();
      await page.getByText("Aftellen voor het oefenen", { exact: true }).click();
      await page.locator("#closeSettings").click();
      await button("Nog een keer").click();
      assert.equal(await page.locator("#countIn").isVisible(), false);
      await performance.waitFor();
      assert.equal(await performance.getByText("Nieuw record").isVisible(), false);
      await performance.getByRole("button", { name: "Sluiten" }).click();
      await page.reload();
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      assert.match(await page.locator("#bestScore").innerText(), /0\/1 \(0%\)/);

      await button("Menu").click();
      await page.locator("#speed").selectOption("2.5");
      assert.equal(await page.locator(".settings-information:has(#showAbout) > button").last().textContent(), "Over");
      assert.equal(await page.locator("#musicSidebar").getByRole("button", { name: "Oefengegevens" }).count(), 0);
      assert.equal(await page.locator("#appBar").getByRole("button", { name: "Oefengegevens", includeHidden: true }).count(), 1);
      await page.locator("#closeSettings").click();
      await button("Oefengegevens").click();
      const dataDialog = page.getByRole("dialog", { name: "Oefengegevens" });
      await dataDialog.getByRole("heading", { name: "Scoreverloop" }).waitFor();
      const variant = dataDialog.getByRole("combobox", { name: "Oefenvariant" });
      assert.ok(await variant.locator("option").count() > 1);
      const initialVariant = await variant.inputValue();
      await variant.selectOption({ index: 1 });
      assert.notEqual(await variant.inputValue(), initialVariant);
      await dataDialog.getByRole("slider", { name: "Kies een afgeronde poging" }).waitFor();
      await variant.selectOption(initialVariant);
      await dataDialog.getByRole("heading", { name: "Oefenen in de afgelopen 7 dagen" }).waitFor();
      assert.equal(await dataDialog.getByRole("heading", { name: "Persoonlijke records en medailles" }).count(), 0);
      await dataDialog.getByRole("button", { name: "Records en medailles" }).click();
      const recordsDialog = page.getByRole("dialog", { name: "Persoonlijke records en medailles" });
      await recordsDialog.getByText(/250%.*1\/1.*🥇 Goud/s).waitFor();
      assert.equal(await recordsDialog.getByText(/0\/1 \(0%\)/).count(), 0);
      await recordsDialog.getByRole("button", { name: "Sluiten" }).click();
      assert.equal(await variant.inputValue(), initialVariant);
      const originalViewport = page.viewportSize();
      const backupButton = dataDialog.getByRole("button", { name: "Exporteren" });
      await page.setViewportSize({ width: 390, height: 844 });
      const portrait = await dataDialog.boundingBox();
      const beforeScroll = await backupButton.boundingBox();
      const scrolled = await dataDialog.locator(".information-content").evaluate(
        /** Scroll the report without moving or hiding the footer controls. */ content => {
          content.scrollTop = content.scrollHeight;
          return content.scrollTop;
        });
      assert.ok(scrolled > 0);
      assert.deepEqual(await backupButton.boundingBox(), beforeScroll);
      await page.setViewportSize({ width: 844, height: 390 });
      const landscape = await dataDialog.boundingBox();
      const graphColumn = await dataDialog.locator(".score-graph-column").boundingBox();
      const reportColumn = await dataDialog.locator(".score-report").boundingBox();
      assert.ok(landscape.width > portrait.width);
      assert.ok(reportColumn.x > graphColumn.x + graphColumn.width);
      assert.equal(await variant.inputValue(), initialVariant);
      await page.setViewportSize(originalViewport);
      assert.deepEqual(await dataDialog.locator(".practice-data-heading button").evaluateAll(
        /** Verify the order of the adjacent gallery and medal controls. */ buttons => buttons.map(button => button.id)),
      ["openPracticeBadges", "openPracticeRecords"]);
      await dataDialog.getByRole("button", { name: "Badges", exact: true }).click();
      const badgeDialog = page.getByRole("dialog", { name: "Badges", exact: true });
      await badgeDialog.getByLabel("Plek voor een toekomstige badge", { exact: true }).first().waitFor();
      assert.equal(await badgeDialog.getByText("Eerste pianolessen", { exact: true }).count(), 0);
      assert.equal(await badgeDialog.getByText("Van blad", { exact: true }).count(), 0);
      assert.equal(await badgeDialog.getByText("Twee handen", { exact: true }).count(), 0);
      assert.deepEqual(await badgeDialog.boundingBox(), {
        x: 0, y: 0, width: originalViewport.width, height: originalViewport.height
      });
      assert.ok(await badgeDialog.locator(".badge-slot").count() > 6);
      await badgeDialog.getByText("Eerste stuk", { exact: true }).waitFor();
      assert.equal(await badgeDialog.locator(".badge-slot-earned").count(), 1);
      assert.deepEqual(await badgeDialog.locator(".badge-slot").first().evaluate(
        /** Check the unearned slot uses the visible dark purple dashed treatment. */
        slot => [getComputedStyle(slot).backgroundColor, getComputedStyle(slot).borderStyle,
          getComputedStyle(slot).borderWidth]), ["rgb(53, 38, 77)", "dashed", "2px"]);
      await badgeDialog.getByRole("button", { name: "Sluiten" }).click();
      await page.evaluate(/** Simulate a course completed before the badge collection was added. */ () => {
        localStorage.setItem("pianoles.intro-lessons", JSON.stringify({
          "intro-posture": { done: true, step: 3 },
          "intro-middle-c": { done: true, step: 1 },
          "intro-first-melody": { done: true, step: 1 }
        }));
      });
      const downloadReady = page.waitForEvent("download");
      await dataDialog.getByRole("button", { name: "Exporteren" }).click();
      const download = await downloadReady;
      assert.equal(download.suggestedFilename(), "PianoLes-oefengegevens.json");
      const backup = JSON.parse(await readFile(await download.path(), "utf8"));
      const goldKey = ["vader-jacob", "1", 2.5, 1];
      assert.ok(backup.bestScores.some(/** Check the completed gold record is in the backup. */ ([key, points]) =>
        JSON.stringify(key) === JSON.stringify(goldKey) && points === 1));
      const counts = backup.attempts.length + " pogingen · " + backup.bestScores.length + " persoonlijke records";
      const exportStatus = dataDialog.getByText("Back-up gemaakt met instellingen, " + backup.attempts.length
        + " pogingen, " + backup.bestScores.length + " records en 0 eigen muziekbestanden.");
      await exportStatus.waitFor();
      assert.equal(await exportStatus.evaluate(/** Confirm feedback stays alongside the fixed actions. */ element =>
        element.closest("form").classList.contains("practice-data-actions")), true);
      assert.equal(await dataDialog.getByRole("button", { name: "Importeren", exact: true }).count(), 0);
      assert.equal(backup.format, "pianoles-practice-history");
      assert.equal(backup.version, 2);
      assert.equal(backup.settings.song, "vader-jacob");
      assert.equal(backup.settings.speed, 2.5);
      assert.equal(backup.settings.practiceInput, "screen");
      assert.deepEqual(backup.badges, ["first-piece", "first-piano-lessons"]);
      assert.deepEqual(backup.lessonProgress, {
        "intro-posture": { done: true, step: 3 },
        "intro-middle-c": { done: true, step: 1 },
        "intro-first-melody": { done: true, step: 1 }
      });
      assert.equal(backup.music, undefined);
      assert.deepEqual(backup.attempts.find(/** Find the original scored attempt. */ row => row.id === completed.id), completed);
      const continuous = backup.attempts.filter(/** Collect both completed timed attempts. */ row =>
        row.mode === "continuous" && row.status === "completed" && row.pieceId === "vader-jacob");
      assert.equal(continuous.length, 2);
      for (const row of continuous) {
        assert.equal(row.tempo, 1.5);
        assert.equal(row.points, 0);
        assert.equal(row.maximum, 1);
        assert.equal(row.timing.missed, 1);
        assert.deepEqual(row.timing.attacks, [[0, 60, null]]);
        assert.ok(row.activeMs > 0 && row.activeMs < 2500, "The three-second countdown must not count as practice");
      }

      await page.evaluate(/** Simulate a clean browser store before restoring the exported file. */ () => new Promise(
        /** Clear only the temporary test profile's practice data. */ (resolve, reject) => {
          const open = indexedDB.open("pianoles.practice-history", 1);
          open.onerror = /** Fail on a database open error. */ () => reject(open.error);
          open.onsuccess = /** Clear and close the test connection. */ () => {
            const db = open.result;
            const transaction = db.transaction("attempts", "readwrite");
            transaction.objectStore("attempts").clear();
            transaction.onabort = /** Fail if the store was not cleared. */ () => reject(transaction.error);
            transaction.oncomplete = /** Wait for the clear to be committed. */ () => {
              db.close();
              resolve();
            };
          };
        }));
      await page.evaluate(/** Simulate restoring records and badges without any course progress. */ () => {
        const preferences = JSON.parse(localStorage.getItem("pianoles.preferences"));
        delete preferences.bestScores;
        localStorage.setItem("pianoles.preferences", JSON.stringify(preferences));
        localStorage.removeItem("pianoles.intro-lessons");
        localStorage.removeItem("pianoles.earned-badges");
      });
      await page.reload();
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      assert.equal(await page.locator("#bestScore").innerText(), "Nog geen score op 2.5x");
      assert.equal(await page.locator("#musicToggle").getAttribute("aria-expanded"), "false");
      await button("Oefengegevens").click();
      const importDialog = page.getByRole("dialog", { name: "Oefengegevens importeren" });
      const confirmImport = importDialog.getByRole("button", { name: "Importeren", exact: true });
      const fileInput = page.locator("#practiceDataFile");
      await fileInput.setInputFiles({
        name: "ongeldig.json", mimeType: "application/json",
        buffer: Buffer.from(JSON.stringify({ ...backup, attempts: [...backup.attempts, { id: "../unrelated" }] }))
      });
      await importDialog.getByText("Dit is geen geldig PianoLes-bestand met oefengegevens.").waitFor();
      assert.equal(await confirmImport.count(), 0);
      await importDialog.getByRole("button", { name: "OK" }).click();
      await fileInput.setInputFiles({
        name: "back-up-voor-oefenbadges.json", mimeType: "application/json",
        buffer: Buffer.from(JSON.stringify({ ...backup, badges: ["first-piano-lessons"] }))
      });
      await importDialog.getByText(counts + " in dit bestand. De hoogste scores blijven behouden.", { exact: false }).waitFor();
      await importDialog.getByText("Badges in dit bestand (1) worden aan je verzameling toegevoegd.", { exact: false }).waitFor();
      await importDialog.getByText("Lesvoortgang in dit bestand (3 lessen) wordt samengevoegd met je voortgang.", { exact: false }).waitFor();
      await confirmImport.click();
      await importDialog.getByText(backup.attempts.length + " pogingen toegevoegd · 0 al aanwezig. " + backup.bestScores.length
        + " persoonlijke records hersteld of verbeterd.").waitFor();
      await Promise.all([
        page.waitForEvent("load"), importDialog.getByRole("button", { name: "OK" }).click()
      ]);
      await page.getByRole("heading", { name: "Vader Jacob" }).waitFor();
      await button("Oefengegevens").click();
      assert.match(await page.locator("#bestScore").innerText(), /2.5x · 1\/1 \(100%\) · 🥇 Goud/);
      assert.equal(await page.evaluate(/** Read the platform-local input preference after import. */ () =>
        JSON.parse(localStorage.getItem("pianoles.preferences")).practiceInput), "keyboard");
      assert.deepEqual(await page.evaluate(/** Read course completion and saved steps after restore. */ () =>
        JSON.parse(localStorage.getItem("pianoles.intro-lessons"))), backup.lessonProgress);
      const legacy = { format: backup.format, version: 1, attempts: backup.attempts, bestScores: backup.bestScores };
      await fileInput.setInputFiles({ name: "oud.json", mimeType: "application/json",
        buffer: Buffer.from(JSON.stringify(legacy)) });
      await confirmImport.click();
      await importDialog.getByText("0 pogingen toegevoegd · " + backup.attempts.length + " al aanwezig. 0 persoonlijke records hersteld of verbeterd.").waitFor();
      await importDialog.getByRole("button", { name: "OK" }).click();
      const conflict = structuredClone(legacy);
      conflict.attempts[0].title = "Andere titel voor bestaande poging";
      conflict.bestScores.find(/** Identify the imported gold record. */ ([key]) =>
        JSON.stringify(key) === JSON.stringify(goldKey))[1] = 0;
      await fileInput.setInputFiles({ name: "conflict.json", mimeType: "application/json",
        buffer: Buffer.from(JSON.stringify(conflict)) });
      await confirmImport.click();
      await importDialog.getByText("0 pogingen toegevoegd · " + backup.attempts.length + " al aanwezig. 0 persoonlijke records hersteld of verbeterd.").waitFor();
      await importDialog.getByRole("button", { name: "OK" }).click();
      await dataDialog.getByRole("button", { name: "Badges", exact: true }).click();
      await badgeDialog.getByText("Eerste pianolessen", { exact: true }).waitFor();
      await badgeDialog.getByText("Eerste stuk", { exact: true }).waitFor();
      assert.equal(await badgeDialog.locator(".badge-slot-earned").count(), 2);
      const undiscovered = badgeDialog.locator(".badge-slot:not(.badge-slot-earned)");
      assert.equal(await undiscovered.locator("*").count(), 0);
      assert.ok((await undiscovered.allTextContents()).every(
        /** Every unearned slot is visually empty. */ label => label === ""));
      assert.equal(await badgeDialog.getByLabel("Plek voor een toekomstige badge", { exact: true }).count(),
        await undiscovered.count());
      assert.ok(await badgeDialog.locator(".badge-slot").count() > 6);
      await badgeDialog.getByRole("button", { name: "Sluiten" }).click();
      const restoredDownloadReady = page.waitForEvent("download");
      await dataDialog.getByRole("button", { name: "Exporteren" }).click();
      const restored = await restoredDownloadReady;
      assert.deepEqual(JSON.parse(await readFile(await restored.path(), "utf8")), backup);
      const olderCourse = { ...backup, lessonProgress: {
        "intro-posture": { done: false, step: 1 },
        "intro-middle-c": { done: false, step: 0 }
      } };
      await fileInput.setInputFiles({ name: "eerdere-lesvoortgang.json", mimeType: "application/json",
        buffer: Buffer.from(JSON.stringify(olderCourse)) });
      await confirmImport.click();
      await importDialog.getByText("0 pogingen toegevoegd", { exact: false }).waitFor();
      await Promise.all([
        page.waitForEvent("load"), importDialog.getByRole("button", { name: "OK" }).click()
      ]);
      assert.deepEqual(await page.evaluate(/** Keep more advanced local progress when restoring an older file. */ () =>
        JSON.parse(localStorage.getItem("pianoles.intro-lessons"))), backup.lessonProgress);
      assert.match(await page.locator("#bestScore").innerText(), /🥇 Goud/);

      const midi = Buffer.from("4d546864000000060000000100604d54726b0000000c00903c6460803c0000ff2f00", "hex");
      await page.locator("#chooseSong").click();
      await page.locator("#file").setInputFiles({ name: "Eigen oefening.mp3", mimeType: "audio/midi", buffer: midi });
      await page.getByRole("heading", { name: "Eigen oefening", exact: true }).waitFor();
      assert.equal(await page.locator("#subtitle").innerText(), "Eigen muziek · MIDI");
      await button("Menu").click();
      assert.equal(await button("Bladmuziek").isEnabled(), false);
      await page.locator("#closeSettings").click();
      assert.equal(await page.locator("#hands").inputValue(), "1");
      await page.reload();
      await page.getByRole("heading", { name: "Eigen oefening", exact: true }).waitFor();
      await page.locator("#chooseSong").click();
      await songPicker.getByRole("heading", { name: "Eigen muziek", exact: true }).waitFor();
      const savedPiece = songPicker.getByRole("button", { name: /^Eigen oefening · MIDI/ });
      assert.equal(await savedPiece.getAttribute("aria-pressed"), "true");
      assert.equal(await savedPiece.locator(".library-duration").innerText(), "0:01");
      await page.locator("#file").setInputFiles({ name: "Onbekend.mid", mimeType: "application/octet-stream", buffer: midi });
      assert.match(await page.locator("#status").innerText(), /geen herkend MIME-type/);
      await page.locator("#chooseSong").click();
      page.once("dialog", /** Decline removal and keep the local file. */ dialog => dialog.dismiss());
      await songPicker.getByRole("button", { name: "Verwijder Eigen oefening" }).click();
      assert.equal(await savedPiece.isVisible(), true);
      page.once("dialog", /** Confirm removal of the private copy. */ dialog => dialog.accept());
      await songPicker.getByRole("button", { name: "Verwijder Eigen oefening" }).click();
      await savedPiece.waitFor({ state: "hidden" });
      assert.equal(await songPicker.isVisible(), true);
      assert.equal(await songPicker.locator('.library-row[aria-pressed="true"]').count(), 1);
      await page.reload();
      await page.locator("#chooseSong").click();
      assert.equal(await savedPiece.count(), 0);
      assert.deepEqual(errors, []);
    } finally {
      try {
        await browser?.close();
      } finally {
        server.close();
        rmSync(output, { recursive: true, force: true });
      }
    }
  });

test("a new MIDI connection selects MIDI without overriding an input choice while connected", { timeout: 15000 },
  /** Exercise hotplug availability with previously granted Web MIDI permission. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-midi-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    let browser;

    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const page = await browser.newPage({ locale: "nl-NL" });
      await page.addInitScript(/** Simulate browser permission and an instrument plugged in after page load. */ () => {
        const access = new EventTarget();
        access.inputs = new Map([["alsa-through", { name: "Midi Through Port-0", state: "connected" }]]);
        if (sessionStorage.getItem("test-midi-connected") === "yes") {
          access.inputs.set("usb-piano", { state: "connected" });
        }
        navigator.permissions.query = /** Report an already granted MIDI permission. */ async () => ({ state: "granted" });
        navigator.requestMIDIAccess = /** Provide the input list without starting a note capture session. */ async () => access;
        window.setMidiConnection = /** Publish a connection change through the Web MIDI event interface. */ connected => {
          sessionStorage.setItem("test-midi-connected", connected ? "yes" : "no");
          access.inputs.delete("usb-piano");
          if (connected) access.inputs.set("usb-piano", { state: "connected" });
          access.dispatchEvent(new Event("statechange"));
        };
      });
      await page.goto("http://127.0.0.1:" + server.address().port);
      await page.getByRole("button", { name: "Overslaan", exact: true }).click();
      await page.locator('#introInvitation button[value="later"]').click();
      const menu = page.getByRole("button", { name: "Menu", exact: true });
      const midi = page.locator("#midiInput");
      const missing = page.getByText(/^Geen MIDI-klavier gevonden/);

      await menu.click();
      await missing.waitFor();
      assert.equal(await midi.isEnabled(), false);
      await page.evaluate(/** Plug in while the menu is visible. */ () => window.setMidiConnection(true));
      await page.locator("#midiInput:enabled").waitFor();
      await missing.waitFor({ state: "hidden" });
      await page.locator('#midiInput[aria-pressed="true"]').waitFor();
      await page.locator("#screenInput").click();
      await page.evaluate(/** Simulate another notification while the keyboard stays connected. */ () => window.setMidiConnection(true));
      assert.equal(await page.locator("#screenInput").getAttribute("aria-pressed"), "true");
      await page.reload();
      await menu.click();
      await page.locator("#midiInput:enabled").waitFor();
      assert.equal(await page.locator("#screenInput").getAttribute("aria-pressed"), "true");

      await page.locator("#closeSettings").click();
      await page.locator('#musicToggle[aria-expanded="false"]').waitFor();
      await page.evaluate(/** Unplug while the menu is closed. */ () => window.setMidiConnection(false));
      await menu.click();
      await page.locator("#midiInput:disabled").waitFor();
      await page.locator("#closeSettings").click();
      await page.locator('#musicToggle[aria-expanded="false"]').waitFor();
      await page.evaluate(/** Plug in again before reopening the menu. */ () => window.setMidiConnection(true));
      await menu.click();
      await page.locator("#midiInput:enabled").waitFor();
      await missing.waitFor({ state: "hidden" });
      await page.locator('#midiInput[aria-pressed="true"]').waitFor();
    } finally {
      try {
        await browser?.close();
      } finally {
        server.close();
        rmSync(output, { recursive: true, force: true });
      }
    }
  });

test("the input check shows microphone and MIDI notes, gives advice and releases the input", { timeout: 40000 },
  /** Drive the real dialog with synthesized sound and simulated MIDI messages. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-input-check-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    const errors = [];
    let browser;

    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const page = await browser.newPage({ locale: "nl-NL" });
      page.setDefaultTimeout(10000);
      page.on("pageerror", /** Collect unexpected script errors during the check. */ error => errors.push(error));
      await page.addInitScript(/** Replace both platform inputs with controllable sources. */ () => {
        const access = new EventTarget();
        const port = {
          type: "input", state: "connected",
          /** Accept the connection immediately. */ open: async () => {},
          /** Record release of the port. */ close: async () => { window.midiClosed = true; }
        };
        let tone;
        access.inputs = new Map();
        navigator.permissions.query = /** Report an already granted MIDI permission. */ async () => ({ state: "granted" });
        navigator.requestMIDIAccess = /** Share one simulated MIDI connection. */ async () => access;
        navigator.mediaDevices.getUserMedia = /** Return a silent stream until the test plays a tone. */ async () => {
          if (window.denyMicrophone) throw new DOMException("denied", "NotAllowedError");
          const audio = new AudioContext();
          const oscillator = audio.createOscillator();
          const destination = audio.createMediaStreamDestination();
          tone = { oscillator, volume: audio.createGain() };
          tone.volume.gain.value = 0;
          oscillator.connect(tone.volume).connect(destination);
          oscillator.start();
          window.microphoneTrack = destination.stream.getTracks()[0];
          return destination.stream;
        };
        window.playTone = /** Sound one pitch, or silence without a frequency. */ frequency => {
          if (frequency) tone.oscillator.frequency.value = frequency;
          tone.volume.gain.value = frequency ? 0.3 : 0;
        };
        window.connectMidi = /** Plug in the simulated keyboard. */ () => {
          port.state = "connected";
          access.inputs.set("usb-piano", port);
          access.dispatchEvent(new Event("statechange"));
          access.onstatechange?.({ port });
        };
        window.disconnectMidi = /** Unplug the simulated keyboard. */ () => {
          port.state = "disconnected";
          access.dispatchEvent(new Event("statechange"));
          access.onstatechange?.({ port });
        };
        window.sendMidi = /** Deliver one channel message. */ (...data) => port.onmidimessage?.({ data });
      });
      await page.goto("http://127.0.0.1:" + server.address().port);
      await page.getByRole("button", { name: "Overslaan", exact: true }).click();
      await page.locator('#introInvitation button[value="later"]').click();
      await page.getByRole("button", { name: "Menu", exact: true }).click();
      const open = page.locator("#openInputCheck");
      const dialog = page.getByRole("dialog", { name: "Invoer controleren" });
      const note = page.locator("#inputCheckNote");

      await page.locator("#screenInput").click();
      assert.equal(await open.isVisible(), false);
      await page.locator("#microphoneInput").click();
      await open.click();
      await dialog.getByText(/^Speel een paar noten in het midden/).waitFor();
      for (const [frequency, name] of [[261.63, "C4"], [329.63, "E4"], [392, "G4"]]) {
        await page.evaluate(/** Sound the next note. */ value => window.playTone(value), frequency);
        await note.getByText(name, { exact: true }).waitFor();
        await page.evaluate(/** Release the note. */ () => window.playTone(0));
      }
      await dialog.getByText(/^De microfoon werkt/).waitFor();
      assert.match(await page.locator("#inputCheckNotes").innerText(), /C4.*E4.*G4/);
      await page.locator("#inputCheckClose").click();
      await dialog.waitFor({ state: "hidden" });
      await page.waitForFunction(/** The close event releases the track. */ () => window.microphoneTrack.readyState === "ended");

      await open.click();
      await dialog.getByText(/^PianoLes hoort nog geen noten/).waitFor();
      await page.keyboard.press("Escape");
      await page.evaluate(/** Refuse the next microphone request. */ () => { window.denyMicrophone = true; });
      await open.click();
      await dialog.getByText("Geef PianoLes toegang tot de microfoon in je browserinstellingen.").waitFor();
      await page.evaluate(/** Restore permission before retrying. */ () => { window.denyMicrophone = false; });
      await page.locator("#inputCheckRetry").click();
      await dialog.getByText(/^Speel een paar noten in het midden/).waitFor();

      // Plugging in a keyboard selects MIDI, so the open check follows that choice.
      await page.evaluate(/** Connect while the microphone check is open. */ () => window.connectMidi());
      await dialog.getByText("Sla een paar toetsen aan op je MIDI-klavier.").waitFor();
      assert.equal(await page.evaluate(/** Read the replaced track. */ () => window.microphoneTrack.readyState), "ended");
      await page.evaluate(/** Play a chord, including releases that must not count. */ () => {
        for (const midi of [60, 64]) window.sendMidi(0x90, midi, 80);
        for (const midi of [60, 64]) window.sendMidi(0x80, midi, 0);
        window.sendMidi(0x90, 60, 0);
      });
      await dialog.getByText("PianoLes herkent je spel. Speel nog een paar noten.").waitFor();
      await page.evaluate(/** Complete the check on another channel. */ () => window.sendMidi(0x91, 67, 80));
      await dialog.getByText(/^Je MIDI-klavier werkt/).waitFor();
      assert.match(await page.locator("#inputCheckNotes").innerText(), /C4 · E4 · G4$/);
      await page.evaluate(/** Pull the cable. */ () => window.disconnectMidi());
      await dialog.getByText(/^MIDI-verbinding verbroken/).waitFor();
      await page.evaluate(/** Reconnect without pressing retry. */ () => window.connectMidi());
      await dialog.getByText("Sla een paar toetsen aan op je MIDI-klavier.").waitFor();
      await page.evaluate(/** Watch for release on dismissal. */ () => { window.midiClosed = false; });
      await page.locator("#inputCheckClose").click();
      await dialog.waitFor({ state: "hidden" });
      await page.waitForFunction(/** The close event releases the port. */ () => window.midiClosed);
      assert.deepEqual(errors, []);
    } finally {
      try {
        await browser?.close();
      } finally {
        server.close();
        rmSync(output, { recursive: true, force: true });
      }
    }
  });

test("the introduction course resumes progress and opens its real practice exercises", { timeout: 210000 },
  /** Check course navigation, loaded offline images, and completion through the screen keyboard. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-intro-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    const errors = [];
    let browser;
    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const page = await browser.newPage({ locale: "nl-NL", viewport: { width: 390, height: 844 } });
      page.setDefaultTimeout(7500);
      page.on("pageerror", /** Collect unexpected application exceptions. */ error => errors.push(error.message));
      await page.goto("http://127.0.0.1:" + server.address().port);
      await page.getByRole("button", { name: "Overslaan", exact: true }).click();
      await page.getByRole("dialog", { name: "Wil je pianolessen volgen?" })
        .getByRole("button", { name: "Niet nu" }).click();
      const course = page.locator("#introLessons");

      // A returning user should see the reading course announcement even after seeing the original invitation.
      const returning = await browser.newPage({ locale: "nl-NL" });
      await returning.addInitScript(/** Simulate a user who already saw the original onboarding. */ () => {
        localStorage.setItem("pianoles.tourSeen", "true");
        localStorage.setItem("pianoles.intro-invitation-seen", "true");
      });
      await returning.goto("http://127.0.0.1:" + server.address().port);
      const invite = returning.getByRole("dialog", { name: "Nieuw in PianoLes: Muziek lezen" });
      await invite.getByRole("button", { name: "Bekijk de vervolglessen" }).click();
      await returning.getByRole("heading", { name: "Pianolessen", exact: true }).waitFor();
      await returning.reload();
      assert.equal(await returning.locator("#introInvitation").evaluate(dialog => dialog.open), false);
      await returning.close();

      /** Open the course through the ordinary menu entry. */
      async function openCourse() {
        await page.locator("#musicToggle").click();
        await page.locator("#openIntroLessons").click();
        await course.getByRole("heading", { name: "Pianolessen", exact: true }).waitFor();
      }

      await page.locator("#musicToggle").click();
      await page.locator("#screenInput").click();
      assert.equal(await page.locator("#openIntroLessons use").getAttribute("href"), "#icon-book-open");
      await page.locator("#openIntroLessons").click();
      await course.getByRole("button", { name: "Start les" }).click();
      await course.getByRole("heading", { name: "Zit ontspannen" }).waitFor();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("heading", { name: "Staan je voeten stevig?" }).waitFor();
      await page.waitForFunction(
        /** Verify the actual photo loaded on the feet step. */
        () => document.querySelector('#introBody img[src$="feet.webp"]').naturalWidth > 0);

      await course.getByRole("button", { name: "Sluiten", exact: true }).click();
      await page.reload();
      await openCourse();
      await course.getByRole("button", { name: "Ga verder", exact: true }).click();
      await course.getByRole("heading", { name: "Staan je voeten stevig?" }).waitFor();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Les afronden" }).click();
      await course.getByRole("button", { name: "Les 1 · Voorbereiding en houding · Les afgerond" }).waitFor();
      await course.getByRole("button", { name: "Start les" }).click();
      const next = course.getByRole("button", { name: "Verder", exact: true });
      assert.equal(await next.isEnabled(), false);
      const wrongBlackKey = course.getByRole("button", { name: "Zwarte toets 3", exact: true });
      await page.keyboard.press("Tab");
      await wrongBlackKey.focus();
      assert.equal(await wrongBlackKey.evaluate(
        /** Read the visible keyboard focus outline. */ key => getComputedStyle(key).outlineColor),
      "rgb(242, 200, 121)");
      await course.locator("#introTitle").focus();
      await wrongBlackKey.hover();
      assert.equal(await wrongBlackKey.evaluate(
        /** Read the pointer hover outline independently of focus. */ key => getComputedStyle(key).outlineColor),
      "rgb(242, 200, 121)");
      await wrongBlackKey.click();
      await course.getByRole("status").getByText("Probeer het nog eens.", { exact: false }).waitFor();
      await course.getByRole("button", { name: "Zwarte toets 6", exact: true }).click();
      await course.getByRole("button", { name: "Zwarte toets 6", exact: true }).click();
      assert.equal(await next.isEnabled(), false);
      await course.getByRole("button", { name: "Zwarte toets 7", exact: true }).click();
      await course.getByRole("button", { name: "Witte toets 9", exact: true }).click();
      await course.getByRole("status").getByText("Bijna!", { exact: false }).waitFor();
      await course.getByRole("button", { name: "Witte toets 8", exact: true }).click();
      await course.getByRole("status").getByText("Goed gedaan, je hebt de C gevonden!").waitFor();
      assert.deepEqual(await course.locator(".intro-c-selected").evaluateAll(
        /** Read the fill colors of both selected black keys and the selected white key. */
        keys => keys.map(key => getComputedStyle(key).backgroundColor)),
      ["rgb(217, 193, 224)", "rgb(121, 82, 128)", "rgb(121, 82, 128)"]);
      await page.clock.install();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      const ready = course.getByRole("button", { name: "Ik ben klaar", exact: true });
      await ready.waitFor();
      await page.waitForFunction(
        /** Verify the single-C illustration is visible before starting practice. */
        () => document.querySelector('#introBody img[src$="keys.webp"]')?.naturalWidth > 0);
      // The former eight-second timer must not dismiss the explanation.
      await page.clock.fastForward(8100);
      assert.equal(await ready.isVisible(), true);
      await ready.click();
      await page.locator("#lesson").getByRole("heading", { name: "Vind de C en speel op vier tellen", exact: true })
        .waitFor({ timeout: 12000 });
      await page.getByRole("button", { name: "Pauze", exact: true }).waitFor();
      await page.locator("#introReference").click();
      await course.getByRole("heading", { name: "Bekijk houding" }).waitFor();
      await page.waitForFunction(
        /** Check all three posture photos load in the reference window. */
        () => ["posture", "feet", "hand"].every(name =>
          document.querySelector('#introBody img[src$="/' + name + '.webp"]')?.naturalWidth > 0));
      await course.getByRole("button", { name: "Sluiten" }).click();
      await page.locator("#play").click();
      const { buildKeyboardLayout, selectKeyboardRange } =
        await import("../../app/src/main/web/keyboard-geometry.js");

      /**
       * Play the bundled guided exercise through the visible piano keys.
       * @param {Array<[number, string]>} notes MIDI targets and localized note names, in order
       * @param {number} onTimeCount number of notes to play before deliberately delaying the remaining ones
       */
      async function playGuidedNotes(notes, onTimeCount = notes.length) {
        await page.locator("#roll").scrollIntoViewIfNeeded();
        const roll = await page.locator("#roll").boundingBox();
        const range = selectKeyboardRange({
          lesson: { soloClef: "treble", fullKeyboardRange: { low: 60, high: 83 },
            focusedKeyboardRange: { low: 60, high: Math.max(...notes.map(([midi]) => midi)) } },
          width: roll.width, focused: false, preview: false
        });
        const keys = buildKeyboardLayout(range, roll.width, roll.height).keys;
        for (const [index, [midi, name]] of notes.entries()) {
          const key = keys.get(midi);
          await page.waitForFunction(
            /** Wait for the prompt for this note and its position in the exercise. */
            ({ label, expected }) => document.querySelector("#status").textContent === label &&
              document.querySelector("#progress").value === expected,
            { label: "Speel " + name + " om verder te gaan", expected: index }, { timeout: 8500 });
          if (index >= onTimeCount) await page.waitForTimeout(600);
          await page.mouse.move(roll.x + key.x + key.size / 2, roll.y + roll.height - 11);
          await page.mouse.down();
          await page.waitForFunction(
            /** Keep the key down until the existing score engine accepts it. */
            expected => document.querySelector("#progress").value === expected, index + 1, { timeout: 8500 });
          await page.mouse.up();
        }
      }

      /**
       * Verify the score and summary stay visible until the learner dismisses them.
       * @param {boolean} timed whether to inspect the timed result
       * @param {RegExp} expectedScore expected score text at the beginning of the line
       */
      async function readResult(timed, expectedScore = /^\d+\/\d+/) {
        const dialog = page.locator(timed ? "#performanceResult" : "#practiceResult");
        await dialog.waitFor({ timeout: 15000 });
        assert.match(await dialog.locator(timed ? "#performanceScore" : "#resultScore").innerText(), expectedScore);
        assert.ok((await dialog.locator(timed ? "#performanceSummary" : "#guidedSummary").innerText()).trim());
        assert.equal(await course.isVisible(), false);
        await dialog.getByRole("button", { name: timed ? "Sluiten" : "OK", exact: true }).click();
      }

      await playGuidedNotes(Array.from({ length: 4 }, /** Four repetitions of middle C. */ () => [60, "C4"]));
      await readResult(false);
      await course.getByRole("button", { name: "Les 2 · Vind de C en speel op vier tellen · Les afgerond" }).waitFor();
      const sticker = course.locator(".intro-badge");
      assert.equal(await sticker.count(), 0);
      await course.getByRole("button", { name: "Start les" }).click();
      await course.getByRole("heading", { name: "Leg drie vingers klaar" }).waitFor();
      const lessonIllustration = await course.locator("#introBody img").getAttribute("src");
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Speel mee" }).click();
      await page.locator("#lesson").getByRole("heading", { name: "Je eerste melodie", exact: true }).waitFor();
      await page.getByRole("button", { name: "Pauze", exact: true }).waitFor();
      await page.locator("#introReference").click();
      await course.getByRole("heading", { name: "Bekijk vingerzetting" }).waitFor();
      assert.equal(await course.locator("#introBody img").getAttribute("src"), lessonIllustration);
      await page.waitForFunction(
        /** Check the reference decodes the lesson's original keyboard illustration. */
        () => document.querySelector("#introBody img")?.naturalWidth > 0);
      await course.getByRole("button", { name: "Sluiten" }).click();
      await page.locator("#play").click();
      await playGuidedNotes([[60, "C4"], [62, "D4"], [64, "E4"], [62, "D4"], [60, "C4"]]);
      await readResult(false);
      await sticker.getByText("Eerste pianolessen", { exact: true }).waitFor();
      await course.getByRole("heading", { name: "Blijf op de tel", exact: true }).waitFor();
      await page.waitForFunction(
        /** Confirm the completion card and the sticker load their illustrations. */
        () => document.querySelector('#introBody .intro-card img[src$="/keys.webp"]')?.naturalWidth > 0 &&
          document.querySelector('#introBody .intro-badge img[src$="/badge-first.webp"]')?.naturalWidth > 0);
      const photo = await course.locator('.intro-card img[src$="/keys.webp"]').boundingBox();
      const stickerBox = await sticker.boundingBox();
      assert.ok(stickerBox.x > photo.x + photo.width / 2);
      assert.ok(stickerBox.y < photo.y && stickerBox.y + stickerBox.height > photo.y);
      const close = course.getByRole("button", { name: "Sluiten", exact: true });
      assert.ok((await close.boundingBox()).width < (await course.boundingBox()).width);
      await page.reload();
      await openCourse();
      await sticker.waitFor();
      await course.getByRole("button", { name: "Les 3 · Je eerste melodie · Les afgerond", exact: true }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Speel zelf" }).click();
      await page.getByRole("heading", { name: "Je eerste melodie", exact: true }).waitFor();
      await page.locator("#continuousPractice[aria-pressed=true]").waitFor({ state: "attached" });
      await page.getByRole("button", { name: "Pauze", exact: true }).waitFor();
      await readResult(true);
      await course.getByRole("heading", { name: "Pianolessen", exact: true }).waitFor({ timeout: 15000 });
      await sticker.waitFor();
      for (const failure of [2, 3]) {
        await course.getByRole("button", { name: "Les 3 · Je eerste melodie · Les afgerond", exact: true }).click();
        await course.getByRole("button", { name: "Verder", exact: true }).click();
        await course.getByRole("button", { name: "Speel zelf" }).click();
        await readResult(true);
        assert.equal(await page.evaluate(/** Read the persistent failure count for this checkpoint. */ () =>
          localStorage.getItem("pianoles.intro-failures.intro-first-melody")), String(failure));
      }
      await course.getByRole("button", { name: "Opnieuw proberen", exact: true }).waitFor();
      await course.getByRole("button", { name: "Bekijk de lesstap", exact: true }).click();
      await course.getByRole("heading", { name: "Links van twee zwarte toetsen", exact: true }).waitFor();
      await course.getByRole("button", { name: "Terug", exact: true }).click();
      await course.getByRole("button", { name: "Les 4 · Blijf op de tel" }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      assert.equal(await course.getByRole("button", { name: "Verder", exact: true }).isEnabled(), false);
      await course.getByRole("button", { name: "Op tel 3" }).click();
      await course.getByRole("status").getByText("Probeer het nog eens.", { exact: false }).waitFor();
      await course.getByRole("button", { name: "Op tel 4" }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("heading", { name: "Speel het ritme op C" }).waitFor();
      await course.getByRole("button", { name: "Speel mee" }).click();
      await page.locator("#lesson").getByRole("heading", { name: "Blijf op de tel", exact: true }).waitFor();
      const rhythmNotes = [[60, "C4"], [60, "C4"], [60, "C4"], [60, "C4"]];
      await playGuidedNotes(rhythmNotes, 0);
      await readResult(false, /^0\/4/);
      await course.getByRole("status").getByText("Behaal minimaal brons (50%) om de les af te ronden.").waitFor();
      await course.getByRole("button", { name: "Les 4 · Blijf op de tel", exact: true }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Op tel 4" }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      await course.getByRole("button", { name: "Speel mee" }).click();
      await playGuidedNotes(rhythmNotes, 2);
      await readResult(false, /^2\/4/);
      await course.getByRole("button", { name: "Les 4 · Blijf op de tel · Les afgerond" }).waitFor();
      await course.getByRole("heading", { name: "Lees je eerste noten", exact: true }).waitFor();
      await course.getByRole("button", { name: "Les 5 · Lees je eerste noten", exact: true }).click();
      await course.getByRole("button", { name: "Verder", exact: true }).click();
      const readingNext = course.getByRole("button", { name: "Verder", exact: true });
      for (const key of [1, 2, 3]) {
        assert.equal(await readingNext.isEnabled(), false);
        await course.getByRole("button", { name: "Witte toets 7", exact: true }).click();
        assert.equal(await readingNext.isEnabled(), false);
        await course.getByRole("button", { name: "Witte toets " + key, exact: true }).click();
        await readingNext.click();
      }
      await course.getByRole("heading", { name: "Lees lange, korte en stille tellen", exact: true }).waitFor();
      await readingNext.click();
      await course.getByRole("button", { name: "Lees de melodie uit les 3", exact: true }).click();
      await page.locator("#lesson.sheet-active").waitFor();
      await playGuidedNotes([[60, "C4"], [62, "D4"], [64, "E4"], [62, "D4"], [60, "C4"]]);
      await readResult(false);
      await course.getByRole("button", { name: "Speel mee", exact: true }).click();
      await playGuidedNotes([[64, "E4"], [62, "D4"], [60, "C4"], [62, "D4"], [62, "D4"], [60, "C4"]], 3);
      await readResult(false, /^3\/6/);
      const readingRow = course.getByRole("button", { name: "Les 5 · Lees je eerste noten · Les afgerond", exact: true });
      const medals = readingRow.locator(".intro-exercise-medal");
      await medals.nth(1).waitFor();
      assert.deepEqual(await medals.allTextContents(), ["🥇", "🥉"]);
      const checkBox = await readingRow.locator(".intro-completion").boundingBox();
      const medalBox = await medals.last().boundingBox();
      assert.ok(medalBox.x + medalBox.width <= checkBox.x + 1);
      await course.getByRole("heading", { name: "Speel met links", exact: true }).waitFor();

      await course.getByRole("button", { name: "Les 8 · Vijf vingers" }).click();
      const nextStep = course.getByRole("button", { name: "Verder", exact: true });
      await nextStep.click();
      for (const key of [4, 5]) {
        await course.getByRole("button", { name: "Witte toets " + key, exact: true }).click();
        await nextStep.click();
      }
      await course.getByRole("button", { name: "E naar G" }).click();
      await nextStep.click();
      const primary = course.locator("#introActions .intro-primary");
      assert.equal(await primary.innerText(), "Speel mee");
      assert.equal(await course.getByRole("button", { name: "Van blad spelen", exact: true }).isEnabled(), false);
      await primary.click();
      await playGuidedNotes([[60, "C4"], [62, "D4"], [64, "E4"], [67, "G4"],
        [65, "F4"], [64, "E4"], [62, "D4"], [60, "C4"]]);
      await readResult(false);
      await course.getByRole("button", { name: "Speel mee", exact: true }).waitFor();
      assert.equal(await primary.innerText(), "Van blad spelen");
      await page.reload();
      await openCourse();
      await course.getByRole("button", { name: "Les 8 · Vijf vingers", exact: true }).click();
      await nextStep.click();
      for (const key of [4, 5]) {
        await course.getByRole("button", { name: "Witte toets " + key, exact: true }).click();
        await nextStep.click();
      }
      await course.getByRole("button", { name: "E naar G" }).click();
      await nextStep.click();
      assert.equal(await primary.innerText(), "Van blad spelen");
      await page.evaluate(/** Observe the note halo drawn by the score renderer. */ () => {
        const keyboard = document.querySelector("#roll").getContext("2d");
        const fillText = keyboard.fillText;
        window.readingKeys = new Set();
        keyboard.fillText = /** Record key names drawn along the bottom of the piano. */ function(label, x, y, ...rest) {
          if (y > this.canvas.getBoundingClientRect().height - 20) window.readingKeys.add(label);
          return fillText.call(this, label, x, y, ...rest);
        };
        const addStop = CanvasGradient.prototype.addColorStop;
        CanvasGradient.prototype.addColorStop = /** Record a visible note highlight. */ function(offset, color) {
          if (color === "#aa7addbf" || color === "#ffb300bf") window.readingNoteLit = true;
          return addStop.call(this, offset, color);
        };
      });
      await primary.click();
      await page.waitForFunction(/** Wait for the sight-reading gate without playing. */ () =>
        document.querySelector("#status").textContent.startsWith("Speel "), null, { timeout: 12000 });
      assert.equal(await page.evaluate(/** No hint should reveal the answer. */ () => Boolean(window.readingNoteLit)), false);

      const keyNames = await page.evaluate(/** Read labels before the learner presses a key. */ () => [...window.readingKeys]);
      for (const pitch of ["C4", "D4", "E4", "F4", "G4"]) assert.ok(keyNames.includes(pitch), pitch);

      await page.reload();
      await openCourse();
      await course.getByRole("button", { name: "Les 10 · Twee handen samen" }).click();
      await nextStep.click();
      await course.getByRole("button", { name: "Voorbeeld A", exact: true }).click();
      await nextStep.click();
      await course.getByRole("button", { name: "Oefen rechts" }).click();
      await playGuidedNotes([[60, "C4"], [62, "D4"], [64, "E4"], [62, "D4"], [60, "C4"]]);
      await readResult(false);
      await course.waitFor({ state: "visible" });
      assert.equal(await primary.innerText(), "Speel mee");
      await primary.click();

      // Play the full duet with two simultaneous screen contacts on both downbeats.
      const touch = await page.context().newCDPSession(page);
      const { focusedKeyboardRange } = await import("../../app/src/main/web/keyboard-geometry.js");
      await page.locator("#roll").scrollIntoViewIfNeeded();
      const bounds = await page.locator("#roll").boundingBox();
      const duetRange = selectKeyboardRange({
        lesson: { fullKeyboardRange: { low: 48, high: 71 }, focusedKeyboardRange: focusedKeyboardRange(48, 64) },
        width: bounds.width, focused: await page.locator("#keyboardFocus").isChecked(), preview: false
      });
      const duetKeys = buildKeyboardLayout(duetRange, bounds.width, bounds.height).keys;
      const attacks = [[48, 60], [62], [64], [62], [48, 60]];
      for (const [index, pitches] of attacks.entries()) {
        await page.waitForFunction(
          /** Wait for the guided exercise to reach each onset. */
          expected => document.querySelector("#status").textContent.endsWith("om verder te gaan") &&
            document.querySelector("#progress").value === expected, index, { timeout: 10000 });
        const touchPoints = pitches.map(/** Press the middle of each white key. */ midi => {
          const key = duetKeys.get(midi);
          return { x: bounds.x + key.x + key.size / 2, y: bounds.y + bounds.height - 11 };
        });
        await touch.send("Input.dispatchTouchEvent", { type: "touchStart", touchPoints });
        await page.waitForFunction(/** Hold the chord until accepted. */
          expected => document.querySelector("#progress").value === expected, index + 1);
        await touch.send("Input.dispatchTouchEvent", { type: "touchEnd", touchPoints: [] });
      }
      await touch.detach();
      await readResult(false);
      await course.waitFor({ state: "visible" });
      assert.equal(await primary.innerText(), "Speel zelf");
      assert.deepEqual(errors, []);
    } finally {
      try {
        await browser?.close();
      } finally {
        server.close();
        rmSync(output, { recursive: true, force: true });
      }
    }
  });

test("theory lessons check answers on the keyboard and finish with played chords", { timeout: 60000 },
  /** Solve assignments with a mistake, then play a chord exercise on a simulated MIDI keyboard. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-theory-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    const errors = [];
    let browser;
    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const page = await browser.newPage({ locale: "en-GB", viewport: { width: 390, height: 844 } });
      page.setDefaultTimeout(10000);
      page.on("pageerror", /** Collect unexpected script errors. */ error => errors.push(error.message));
      await page.addInitScript(/** Provide a simulated piano and resume lesson 25 at its exercise. */ () => {
        const access = new EventTarget();
        const piano = new EventTarget();
        piano.name = "Test piano";
        piano.state = "connected";
        piano.open = /** Accept the connection immediately. */ async () => piano;
        piano.close = /** Release nothing. */ async () => piano;
        access.inputs = new Map([["piano", piano]]);
        navigator.permissions.query = /** Report an already granted MIDI permission. */ async () => ({ state: "granted" });
        navigator.requestMIDIAccess = /** Provide the simulated instrument. */ async () => access;
        window.sendMidi = /** Deliver one key change to the lesson. */ (status, pitch, velocity) => {
          piano.onmidimessage?.({ data: new Uint8Array([status, pitch, velocity]) });
        };
        localStorage.setItem("pianoles.tourSeen", "true");
        localStorage.setItem("pianoles.preferences", JSON.stringify({ practiceInput: "midi", countIn: false }));
      });
      await page.goto("http://127.0.0.1:" + server.address().port);
      await page.locator('#introInvitation button[value="later"]').click();
      await page.locator("#musicToggle").click();
      await page.locator("#openIntroLessons").click();
      const course = page.locator("#introLessons");
      const next = course.getByRole("button", { name: "Next", exact: true });

      /**
       * Press a key of the assignment.
       * @param {string} name accessible name before the key is found
       */
      async function press(name) {
        // Black keys overlap the upper part of their white neighbours.
        const y = name.startsWith("Black") ? 10 : 110;
        await course.getByRole("button", { name, exact: true }).click({ position: { x: 4, y } });
      }

      await course.getByRole("button", { name: /^Lesson 21 / }).click();
      await next.click();
      assert.equal(await next.isEnabled(), false);
      await course.getByText("Task 1 of 4", { exact: true }).waitFor();
      await press("White key 2");
      await course.getByRole("status").getByText("Not yet.", { exact: false }).waitFor();
      for (const [index, key] of ["Black key 1", "White key 4", "White key 3", "Black key 3"].entries()) {
        if (index === 3) {
          await press("White key 4");
          await course.getByRole("status").getByText("E to F is only a half step.", { exact: false }).waitFor();
        }
        await press(key);
        if (index < 3) await course.getByRole("button", { name: "Next task", exact: true }).click();
      }
      await course.getByText("Right first time: 2 of 4.", { exact: true }).waitFor();
      assert.equal(await course.locator(".intro-c-selected").innerText(), "F♯");
      assert.equal(await next.isEnabled(), true);
      await course.getByRole("button", { name: "Practise again", exact: true }).click();
      await course.getByText("Task 1 of 4", { exact: true }).waitFor();
      assert.equal(await next.isEnabled(), true);

      await page.evaluate(/** Resume the first chord lesson at its final step. */ () => {
        localStorage.setItem("pianoles.intro-lessons", JSON.stringify({ "intro-theory-5": { done: false, step: 3 } }));
      });
      await page.reload();
      await page.locator("#musicToggle").click();
      await page.locator("#openIntroLessons").click();
      await course.getByRole("button", { name: /^Lesson 25 / }).click();
      for (const answers of [["White key 3", "White key 5"], ["White key 6", "White key 8"], ["White key 7", "White key 9"]]) {
        if (answers[0] === "White key 3") await next.click();
        for (const key of answers) await press(key);
        if (answers[0] !== "White key 7") await course.getByRole("button", { name: "Next task", exact: true }).click();
      }
      await next.click();
      for (let round = 0; round < 3; round++) {
        const picture = await course.locator(".intro-round img").getAttribute("src");
        const chord = { c: "C (C–E–G)", f: "F (F–A–C)", g: "G (G–B–D)" }[picture.match(/triad-([cfg])/)[1]];
        await course.getByRole("button", { name: chord, exact: true }).click();
        if (round < 2) await course.getByRole("button", { name: "Next task", exact: true }).click();
      }
      await course.getByText("Right first time: 3 of 3.", { exact: true }).waitFor();
      await next.click();
      await course.getByText("Playing on the screen?", { exact: false }).waitFor();
      await course.locator("#introActions .intro-primary").click();
      const chords = [[60, 64, 67], [60, 64, 67], [65, 69, 72], [65, 69, 72], [67, 71, 74], [67, 71, 74], [60, 64, 67]];
      for (const [index, pitches] of chords.entries()) {
        await page.waitForFunction(/** Wait until this chord holds the lesson clock. */ expected =>
          document.querySelector("#status").textContent.endsWith(" to continue")
            && document.querySelector("#progress").value === expected, index);
        await page.evaluate(/** Press the complete chord. */ notes => {
          for (const note of notes) window.sendMidi(0x90, note, 90);
        }, pitches);
        await page.waitForFunction(/** Hold the chord until it is accepted. */ expected =>
          document.querySelector("#progress").value !== expected, index);
        await page.evaluate(/** Release the complete chord. */ notes => {
          for (const note of notes) window.sendMidi(0x80, note, 0);
        }, pitches);
      }
      await page.locator("#practiceResult").waitFor({ timeout: 15000 });
      assert.match(await page.locator("#resultScore").innerText(), /^21\/21/);
      await page.locator("#practiceResult").getByRole("button", { name: "OK", exact: true }).click();
      await course.getByRole("button", { name: /^Lesson 25 .*Lesson complete$/ }).waitFor();
      assert.deepEqual(errors, []);
    } finally {
      try {
        await browser?.close();
      } finally {
        server.close();
        rmSync(output, { recursive: true, force: true });
      }
    }
  });

test("a learner can choose bars and repeat them in both displays", { timeout: 60000 },
  /** Practise and listen to a short passage with the real transport, score and history. */ async () => {
    const output = mkdtempSync(path.join(tmpdir(), "pianoles-passage-"));
    const bundle = path.join(output, "app.min.js");
    const server = createLessonServer(bundle);
    const errors = [];
    let browser;

    try {
      execFileSync("bash", [path.join(PROJECT, "scripts/bundle-web.sh"), bundle], { stdio: "inherit" });
      server.listen(0, "127.0.0.1");
      await once(server, "listening");
      browser = await chromium.launch({ executablePath: process.env.PIANOLES_CHROMIUM });
      const page = await browser.newPage({ locale: "en-GB", viewport: { width: 1100, height: 800 } });
      page.setDefaultTimeout(10000);
      page.on("pageerror", /** Collect unexpected script errors during the workflow. */ error => errors.push(error));
      await page.addInitScript(/** Open Frère Jacques at a fast tempo with a simulated MIDI keyboard. */ () => {
        const access = new EventTarget();
        const piano = new EventTarget();
        piano.name = "Test piano";
        piano.state = "connected";
        piano.open = /** Accept the connection immediately. */ async () => piano;
        piano.close = /** Release nothing. */ async () => piano;
        access.inputs = new Map([["piano", piano]]);
        navigator.permissions.query = /** Report an already granted MIDI permission. */ async () => ({ state: "granted" });
        navigator.requestMIDIAccess = /** Provide the simulated instrument. */ async () => access;
        window.sendMidi = /** Deliver one key change to the lesson. */ (status, pitch, velocity) => {
          piano.onmidimessage?.({ data: new Uint8Array([status, pitch, velocity]) });
        };
        if (localStorage.getItem("pianoles.preferences")) return;
        localStorage.setItem("pianoles.tourSeen", "true");
        localStorage.setItem("pianoles.preferences", JSON.stringify({
          song: "vader-jacob", hands: "1", practiceInput: "midi", countIn: false, speed: "2.5"
        }));
      });
      await page.goto("http://127.0.0.1:" + server.address().port);
      await page.locator('#introInvitation button[value="later"]').click();
      const picker = page.getByRole("dialog", { name: "Choose a section to practise" });
      const first = picker.getByLabel("From bar");
      const last = picker.getByLabel("To bar");
      const own = picker.getByRole("button", { name: /Your own passage/ });

      /** Read the finished attempts from the local practice history. */
      function completedAttempts() {
        return page.evaluate(/** Query the history store used by the lesson. */ () => new Promise((resolve, reject) => {
          const request = indexedDB.open("pianoles.practice-history", 1);
          request.onerror = /** Report a failed connection. */ () => reject(request.error);
          request.onsuccess = /** Return only attempts that reached the end. */ () => {
            const query = request.result.transaction("attempts").objectStore("attempts").getAll();
            query.onsuccess = /** Filter the saved rows. */ () => {
              request.result.close();
              resolve(query.result.filter(/** Keep completed rounds. */ row => row.status === "completed"));
            };
          };
        }));
      }

      /**
       * Play one target of the first bar after the lesson asks for it.
       * @param {number} index Zero-based target in this round.
       * @param {number} pitch MIDI pitch to play.
       * @param {string} name Printed pitch name.
       */
      async function playNote(index, pitch, name) {
        await page.waitForFunction(/** Wait until this target holds the lesson clock. */
          ({ index, name }) => document.querySelector("#status").textContent === "Play " + name + " to continue"
            && document.querySelector("#progress").value === index, { index, name });
        await page.evaluate(/** Press the simulated key. */ midi => window.sendMidi(0x90, midi, 90), pitch);
        await page.waitForFunction(/** Keep the key down until the lesson moves on. */
          index => document.querySelector("#progress").value !== index, index);
        await page.evaluate(/** Release the simulated key. */ midi => window.sendMidi(0x80, midi, 0), pitch);
      }

      await page.locator("#choosePhrase").click();
      await own.click();
      assert.equal(await picker.getByRole("switch", { name: "Repeat automatically" }).isChecked(), true);
      assert.equal(await picker.locator("#phrasePartControl").isVisible(), false);
      await first.selectOption({ label: "4" });
      assert.equal(await last.inputValue(), await first.inputValue());
      await first.selectOption({ label: "1" });
      await last.selectOption({ label: "1" });
      await picker.getByRole("button", { name: "Apply" }).click();
      assert.equal(await page.locator("#phraseTitle").innerText(), "Bar 1");
      assert.equal(await page.locator("#count").innerText(), "0 / 4");
      assert.equal(await page.locator("#hands").inputValue(), "1");

      for (const mode of ["#rollMode", "#sheetMode"]) {
        await page.locator(mode).evaluate(/** Select the display through its settings button. */ element => element.click());
        await page.locator("#reset").click();
        await page.locator("#play").click();
        for (const [index, [pitch, name]] of [[60, "C4"], [62, "D4"], [64, "E4"], [60, "C4"]].entries()) {
          await playNote(index, pitch, name);
        }
        await page.locator("#bestScore").getByText(/^Round 2 · previous round: /).waitFor();
        assert.equal(await page.locator("#practiceResult").isVisible(), false);
        await playNote(0, 60, "C4");
      }
      const rounds = await completedAttempts();
      assert.equal(rounds.length, 2);
      for (const row of rounds) {
        assert.equal(row.adaptive, true);
        assert.equal(row.handMode, "one");
        assert.deepEqual(row.measures, [[1, 0, 2960]]);
      }

      await page.locator("#hands").evaluate(/** Switch hand mode through its settings control. */ element => {
        element.value = "2";
        element.dispatchEvent(new Event("change"));
      });
      assert.equal(await page.locator("#phraseTitle").innerText(), "Bar 1");
      assert.equal(await page.locator("#legend").isVisible(), true);

      await page.locator("#preview").click();
      await page.waitForFunction(/** Observe the end of the first listening round. */
        () => document.querySelector("#progress").value >= document.querySelector("#progress").max - 1);
      await page.waitForFunction(/** Observe the automatic return to the beginning. */
        () => document.querySelector("#progress").value <= 2);
      assert.equal(await page.locator("#status").innerText(), "Playing");
      await page.locator("#preview").click();

      await page.locator("#continuousPractice").evaluate(/** Select play at tempo. */ element => element.click());
      await page.locator("#play").click();
      await page.locator("#performanceResult[open]").waitFor();
      assert.equal((await completedAttempts()).length, 3, "an unattended round should not repeat");
      await page.locator("#performanceResult").evaluate(/** Dismiss the result. */ element => element.close());

      await page.locator("#choosePhrase").click();
      await picker.getByRole("button", { name: "Whole piece", exact: true }).click();
      assert.equal(await picker.locator("#passageControls").isVisible(), false);
      await picker.getByRole("button", { name: "Apply" }).click();
      assert.equal(await page.locator("#phraseTitle").innerText(), "Whole piece");
      assert.deepEqual(errors, []);
    } finally {
      await browser?.close();
      server.close();
      rmSync(output, { recursive: true, force: true });
    }
  });
