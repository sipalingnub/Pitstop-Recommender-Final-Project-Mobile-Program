// Runs in its own process (node --test isolates files), so the env set here selects Gemini.
import { test } from "node:test";
import assert from "node:assert/strict";

process.env.GEMINI_API_KEY = "test-key";
delete process.env.AI_PROVIDER;
const { PROVIDER, explainWithGemini } = await import("../server.mjs");

const req = {
  trip: { origin: "Monas", destination: "Gedung Sate", travelMode: "Car", routeDistanceKm: 170, routeDurationMin: 128 },
  items: [
    { id: "way/1", name: "Rest Area KM 57", category: "Rest area", placeType: "service area", extraDistanceKm: 0.3,
      extraMinutes: 2, distanceToRouteM: 120, positionPercent: 43, detourEstimated: false, osmFacts: {} },
    { id: "node/2", name: "Restaurant 123", category: "Food & drink", placeType: "restaurant", extraDistanceKm: 0,
      extraMinutes: 0.4, distanceToRouteM: 60, positionPercent: 64, detourEstimated: false, osmFacts: {} },
  ],
};

const reply = (status, body) => async () => ({
  ok: status >= 200 && status < 300, status,
  json: async () => body, text: async () => JSON.stringify(body),
});
const geminiText = (obj, finishReason = "STOP") =>
  ({ candidates: [{ content: { parts: [{ text: JSON.stringify(obj) }] }, finishReason }], modelVersion: "gemini-test" });

test("Gemini is auto-selected when GEMINI_API_KEY is set", () => assert.equal(PROVIDER, "gemini"));

test("sends key in header (not URL), system prompt and JSON schema", async () => {
  let seen;
  const fetchImpl = async (url, init) => { seen = { url, init }; return reply(200, geminiText({ explanations: [] }))(); };
  await explainWithGemini(req, fetchImpl);
  assert.match(seen.url, /:generateContent$/);
  assert.ok(!seen.url.includes("test-key"));
  assert.equal(seen.init.headers["x-goog-api-key"], "test-key");
  const body = JSON.parse(seen.init.body);
  assert.match(body.systemInstruction.parts[0].text, /Use ONLY the facts/);
  assert.equal(body.generationConfig.responseMimeType, "application/json");
  assert.match(body.contents[0].parts[0].text, /Rest Area KM 57/);
});

test("parses explanations and applies the grounding guard", async () => {
  const out = await explainWithGemini(req, reply(200, geminiText({ explanations: [
    { id: "way/1", text: "A service area 43% into the trip; adds about 2 minutes." },
    { id: "node/2", text: "Rated 4.8 stars by travellers." },     // unsupported claim -> dropped
    { id: "node/999", text: "Invented place." },                  // unknown id -> dropped
  ] })));
  assert.deepEqual(out.explanations, [{ id: "way/1", text: "A service area 43% into the trip; adds about 2 minutes." }]);
  assert.equal(out.model, "gemini-test");
});

test("maps provider failures to clear statuses", async () => {
  await assert.rejects(explainWithGemini(req, reply(429, { error: "quota" })), { status: 429 });
  await assert.rejects(explainWithGemini(req, reply(403, { error: "denied" })), { status: 503 });
  await assert.rejects(explainWithGemini(req, reply(400, { error: { message: "API key not valid" } })), { status: 503 });
  await assert.rejects(explainWithGemini(req, reply(404, { error: "no model" })), { status: 502 });
  await assert.rejects(explainWithGemini(req, reply(200, { candidates: [{ finishReason: "SAFETY" }] })), { status: 502 });
  await assert.rejects(explainWithGemini(req, reply(200, { candidates: [{ content: { parts: [{ text: "not json" }] } }] })), { status: 502 });
  await assert.rejects(explainWithGemini(req, async () => { throw new TypeError("fetch failed"); }), { status: 503 });
});
