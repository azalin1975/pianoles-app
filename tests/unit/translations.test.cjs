const assert = require("node:assert/strict");
const test = require("node:test");

const english = require("../../app/src/main/assets/languages/en.json");
const { resolveLanguage } = require("../../app/src/main/web/translations.js");

test("all catalogues have the same keys and formatting arguments",
  /** Catch incomplete translations and lost dynamic values before bundling. */ () => {
    for (const locale of ["nl", "fr", "es", "de"]) {
      const dictionary = require("../../app/src/main/assets/languages/" + locale + ".json");
      assert.deepEqual(Object.keys(dictionary).sort(), Object.keys(english).sort(), locale);
      for (const [key, value] of Object.entries(dictionary)) {
        const placeholders = /\{[1-9][0-9]*\}/g;
        assert.deepEqual((value.match(placeholders) ?? []).sort(), (english[key].match(placeholders) ?? []).sort(), locale + ": " + key);
      }
    }
  });

test("language preference takes precedence and unsupported locales fall back to English",
  /** Check both supported regional tags and system fallback. */ () => {
    assert.equal(resolveLanguage("system", "nl-BE"), "nl");
    assert.equal(resolveLanguage("system", "en-GB"), "en");
    assert.equal(resolveLanguage("system", "fr-CA"), "fr");
    assert.equal(resolveLanguage("system", "es-MX"), "es");
    assert.equal(resolveLanguage("system", "de-AT"), "de");
    assert.equal(resolveLanguage("system", "it-IT"), "en");
    assert.equal(resolveLanguage(undefined, undefined), "en");
    assert.equal(resolveLanguage("en", "nl-NL"), "en");
    assert.equal(resolveLanguage("nl", "en-GB"), "nl");
  });
