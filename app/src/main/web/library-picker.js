/**
 * Create a selectable row for a piece or phrase. The selected row carries
 * both a visible checkmark and a pressed state for assistive technology.
 * @param {string} title Primary row label.
 * @param {string} detail Secondary description, if available.
 * @param {boolean} selected Whether this row matches the current selection.
 * @param {function(): void} choose Action to take on activation.
 * @param {string} [duration] Optional duration for a catalog row.
 * @returns {HTMLButtonElement} Keyboard-accessible selection row.
 */
export function makePickerRow(title, detail, selected, choose, duration) {
  const row = document.createElement("button");
  const text = document.createElement("span");
  const name = document.createElement("strong");
  row.type = "button";
  row.className = "library-row";
  row.setAttribute("aria-pressed", String(selected));
  name.textContent = title;
  text.append(name);
  if (detail) {
    const description = document.createElement("small");
    description.textContent = detail;
    text.append(description);
  }
  row.append(text);
  if (duration !== undefined) {
    const time = document.createElement("span");
    time.className = "library-duration";
    time.textContent = duration;
    row.append(time);
  }
  const check = document.createElement("span");
  check.className = "library-check";
  check.setAttribute("aria-hidden", "true");
  if (selected) check.append(makePickerIcon("check"));
  row.append(check);
  row.addEventListener("click", choose);
  return row;
}

/**
 * Create a decorative Font Awesome icon for a labeled library control.
 * @param {string} name Symbol name without the icon prefix.
 * @returns {SVGSVGElement} Icon excluded from the accessibility tree.
 */
export function makePickerIcon(name) {
  const namespace = "http://www.w3.org/2000/svg";
  const icon = document.createElementNS(namespace, "svg");
  const use = document.createElementNS(namespace, "use");
  icon.setAttribute("class", "control-icon");
  icon.setAttribute("aria-hidden", "true");
  use.setAttribute("href", "#icon-" + name);
  icon.append(use);
  return icon;
}

/**
 * Normalize search text so accented composer names also match plain input.
 * @param {string} text Search query or catalog label.
 * @returns {string} Case-insensitive text with diacritical marks removed.
 */
export function normalizeSearchText(text) {
  return text.toLowerCase().normalize("NFD").replace(/\p{M}/gu, "");
}
