import test from "node:test";
import assert from "node:assert/strict";
import { archiveParams, footprint, archiveMarkup, recentMarkup, birdLinks } from "../web/js/components/ebird.js";

const site = { lat: 17.46, lng: 78.33, radius: 25 };

test("GBIF query is limited to Cornell eBird records in a closed, counterclockwise footprint", () => {
  const params = archiveParams(site, "Milvus migrans");
  assert.equal(params.get("datasetKey"), "4fa7b334-ce0d-4e88-aaae-2e0c138d049e");
  assert.equal(params.get("scientificName"), "Milvus migrans");
  assert.equal(params.get("facet"), "month");
  assert.equal(archiveParams(site).has("scientificName"), false);
  const points = params.get("geometry").slice(9, -2).split(",").map(p => p.split(" ").map(Number));
  assert.deepEqual(points[0], points.at(-1));
  assert.equal(points[0][0], site.lng);
  assert.ok(Math.abs((points[0][1] - site.lat) * 111.195 - 25) < 0.01);
  assert.ok(points[1][0] < site.lng);
  assert.equal(footprint({ ...site, lng: 179.99 }), null);
  assert.equal(footprint({ ...site, lat: -89.99 }), null);
});

test("archive totals use GBIF counts, separately from sample size", () => {
  const markup = archiveMarkup({ count: 405, facets: [{ counts: [{ name: "2", count: 400 }] }],
    results: [{ key: 42, species: "Milvus migrans", eventDate: "2022-02-03T00:00:00" }] }, site);
  assert.match(markup, /405 records/);
  assert.match(markup, /Peak reporting in Feb/);
  assert.match(markup, /occurrence\/42/);
  assert.match(markup, /2022-02-03/);
  assert.doesNotMatch(archiveMarkup({ count: 4 }, site), /NaN|Peak reporting/);
  assert.match(archiveMarkup({ count: 0 }, site), /No matching/);
  assert.throws(() => archiveMarkup({}, site));
});

test("species match, escaped external content and links", () => {
  const html = recentMarkup([{ sciName: "Milvus migrans", speciesCode: "blakit1", locName: "<script>" },
    { sciName: "Corvus splendens" }], "Milvus migrans");
  assert.doesNotMatch(html, /<script>|Corvus/);
  assert.match(html, /species\/blakit1/);
  assert.match(html, /taxonCode=blakit1/);
  assert.match(html, /xeno-canto.org\/explore\?query=Milvus%20migrans/);
  assert.doesNotMatch(birdLinks("Test", "../wrong"), /wrong/);
});
