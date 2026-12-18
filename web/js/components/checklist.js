import { escapeHtml } from "../utils.js";
import { toast } from "../ui.js";
import { speciesHref } from "./species-card.js";

function exportSeen(seen, location) {
  const rows = [["Common name", "Scientific name", "iNaturalist taxon ID", "Marked at (UTC)", "Search area", "Radius (km)"]];
  for (const bird of seen.values()) {
    rows.push([bird.commonName, bird.scientificName, bird.id, bird.time, location.name, location.radius]);
  }
  const quote = (value) => {
    const text = String(value).replace(/^([\s]*[=+@-])/, "'$1");
    return `"${text.replaceAll('"', '""')}"`;
  };
  const csv = rows.map(row => row.map(quote).join(",")).join("\r\n");
  const link = document.createElement("a");
  link.href = URL.createObjectURL(new Blob(["\uFEFF", csv], { type: "text/csv;charset=utf-8" }));
  link.download = "birdscope-seen.csv";
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

export function createChecklist(panel, location) {
  const key = `bs:seen:v1:${location.lat}:${location.lng}:${location.radius}`;
  let seen = new Map();
  try {
    seen = new Map(JSON.parse(localStorage.getItem(key) || "[]"));
  } catch {
    // Still allow an in-memory checklist when storage is unavailable.
  }

  panel.innerHTML = `
    <div><strong aria-live="polite"></strong>
    <p>For this location and radius · Saved in this browser</p></div>
    <button type="button" class="btn btn-secondary">Export seen birds (CSV)</button>`;
  const download = panel.querySelector("button");
  download.addEventListener("click", () => exportSeen(seen, location));
  function update() {
    panel.querySelector("strong").textContent = `${seen.size} species seen`;
    download.disabled = !seen.size;
  }
  update();

  return function renderChecklist(results, list) {
    results.innerHTML = `<ul class="field-list">${list.map(bird => `
      <li>
        <label>
          <input type="checkbox" value="${Number(bird.id)}" ${seen.has(bird.id) ? "checked" : ""}>
          <span><strong>${escapeHtml(bird.commonName)}</strong>
            <i>${escapeHtml(bird.scientificName)}</i></span>
        </label>
        <a href="${speciesHref(bird.id, location)}" aria-label="View ${escapeHtml(bird.commonName)}">Details →</a>
      </li>`).join("")}</ul>`;
    results.querySelector("ul").addEventListener("change", ({ target }) => {
      const bird = list.find(item => item.id === Number(target.value));
      if (!bird) return;
      const { id, commonName, scientificName } = bird;
      if (target.checked) seen.set(id, { id, commonName, scientificName, time: new Date().toISOString() });
      else seen.delete(id);
      update();
      try {
        localStorage.setItem(key, JSON.stringify([...seen]));
      } catch {
        panel.querySelector("p").textContent = "Temporary list · Export before leaving this page";
        toast("Browser storage unavailable. Export your checklist before leaving.", "error");
      }
    });
  };
}
