import english from "../assets/languages/en.json" with { type: "json" };
import dutch from "../assets/languages/nl.json" with { type: "json" };

import french from "../assets/languages/fr.json" with { type: "json" };
import spanish from "../assets/languages/es.json" with { type: "json" };
import german from "../assets/languages/de.json" with { type: "json" };

const dictionaries = new Map([["en", english], ["nl", dutch], ["fr", french], ["es", spanish], ["de", german]]);
const CREDIT_MESSAGE = /\{\{([a-z0-9_]+)((?:\|[^{}|]+)*)\}\}/g;
const LANGUAGE_KEY = "pianoles.language";
let language = "nl";

/**
 * Resolve a supported preference or the primary browser language.
 * @param {string} preference Saved language code or "system".
 * @param {string} systemLanguage Browser language tag.
 * @returns {string} Supported language code to display.
 */
export function resolveLanguage(preference, systemLanguage) {
  if (dictionaries.has(preference)) return preference;
  const systemCode = systemLanguage?.split(/[-_]/)[0].toLowerCase();
  return dictionaries.has(systemCode) ? systemCode : "en";
}

/** Return the language currently displayed by the lesson. */
export function currentLanguage() {
  return language;
}

/**
 * Look up a message and replace positional placeholders in a single pass.
 * @param {string} key Shared catalog key.
 * @param {...(string|number)} values Values for {1}, {2}, and later placeholders.
 * @returns {string} The localized message.
 */
export function text(key, ...values) {
  return (dictionaries.get(language)[key] ?? english[key] ?? key).replace(/\{([1-9][0-9]*)\}/g,
    /** Substitute one value without interpreting any placeholders inside it. */
    (placeholder, index) => String(values[Number(index) - 1] ?? placeholder));
}

/**
 * Render translated text in the trusted, shared music attribution template.
 * @param {string} template Bundled HTML with {{key|argument}} markers.
 * @returns {string} Attribution with its original links and translated descriptions.
 */
export function translateCredits(template) {
  return template.replace(CREDIT_MESSAGE, /** Resolve an attribution message and its optional arguments. */ (_, key, args) =>
    text(key, ...args.split("|").slice(1)));
}

/** Apply bundled translations before attaching the lesson and its event handlers. */
export function initializeTranslations() {
  const picker = document.getElementById("languagePreference");
  const dialog = document.getElementById("languageDialog");
  const status = document.getElementById("languageStatus");
  const choices = dialog.querySelectorAll("[data-language]");
  let preference = "system";
  try {
    preference = localStorage.getItem(LANGUAGE_KEY) ?? preference;
  } catch {
    // Use the browser language when storage is unavailable.
  }
  if (!dictionaries.has(preference)) preference = "system";
  language = resolveLanguage(preference, navigator.language);
  document.documentElement.lang = language;
  picker.textContent = text(preference === "system" ? "system_language" : "language_" + preference);
  for (const node of document.querySelectorAll("[data-message]")) {
    node.textContent = text(node.dataset.message);
  }
  for (const attribute of ["aria-label", "placeholder", "title"]) {
    for (const node of document.querySelectorAll("[data-message-" + attribute + "]")) {
      node.setAttribute(attribute, text(node.getAttribute("data-message-" + attribute)));
    }
  }
  for (const node of document.querySelectorAll("[data-message-html]")) {
    // These messages are authored markup bundled with the app, never user input.
    node.innerHTML = text(node.dataset.messageHtml);
  }
  picker.addEventListener("click", /** Open the language choices at the saved preference. */ () => {
    status.textContent = "";
    for (const choice of choices) {
      choice.setAttribute("aria-pressed", String(choice.dataset.language === preference));
    }
    dialog.showModal();
    dialog.querySelector('[aria-pressed="true"]').focus();
  });
  for (const choice of choices) {
    choice.addEventListener("click", /** Persist the choice and rebuild the lesson if the language changes. */ () => {
      const requested = choice.dataset.language;
      try {
        localStorage.setItem(LANGUAGE_KEY, requested);
      } catch {
        status.textContent = text("language_storage_error");
        return;
      }
      preference = requested;
      dialog.close();
      picker.textContent = text(preference === "system" ? "system_language" : "language_" + preference);
      if (resolveLanguage(preference, navigator.language) !== language) location.reload();
    });
  }
}
