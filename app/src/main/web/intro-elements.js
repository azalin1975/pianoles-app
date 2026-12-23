import { text } from "./translations.js";

/**
 * Append a localized heading or description.
 * @param {HTMLElement} parent container
 * @param {string} tag semantic element name
 * @param {string} key localization key
 * @param {string} [className] styling for a particular heading or description
 */
export function addText(parent, tag, key, className) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  node.textContent = text(key);
  parent.append(node);
}

/**
 * Display an offline illustration whose instructions are supplied by nearby text.
 * @param {HTMLElement} parent container
 * @param {string} name course asset basename
 * @param {string} [alt] accessible description for an interactive notation example
 */
export function addImage(parent, name, alt) {
  const image = document.createElement("img");
  image.src = "intro/" + name + ".webp";
  image.alt = alt ? text(alt) : "";
  image.addEventListener("error", /** Keep text visible if an image is unavailable. */ () => image.remove(), { once: true });
  parent.append(image);
}

/**
 * Append a course action using the shared color and touch geometry.
 * @param {HTMLElement} parent container
 * @param {string} label localized button text
 * @param {boolean} primary whether the button is the main action
 * @param {function(): void} onClick action to invoke
 * @returns {HTMLButtonElement} appended action
 */
export function addButton(parent, label, primary, onClick) {
  const button = document.createElement("button");
  button.type = "button";
  button.textContent = label;
  button.classList.toggle("intro-primary", primary);
  button.addEventListener("click", onClick);
  parent.append(button);
  return button;
}
