// Pitstop Recommender — AI explanation backend.
//
// Why a backend: the Android app must never contain an LLM API key (anyone can unzip an APK).
// This server holds the credential, validates input, calls the LLM, and checks the output.
//
// Provider: Google Gemini (free tier) or Claude, chosen with AI_PROVIDER (see .env.example).
//
// Contract (consumed by data/repository/AiExplanationRepositoryImpl.kt):
//   GET  /health            -> { ok, aiConfigured, provider, model }
//   POST /v1/explanations   -> { explanations: [{ id, text }], model, cached? }
//   POST /v1/places         -> GeoJSON FeatureCollection (Geoapify Places)
//   GET  /v1/autocomplete   -> GeoJSON FeatureCollection (Geoapify autocomplete)   [BARU]
//
// The ranking is computed on the device. The model only writes a short explanation for each
// already-ranked place, using ONLY the facts sent in the request.

import http from "node:http";
import { createHash } from "node:crypto";
import Anthropic from "@anthropic-ai/sdk";
import { z } from "zod";

const PORT = Number(process.env.PORT ?? 8787);
const HOST = process.env.HOST ?? "0.0.0.0";
const MODEL = process.env.PITSTOP_MODEL ?? "claude-opus-5-5";
const MAX_BODY_BYTES = 64 * 1024;
const MAX_ITEMS = 15;
const RATE_LIMIT_PER_MIN = Number(process.env.RATE_LIMIT_PER_MIN ?? 20);
const SUGGEST_RATE_LIMIT_PER_MIN = Number(process.env.SUGGEST_RATE_LIMIT_PER_MIN ?? 60); // [BARU]
const AI_MAX_ITEMS = Number(process.env.AI_MAX_ITEMS ?? 6);
const CACHE_TTL_MS = Number(process.env.AI_CACHE_TTL_MS ?? 6 * 60 * 60 * 1000);
const CACHE_MAX_ENTRIES = 200;

// ---------------------------------------------------------------- Places (Geoapify)
const GEOAPIFY_API_KEY = process.env.GEOAPIFY_API_KEY ?? "";
const GEOAPIFY_PLACES_URL = "https://api.geoapify.com/v2/places";
const GEOAPIFY_AUTOCOMPLETE_URL = "https://api.geoapify.com/v1/geocode/autocomplete"; // [BARU]
const PLACES_TIMEOUT_MS = 20_000;
const SUGGEST_TIMEOUT_MS = 8_000;                                                      // [BARU]

// ---------------------------------------------------------------- provider selection
// AI_PROVIDER=gemini   -> Google Gemini API (free tier; key from https://aistudio.google.com)
// AI_PROVIDER=anthropic -> Claude API
// Default: gemini when GEMINI_API_KEY is set, otherwise anthropic.
const GEMINI_API_KEY = process.env.GEMINI_API_KEY ?? "";
export const PROVIDER = (process.env.AI_PROVIDER ?? (GEMINI_API_KEY ? "gemini" : "anthropic")).toLowerCase();
const GEMINI_MODEL = process.env.GEMINI_MODEL ?? "gemini-2.5-flash";
const GEMINI_TIMEOUT_MS = 15_000; // app's own timeout is 45 s
const ACTIVE_MODEL = PROVIDER === "gemini" ? GEMINI_MODEL : MODEL;

// The zero-argument client resolves credentials from the environment: ANTHROPIC_API_KEY,
// ANTHROPIC_AUTH_TOKEN, or a profile created with `ant auth login`.
const client = new Anthropic();
const hasEnvCredential = PROVIDER === "gemini"
  ? Boolean(GEMINI_API_KEY)
  : Boolean(process.env.ANTHROPIC_API_KEY || process.env.ANTHROPIC_AUTH_TOKEN || process.env.ANTHROPIC_PROFILE);
let lastCallSucceeded = false;

// ---------------------------------------------------------------- input validation

const Trip = z.object({
  origin: z.string().max(200),
  destination: z.string().max(200),
  travelMode: z.string().max(30),
  routeDistanceKm: z.number().nonnegative().max(5000),
  routeDurationMin: z.number().nonnegative().max(10000),
});

const Item = z.object({
//   id: z.string().regex(/^[A-Za-z]+\/[A-Za-z0-9_.-]+$/), // also accepts geoapify/<place_id>
  id: z.string().min(1).max(160),
  name: z.string().max(200),
  category: z.string().max(50),
  placeType: z.string().max(60).nullish(),
  extraDistanceKm: z.number().nonnegative().max(200),
  extraMinutes: z.number().nonnegative().max(600),
  distanceToRouteM: z.number().int().nonnegative().max(50000),
  positionPercent: z.number().int().min(0).max(100),
  detourEstimated: z.boolean(),
  osmFacts: z.record(z.string().max(60), z.string().max(200)).default({}),
});

export const ExplainRequest = z.object({ trip: Trip, items: z.array(Item).min(1).max(MAX_ITEMS) });

// Validation for /v1/places. Coordinates are [lon, lat] (GeoJSON order).
const PlacesRequest = z.object({
  categories: z.array(z.string().regex(/^[a-z_]+(\.[a-z_]+)*$/)).min(1).max(20),
  filter: z.object({
    type: z.literal("polyline"),
    geometry: z.array(z.tuple([z.number().min(-180).max(180), z.number().min(-90).max(90)])).min(2).max(500),
    buffer: z.number().int().min(0).max(5000),
  }),
  limit: z.number().int().min(1).max(100).default(100),
});

// Validation for /v1/autocomplete (query string). lat and lon are optional bias coordinates.   [BARU]
const SuggestRequest = z.object({
  text: z.string().trim().min(3).max(100),
  lat: z.coerce.number().min(-90).max(90).optional(),
  lon: z.coerce.number().min(-180).max(180).optional(),
});

// ---------------------------------------------------------------- prompt

export const SYSTEM_PROMPT = `You write short explanations for a travel app that recommends pitstops along a planned road trip.
The app has already ranked the places; you only explain why each one is a reasonable stop.

Use ONLY the facts in the request. Every place's facts come from OpenStreetMap tags plus distances computed by a routing engine.
- Do not mention ratings, reviews, popularity, prices, food quality, facilities or opening hours unless they appear in that place's facts.
- Do not invent or round differently any number: when you mention a distance or time, use the given value.
- If a detour is marked as estimated, say it is an estimate.
- If a fact like opening_hours is present, you may mention it and suggest checking it before going.
- Write 1–2 plain sentences (max ~45 words) per place, in English, addressed to the traveller ("you").
- Mention the extra time or distance and where along the trip the stop is (start, middle or end, from positionPercent).
Return an explanation for every id you were given, and no other ids.`;

export function buildUserMessage(req) {
  return `Trip: ${JSON.stringify(req.trip)}\n\nPlaces (already ranked, best first):\n${JSON.stringify(req.items, null, 1)}`;
}

const OUTPUT_SCHEMA = {
  type: "object",
  properties: {
    explanations: {
      type: "array",
      items: {
        type: "object",
        properties: { id: { type: "string" }, text: { type: "string" } },
        required: ["id", "text"],
        additionalProperties: false,
      },
    },
  },
  required: ["explanations"],
  additionalProperties: false,
};

// ---------------------------------------------------------------- output guard

const UNSUPPORTED_CLAIMS = /\b(rating|rated|stars?|reviews?|reviewed|michelin|award[- ]winning|best[- ]rated)\b/i;

/** Keeps only explanations for requested ids that do not assert facts we never provided. */
export function guardExplanations(raw, req) {
  const ids = new Set(req.items.map((i) => i.id));
  const out = [];
  for (const e of raw ?? []) {
    if (!e || typeof e.id !== "string" || typeof e.text !== "string") continue;
    if (!ids.has(e.id)) continue;
    const text = e.text.trim();
    if (!text || text.length > 600) continue;
    if (UNSUPPORTED_CLAIMS.test(text)) continue; // the app falls back to its template for this id
    out.push({ id: e.id, text });
    ids.delete(e.id);
  }
  return out;
}

// ---------------------------------------------------------------- Claude call

async function explainWithClaude(req) {
  const response = await client.beta.messages.create({
    model: MODEL,
    max_tokens: 4000,
    // Short, well-specified writing task: low effort keeps latency and cost down.
    output_config: { effort: "low", format: { type: "json_schema", schema: OUTPUT_SCHEMA } },
    // If a safety classifier declines, the API re-runs the request on a fallback model.
    betas: ["server-side-fallback-2026-07-01"],
    fallbacks: "default",
    system: SYSTEM_PROMPT,
    messages: [{ role: "user", content: buildUserMessage(req) }],
  });
  if (response.stop_reason === "refusal") throw Object.assign(new Error("Model declined the request"), { status: 502 });
  if (response.stop_reason === "max_tokens") throw Object.assign(new Error("Model output was truncated"), { status: 502 });
  const text = response.content.filter((b) => b.type === "text").map((b) => b.text).join("");
  let parsed;
  try { parsed = JSON.parse(text); } catch { throw Object.assign(new Error("Model returned invalid JSON"), { status: 502 }); }
  lastCallSucceeded = true;
  return { explanations: guardExplanations(parsed.explanations, req), model: response.model };
}

// ---------------------------------------------------------------- Gemini call

/** Gemini's responseSchema uses an OpenAPI subset: upper-case types, no additionalProperties. */
const GEMINI_SCHEMA = {
  type: "OBJECT",
  properties: {
    explanations: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: { id: { type: "STRING" }, text: { type: "STRING" } },
        required: ["id", "text"],
      },
    },
  },
  required: ["explanations"],
};

const httpError = (status, message) => Object.assign(new Error(message), { status });

// Thinking adds seconds of latency; a 1–2 sentence explanation does not need it.
function thinkingConfigFor(model) {
  if (model.startsWith("gemini-3")) return { thinkingLevel: "low" };
  if (model.startsWith("gemini-2.5-flash")) return { thinkingBudget: 0 };
  if (model.startsWith("gemini-2.5")) return { thinkingBudget: 128 }; // 2.5 Pro cannot turn thinking off
  return undefined; // older models have no thinking setting
}

export async function explainWithGemini(req, fetchImpl = globalThis.fetch) {
  if (!GEMINI_API_KEY) throw httpError(503, "AI service credentials are not configured");
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(GEMINI_MODEL)}:generateContent`;
  let res;
  try {
    res = await fetchImpl(url, {
      method: "POST",
      // Key goes in a header, never in the URL (URLs end up in logs).
      headers: { "Content-Type": "application/json", "x-goog-api-key": GEMINI_API_KEY },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: SYSTEM_PROMPT }] },
        contents: [{ role: "user", parts: [{ text: buildUserMessage(req) }] }],
//         generationConfig: { responseMimeType: "application/json", responseSchema: GEMINI_SCHEMA, temperature: 0.3 },
                generationConfig: { responseMimeType: "application/json", responseSchema: GEMINI_SCHEMA, temperature: 0.3, thinkingConfig: thinkingConfigFor(GEMINI_MODEL) },
      }),
      signal: AbortSignal.timeout(GEMINI_TIMEOUT_MS),
    });
  } catch (e) {
    if (e?.name === "TimeoutError") throw httpError(504, "AI provider timed out");
    throw httpError(503, "Cannot reach the AI provider");
  }
  if (!res.ok) {
    const detail = (await res.text().catch(() => "")).slice(0, 300);
    console.error(`[gemini] HTTP ${res.status}: ${detail}`);
    if (res.status === 429) throw httpError(429, "AI provider rate limit reached (free quota)");
    if (res.status === 401 || res.status === 403) throw httpError(503, "AI service credentials are missing or invalid");
    if (res.status === 400 && /api key/i.test(detail)) throw httpError(503, "AI service credentials are missing or invalid");
    if (res.status === 404) throw httpError(502, `AI model "${GEMINI_MODEL}" not found; set GEMINI_MODEL`);
    throw httpError(502, `AI provider error (${res.status})`);
  }
  const data = await res.json();
  const candidate = data?.candidates?.[0];
  const text = (candidate?.content?.parts ?? []).map((p) => p?.text ?? "").join("");
  if (!text) {
    const reason = candidate?.finishReason ?? data?.promptFeedback?.blockReason ?? "empty";
    throw httpError(502, `Model returned no text (${reason})`);
  }
  if (candidate.finishReason === "MAX_TOKENS") throw httpError(502, "Model output was truncated");
  let parsed;
  try { parsed = JSON.parse(text); } catch { throw httpError(502, "Model returned invalid JSON"); }
  lastCallSucceeded = true;
  return { explanations: guardExplanations(parsed.explanations, req), model: data.modelVersion ?? GEMINI_MODEL };
}

async function explain(req) {
  return PROVIDER === "gemini" ? explainWithGemini(req) : explainWithClaude(req);
}

// ---------------------------------------------------------------- Geoapify calls

/**
 * One place for every Geoapify request: timeouts and error mapping live here, so the API key
 * can never leak into a log or into an error message the app sees.
 */
async function callGeoapify(url, init, fetchImpl, timeoutMs) {
  let res;
  try {
    res = await fetchImpl(url, { ...init, signal: AbortSignal.timeout(timeoutMs) });
  } catch (e) {
    // Never log e.message here: it can contain the URL, and the URL contains the key.
    if (e?.name === "TimeoutError") throw httpError(504, "Places provider timed out");
    throw httpError(503, "Cannot reach the Places provider");
  }
  if (res.status === 429) throw httpError(429, "Places rate limit reached");
  if (res.status === 401 || res.status === 403) throw httpError(503, "Places credentials are invalid");
  if (!res.ok) throw httpError(502, `Places provider error (${res.status})`);
  return res.json();
}

/** Corridor search along a route. */
export async function findPlaces(req, fetchImpl = globalThis.fetch) {
  if (!GEOAPIFY_API_KEY) throw httpError(503, "Places service is not configured");
  const body = {
    categories: req.categories,
    filter: {
      type: "polyline",
      geometry: { type: "LineString", coordinates: req.filter.geometry },
      buffer: req.filter.buffer,
    },
    limit: req.limit,
  };
  return callGeoapify(
    `${GEOAPIFY_PLACES_URL}?apiKey=${encodeURIComponent(GEOAPIFY_API_KEY)}`,
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) },
    fetchImpl,
    PLACES_TIMEOUT_MS,
  );
}

/**
 * Type-ahead suggestions for a place name.                                              [BARU]
 * Restricted to Indonesia; biased toward the given point when one is provided.
 */
export async function suggestPlaces(req, fetchImpl = globalThis.fetch) {
  if (!GEOAPIFY_API_KEY) throw httpError(503, "Places service is not configured");
  const params = new URLSearchParams({
    text: req.text,
    limit: "6",
    filter: "countrycode:id", // remove this line if you need worldwide results
    apiKey: GEOAPIFY_API_KEY,
  });
  if (req.lat !== undefined && req.lon !== undefined) {
    params.set("bias", `proximity:${req.lon},${req.lat}`);
  }
  return callGeoapify(`${GEOAPIFY_AUTOCOMPLETE_URL}?${params}`, { method: "GET" }, fetchImpl, SUGGEST_TIMEOUT_MS);
}

// ---------------------------------------------------------------- explanation cache

const explanationCache = new Map(); // key -> { at, value }

function cacheKey(input) {
  return createHash("sha256").update(JSON.stringify(input)).digest("hex");
}

function cacheGet(key) {
  const hit = explanationCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.at > CACHE_TTL_MS) {
    explanationCache.delete(key);
    return null;
  }
  return hit.value;
}

function cacheSet(key, value) {
  if (explanationCache.size >= CACHE_MAX_ENTRIES) {
    explanationCache.delete(explanationCache.keys().next().value); // drop the oldest
  }
  explanationCache.set(key, { at: Date.now(), value });
}

// ---------------------------------------------------------------- HTTP plumbing

const hits = new Map();        // ip -> [timestamps], for AI and Places
const suggestHits = new Map(); // ip -> [timestamps], separate because typing sends many requests   [BARU]

/** Behind Vercel's proxy every socket looks the same, so use the client address the platform reports. */
function clientIp(req) {
  const forwarded = process.env.VERCEL ? req.headers["x-forwarded-for"] : undefined;
  return forwarded?.split(",")[0].trim() || req.socket.remoteAddress || "?";
}

function rateLimited(ip, bucket = hits, limit = RATE_LIMIT_PER_MIN) {
  const now = Date.now();
  const recent = (bucket.get(ip) ?? []).filter((t) => now - t < 60_000);
  recent.push(now);
  bucket.set(ip, recent);
  return recent.length > limit;
}

function send(res, status, body) {
  const data = JSON.stringify(body);
  res.writeHead(status, { "Content-Type": "application/json", "Content-Length": Buffer.byteLength(data), "Cache-Control": "no-store" });
  res.end(data);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (c) => {
      size += c.length;
      if (size > MAX_BODY_BYTES) { reject(Object.assign(new Error("Request too large"), { status: 413 })); req.destroy(); return; }
      chunks.push(c);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function statusFor(err) {
  if (err instanceof Anthropic.AuthenticationError) return [503, "AI service credentials are missing or invalid"];
  if (err instanceof Anthropic.RateLimitError) return [429, "AI provider rate limit reached"];
  if (err instanceof Anthropic.BadRequestError) return [502, "AI provider rejected the request"];
  if (err instanceof Anthropic.APIConnectionError) return [503, "Cannot reach the AI provider"];
  if (err instanceof Anthropic.APIError) return [502, `AI provider error (${err.status ?? "unknown"})`];
  if (err?.status) return [err.status, err.message];
  // The SDK throws a plain Error before any request when no credential can be resolved.
  if (/authentication method|api ?key/i.test(err?.message ?? "")) return [503, "AI service credentials are not configured"];
  return [500, "Internal error"];
}

export const server = http.createServer(async (req, res) => {
  const url = new URL(req.url ?? "/", "http://localhost");
  try {
    if (req.method === "GET" && url.pathname === "/health") {
      return send(res, 200, { ok: true, aiConfigured: hasEnvCredential || lastCallSucceeded, provider: PROVIDER, model: ACTIVE_MODEL });
    }

    if (req.method === "POST" && url.pathname === "/v1/explanations") {
      if (rateLimited(clientIp(req))) return send(res, 429, { error: "Too many requests" });
      let json;
      try { json = JSON.parse(await readBody(req)); } catch (e) { return send(res, e.status ?? 400, { error: e.status ? e.message : "Body must be JSON" }); }
      const parsed = ExplainRequest.safeParse(json);
      if (!parsed.success) return send(res, 400, { error: "Invalid request", details: parsed.error.issues.slice(0, 5) });
      // Only the top places get AI text; the app shows its templates for the rest.
      const input = { trip: parsed.data.trip, items: parsed.data.items.slice(0, AI_MAX_ITEMS) };
      const key = cacheKey(input);
      const cached = cacheGet(key);
      if (cached) {
        console.log(`[explain] cache hit, ${input.items.length} items`);
        return send(res, 200, { ...cached, cached: true });
      }
      const t0 = Date.now();
      const result = await explain(input); // throws on error, so failures are never cached
      cacheSet(key, result);
      console.log(`[explain] ${input.items.length} items -> ${result.explanations.length} explanations in ${Date.now() - t0} ms`);
      return send(res, 200, result);
    }

    if (req.method === "POST" && url.pathname === "/v1/places") {
      if (rateLimited(clientIp(req))) return send(res, 429, { error: "Too many requests" });
      let json;
      try { json = JSON.parse(await readBody(req)); } catch (e) { return send(res, e.status ?? 400, { error: e.status ? e.message : "Body must be JSON" }); }
      const parsed = PlacesRequest.safeParse(json);
      if (!parsed.success) return send(res, 400, { error: "Invalid request", details: parsed.error.issues.slice(0, 5) });
      const data = await findPlaces(parsed.data);
      console.log(`[places] ${parsed.data.categories.join(",")} -> ${data.features?.length ?? 0} features`);
      return send(res, 200, data);
    }

    // [BARU] Type-ahead suggestions. Called after a short pause while the user types.
    if (req.method === "GET" && url.pathname === "/v1/autocomplete") {
      if (rateLimited(clientIp(req), suggestHits, SUGGEST_RATE_LIMIT_PER_MIN)) {
        return send(res, 429, { error: "Too many requests" });
      }
      const parsed = SuggestRequest.safeParse(Object.fromEntries(url.searchParams));
      if (!parsed.success) return send(res, 400, { error: "Invalid request", details: parsed.error.issues.slice(0, 5) });
      const data = await suggestPlaces(parsed.data);
      console.log(`[suggest] "${parsed.data.text}" -> ${data.features?.length ?? 0} results`);
      return send(res, 200, data);
    }

    send(res, 404, { error: "Not found" });
  } catch (err) {
    const [status, message] = statusFor(err);
    console.error(`[error] ${status} ${message}`, err?.message ?? err);
    send(res, status, { error: message });
  }
});

if (process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/\\/g, "/").split("/").pop())) {
  server.listen(PORT, HOST, () => {
    console.log(`Pitstop AI backend on http://${HOST}:${PORT}  provider=${PROVIDER}  model=${ACTIVE_MODEL}  credentials=${hasEnvCredential ? "set" : PROVIDER === "gemini" ? "MISSING (set GEMINI_API_KEY)" : "auto (ant auth login profile, if any)"}`);
  });
}