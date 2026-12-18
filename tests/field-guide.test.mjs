// Run with Node 22.12+ using node --test tests/field-guide.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import { setTimeout as wait } from "node:timers/promises";
import { coordinatePlace, parseLocation } from "../web/js/utils.js";

test("decimal coordinates, invalid ranges and incomplete deep links", () => {
  assert.equal(coordinatePlace("Kolkata, India"), null);
  assert.equal(coordinatePlace(" 0, -180 ").lng, -180);
  assert.equal(coordinatePlace("+17.46,78.33").lat, 17.46);
  assert.ok(coordinatePlace("91, 0").error);
  assert.ok(coordinatePlace("0, -181").error);
  assert.equal(parseLocation(new URLSearchParams("lat=1")), null);
  assert.equal(parseLocation(new URLSearchParams("lat=0&lng=0")).lat, 0);
});

function storage() {
  const values = new Map();
  return {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key),
  };
}

function control() {
  const children = new Map();
  return {
    classList: { toggle() {} },
    setAttribute() {},
    addEventListener(name, fn) { this[name] = fn; },
    querySelector(name) {
      if (!children.has(name)) children.set(name, control());
      return children.get(name);
    },
    closest(name) { return this.querySelector(name); },
  };
}

test("checklist, filtered CSV export, map markers and return from details", async () => {
  const birds = [
    { id: 1, name: "Corvus splendens", preferred_common_name: "House Crow" },
    { id: 2, name: "Milvus migrans", preferred_common_name: "Black Kite" },
  ];
  const markers = new Set();
  const layer = {
    addTo() { return this; }, setView() { return this; }, fitBounds() {},
    getBounds() {}, extend() {}, invalidateSize() {}, remove() {},
  };
  const L = {
    map: () => layer, circle: () => layer, tileLayer: () => layer, latLngBounds: () => layer,
    circleMarker: () => ({
      bindPopup() { return this; },
      addTo() { markers.add(this); },
      remove() { markers.delete(this); },
    }),
  };
  let download;
  globalThis.document = {
    getElementById: () => null,
    createElement: () => ({ click() { download = this.href; } }),
  };
  globalThis.window = { L, setTimeout, clearTimeout, scrollY: 20, scrollTo() {} };
  globalThis.localStorage = storage();
  globalThis.sessionStorage = storage();
  globalThis.fetch = async url => Response.json({
    total_results: 2,
    results: birds.map(taxon => ({ taxon, count: 8, geojson: { coordinates: [78, 17] } })),
  });
  const { renderExplore } = await import("../web/js/views/explore.js");
  async function open(radius = 25) {
    const root = control();
    const views = ["grid", "list", "map"].map(view => ({ ...control(), dataset: { view } }));
    root.querySelectorAll = () => views;
    const close = renderExplore(root, {}, new URLSearchParams({ lat: 17, lng: 78, radius, name: 'Park, "East"' }));
    await wait(10);
    return { views, close, get: name => root.querySelector(name) };
  }
  const { views, close, get } = await open();
  views[1].click();
  const panel = get(".checklist-panel");
  get("#results").querySelector("ul").change({ target: { value: "1", checked: true } });
  assert.equal(panel.querySelector("strong").textContent, "1 species seen");
  const filter = get("#species-filter");
  filter.value = "milvus";
  filter.input();
  await wait(200);
  assert.doesNotMatch(get("#results").innerHTML, /House Crow/);
  panel.querySelector("button").click();
  const csv = await (await import("node:buffer")).resolveObjectURL(download).text();
  assert.match(csv, /House Crow/);
  assert.match(csv, /"Park, ""East"""/);
  assert.doesNotMatch(csv, /Black Kite/);
  views[2].click();
  await wait(10);
  assert.equal(markers.size, 1);
  filter.value = "";
  filter.input();
  await wait(200);
  assert.equal(markers.size, 2);
  views[1].click();
  filter.value = "crow";
  filter.input();
  await wait(200);
  get("#results").click({ target: { closest: () => true } });
  close();
  const back = await open();
  assert.equal(back.get("#species-filter").value, "crow");
  assert.match(back.get("#results").innerHTML, /value="1" checked/);
  back.close();
  const other = await open(10);
  assert.equal(other.get(".checklist-panel").querySelector("button").disabled, true);
  other.close();
});
