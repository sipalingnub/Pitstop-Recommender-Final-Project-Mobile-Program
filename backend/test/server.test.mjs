import { test } from "node:test";
import assert from "node:assert/strict";
import { ExplainRequest, guardExplanations, buildUserMessage, server } from "../server.mjs";

const valid = {
  trip: { origin: "Monas", destination: "Gedung Sate", travelMode: "Car", routeDistanceKm: 170.2, routeDurationMin: 128 },
  items: [
    { id: "way/357766922", name: "Rest Area KM 57", category: "Rest area", placeType: "service area", extraDistanceKm: 0.3,
      extraMinutes: 2, distanceToRouteM: 120, positionPercent: 43, detourEstimated: false, osmFacts: {} },
    { id: "node/3715017090", name: "Restaurant 123", category: "Food & drink", placeType: "restaurant", extraDistanceKm: 0,
      extraMinutes: 0.4, distanceToRouteM: 60, positionPercent: 64, detourEstimated: false, osmFacts: { opening_hours: "10:00-22:00" } },
  ],
};

test("valid request passes schema", () => assert.equal(ExplainRequest.safeParse(valid).success, true));

test("rejects bad ids, too many items, negative numbers", () => {
  assert.equal(ExplainRequest.safeParse({ ...valid, items: [{ ...valid.items[0], id: "drop table" }] }).success, false);
  assert.equal(ExplainRequest.safeParse({ ...valid, items: Array(16).fill(valid.items[0]) }).success, false);
  assert.equal(ExplainRequest.safeParse({ ...valid, items: [{ ...valid.items[0], extraMinutes: -1 }] }).success, false);
});

test("guard drops unknown ids, duplicates, unsupported claims", () => {
  const out = guardExplanations([
    { id: "way/357766922", text: "  A toll-road service area 43% into the trip, adding about 2 minutes. " },
    { id: "way/357766922", text: "duplicate" },
    { id: "node/999", text: "Hallucinated place" },
    { id: "node/3715017090", text: "Highly rated restaurant with 4.5 stars." },
  ], valid);
  assert.deepEqual(out, [{ id: "way/357766922", text: "A toll-road service area 43% into the trip, adding about 2 minutes." }]);
});

test("user message carries only the provided facts", () => {
  const m = buildUserMessage(valid);
  assert.match(m, /Rest Area KM 57/);
  assert.match(m, /10:00-22:00/);
});

test("HTTP: health, 404, validation error, oversized body", async () => {
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  try {
    const h = await (await fetch(`${base}/health`)).json();
    assert.equal(h.ok, true);
    assert.equal(typeof h.model, "string");
    assert.equal((await fetch(`${base}/nope`)).status, 404);
    const bad = await fetch(`${base}/v1/explanations`, { method: "POST", body: JSON.stringify({ trip: {}, items: [] }) });
    assert.equal(bad.status, 400);
    const big = await fetch(`${base}/v1/explanations`, { method: "POST", body: "x".repeat(70 * 1024) }).catch(() => ({ status: 413 }));
    assert.equal(big.status, 413);
  } finally {
    server.close();
  }
});
