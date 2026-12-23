import sections from "../assets/intro/music-symbols.json" with { type: "json" };
import { text } from "./translations.js";

/**
 * Render the offline reference using the current interface language.
 * @param {HTMLElement} content scrollable dialog body to replace
 */
export function renderMusicSymbols(content) {
  content.replaceChildren();
  for (const section of sections) {
    const heading = document.createElement("h3");
    const explanation = document.createElement("p");
    heading.textContent = text(section.heading);
    explanation.textContent = text(section.body);
    content.append(heading);
    if (section.image) {
      const example = document.createElement("img");
      example.src = "intro/" + section.image + ".webp";
      example.alt = "";
      content.append(example);
    }
    content.append(explanation);
  }
}
