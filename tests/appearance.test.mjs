import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";

const read = path => readFileSync(new URL("../web/" + path, import.meta.url), "utf8");
const html = read("index.html");
const bootstrap = html.match(/<script>([\s\S]*?)<\/script>/)[1];

function boot(stored, dark = false) {
  const window = new EventTarget();
  const system = new EventTarget();
  system.matches = dark;
  window.matchMedia = () => system;
  const meta = {};
  const dataset = {};
  const document = { documentElement: { dataset }, querySelector: () => meta };
  const localStorage = { getItem: () => stored };
  runInNewContext(bootstrap, { window, document, localStorage });
  return { window, system, meta, dataset };
}

test("theme preference is applied before rendering and survives system changes", () => {
  for (const value of ["light", "dark", "oled"]) {
    const { system, dataset, meta } = boot(value);
    assert.equal(dataset.theme, value);
    system.matches = true;
    system.dispatchEvent(new Event("change"));
    assert.equal(dataset.theme, value);
    if (value === "oled") assert.equal(meta.content, "#000000");
  }
  assert.equal(boot("invalid", true).dataset.theme, "dark");
  assert.equal(boot(null).dataset.theme, "light");
});

test("header changes theme, persists OLED and can resume following the system", async () => {
  const { window, system, meta, dataset } = boot("dark");
  const theme = new EventTarget();
  theme.options = Array.from(html.matchAll(/<option value="(.*?)">/g), match => ({ value: match[1] }));
  const storage = new Map([["bs:theme", "dark"]]);
  globalThis.localStorage = { getItem: key => storage.get(key), setItem: (key, value) => storage.set(key, value) };
  globalThis.window = window;
  window.location = { hash: "", search: "" };
  globalThis.document = {
    getElementById: id => id === "theme-select" ? theme : null,
    querySelector: () => null,
  };
  await import("../web/js/app.js");
  assert.equal(theme.value, "dark");
  theme.value = "oled";
  theme.dispatchEvent(new Event("change"));
  assert.equal(meta.content, "#000000");
  assert.equal(boot(storage.get("bs:theme")).dataset.theme, "oled");
  theme.value = "system";
  theme.dispatchEvent(new Event("change"));
  assert.equal(dataset.theme, "light");
  system.matches = true;
  system.dispatchEvent(new Event("change"));
  assert.equal(dataset.theme, "dark");
});

test("OLED canvas and surfaces are pure black with white text", () => {
  const css = read("css/styles.css");
  const block = css.match(/^\[data-theme="oled"\] \{([^}]+)\}/m)[1];
  for (const name of ["bg", "bg-soft", "surface", "surface-2"]) {
    assert.ok(block.includes(`--${name}: #000000;`));
  }
  assert.ok(block.includes("--ink: #ffffff;"));
  for (const selector of ["body", ".site-header"]) {
    const rules = css.split(selector + " {")[1].split("}")[0];
    assert.match(rules, /background: var\(--bg\);/);
  }
});

test("minimal home keeps coordinate search, location and saved birds accessible", async () => {
  const { renderHome } = await import("../web/js/views/home.js");
  const view = new EventTarget();
  const form = new EventTarget();
  const input = new EventTarget();
  const radius = { value: "10" };
  const fields = { "#home-search": form, "#location-input": input, "#radius-select": radius };
  view.querySelector = selector => fields[selector] ?? new EventTarget();
  form.querySelector = () => new EventTarget();
  globalThis.document = new EventTarget();
  globalThis.window = { location: {}, clearTimeout };
  globalThis.localStorage = {
    getItem: key => key === "bs:favorites:v1" ? JSON.stringify([{ id: 12, commonName: "Black Kite" }]) : null,
    setItem() {},
  };
  const cleanup = renderHome(view);
  assert.match(view.innerHTML, /id="locate-btn"/);
  assert.match(view.innerHTML, /Black Kite/);
  assert.match(view.innerHTML, /Kolkata/);
  input.value = "17.46, 78.33";
  form.dispatchEvent(new Event("submit"));
  assert.match(window.location.hash, /explore\?lat=17.46&lng=78.33&radius=10/);
  cleanup();
});
