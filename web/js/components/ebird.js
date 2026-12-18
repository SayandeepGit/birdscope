import { escapeHtml, formatNumber, MONTHS } from "../utils.js";

// Public server address only. Never put a Cornell key in the static site.
const RECENT_URL = "https://birdscope-ebird.onrender.com/recent";
const EOD = "4fa7b334-ce0d-4e88-aaae-2e0c138d049e";
const external = (href, label) =>
  `<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">${escapeHtml(label)} ↗</a>`;

export function birdLinks(name, code = "") {
  const species = /^[a-z0-9]+$/i.test(code);
  return [
    external(species ? `https://ebird.org/species/${code}` : "https://ebird.org/explore", species ? "eBird profile" : "Explore eBird"),
    external("https://ebird.org/media/catalog" + (species ? `?taxonCode=${code}` : ""), "Macaulay Library"),
    external("https://xeno-canto.org/explore?query=" + encodeURIComponent(name), "Xeno-canto audio"),
    external("https://www.gbif.org/species/search?q=" + encodeURIComponent(name), "GBIF species"),
  ].join(" ");
}

// Geodesic circle approximated by an inscribed counterclockwise 48-gon.
// Avoid wrapping a small search across the entire world at the date line.
export function footprint({ lat, lng, radius }) {
  const rad = Math.PI / 180;
  const phi = lat * rad;
  const d = radius / 6371.0088;
  if (Math.abs(phi) + d >= Math.PI / 2) return null;
  const points = [];
  for (let i = 0; i < 48; i++) {
    const bearing = -i * Math.PI / 24;
    const y = Math.asin(Math.sin(phi) * Math.cos(d) + Math.cos(phi) * Math.sin(d) * Math.cos(bearing));
    const x = lng + Math.atan2(Math.sin(bearing) * Math.sin(d) * Math.cos(phi),
      Math.cos(d) - Math.sin(phi) * Math.sin(y)) / rad;
    if (Math.abs(x) > 180) return null;
    points.push(`${x.toFixed(5)} ${(y / rad).toFixed(5)}`);
  }
  return `POLYGON((${points.join(",")},${points[0]}))`;
}

export function archiveParams(location, name) {
  const geometry = footprint(location);
  if (!geometry) return null;
  const params = new URLSearchParams({
    datasetKey: EOD, geometry, occurrenceStatus: "PRESENT",
    hasGeospatialIssue: "false", facet: "month", facetLimit: "12", limit: "20",
  });
  if (name) params.set("scientificName", name);
  return params;
}

export function archiveMarkup(data, location) {
  if (!Number.isSafeInteger(data.count) || data.count < 0) throw new Error("Invalid GBIF response");
  if (!data.count) return "<p>No matching eBird records in this archive search. Try a larger radius.</p>";
  const months = Array(12).fill(0);
  for (const item of data.facets?.[0]?.counts || []) {
    const index = Number(item.name) - 1;
    if (Number.isInteger(index) && index >= 0 && index < 12 && Number.isSafeInteger(item.count)) months[index] = item.count;
  }
  const peak = Math.max(...months);
  const bars = months.map((count, i) => {
    const label = `${MONTHS[i]} · ${formatNumber(count)} records`;
    return `<li tabindex="0" aria-label="${label}" title="${label}">
      <span style="height:${100 * count / (peak || 1)}%"></span><small>${MONTHS[i]}</small></li>`;
  });
  const records = (data.results || []).filter(row => /^\d+$/.test(row.key)).map(row => {
    const label = row.species || row.scientificName || "Bird";
    return `<li>${external("https://www.gbif.org/occurrence/" + row.key, label)}
      <span>${escapeHtml((row.eventDate || "").slice(0, 10))}</span></li>`;
  });
  return `<p><strong>${formatNumber(data.count)} records</strong> within approximately ${location.radius} km
    ${peak ? ` · Peak reporting in ${MONTHS[months.indexOf(peak)]}` : ""}</p>
    ${peak ? `<ol class="ebird-months" aria-label="Archived records by month across all years">${bars.join("")}</ol>` : ""}
    <p class="ebird-note">All years combined. Record counts reflect reporting effort and do not measure bird abundance.</p>
    ${records.length ? `<details><summary>Sample archive records (${records.length})</summary>
      <ul class="ebird-sample">${records.join("")}</ul></details>` : ""}`;
}

export function recentMarkup(rows, name = "") {
  if (!Array.isArray(rows)) throw new Error("Invalid eBird response");
  const birds = rows.filter(row => !name || row.sciName === name);
  if (!birds.length) return "<p>No recent matching reports. Scientific names can differ between sources.</p>";
  return `<p>Latest report per species · Past 14 days · ${birds.length} species</p>
    <div class="ebird-reports">${birds.map(row => `<article>
      <strong>${escapeHtml(row.comName)}</strong> <i>${escapeHtml(row.sciName)}</i>
      <p>${escapeHtml(row.obsDt)} · ${escapeHtml(row.locName)}</p>
      <div class="bird-links">${birdLinks(row.sciName, row.speciesCode)}</div>
    </article>`).join("")}</div>`;
}

export function mountEbird(root, location, name = "") {
  if (!root || !location) return () => {};
  let controller;
  root.innerHTML = `
    <div class="ebird-head"><h2>eBird</h2>
      ${RECENT_URL ? `<select aria-label="eBird data source"><option value="recent">Last 14 days</option>
        <option value="archive">Archive via GBIF</option></select>` : "<span>Archive via GBIF · Updated annually</span>"}
    </div>
    <div class="ebird-data" role="status"></div>
    <div class="bird-links">${external("https://ebird.org", "eBird.org")} · Cornell Lab of Ornithology
      ${external("https://www.gbif.org/dataset/" + EOD, "GBIF archive")}</div>`;
  const content = root.querySelector(".ebird-data");
  const select = root.querySelector("select");
  async function load() {
    controller?.abort();
    const request = new AbortController();
    controller = request;
    const { signal } = request;
    const recent = select?.value === "recent";
    const params = recent ? new URLSearchParams({
      lat: location.lat.toFixed(2), lng: location.lng.toFixed(2), radius: location.radius,
    }) : archiveParams(location, name);
    if (!params) {
      content.textContent = "Archive search unavailable for areas crossing a pole or the date line.";
      return;
    }
    content.textContent = recent ? "Loading recent reports…" : "Loading archived records…";
    const endpoint = recent ? RECENT_URL : "https://api.gbif.org/v1/occurrence/search";
    // Free Render instances may need a minute to wake after inactivity.
    const timer = setTimeout(() => request.abort("timeout"), recent ? 90000 : 15000);
    try {
      const response = await fetch(`${endpoint}?${params}`, { signal, referrerPolicy: "no-referrer", cache: "no-store" });
      if (!response.ok) throw new Error("Source unavailable");
      const data = await response.json();
      if (!signal.aborted) content.innerHTML = recent ? recentMarkup(data, name) : archiveMarkup(data, location);
    } catch {
      if (signal.aborted && signal.reason !== "timeout") return;
      content.innerHTML = `<p>${recent ? "Recent eBird reports unavailable. Try the archive." : "The eBird archive is unavailable."}
        <button type="button" class="btn btn-secondary btn-small">Retry</button></p>`;
      content.querySelector("button").addEventListener("click", load);
    } finally {
      clearTimeout(timer);
    }
  }
  select?.addEventListener("change", load);
  load();
  return () => controller?.abort();
}
