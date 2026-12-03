// Pitstop Recommender — AI explanation backend.
//
// Why a backend: the Android app must never contain an LLM API key (anyone can unzip an APK).
// This server holds the credential, validates input, calls Claude, and checks the output.
//
// Contract (consumed by data/repository/AiExplanationRepositoryImpl.kt):
//   GET  /health            -> { ok, aiConfigured, model }
//   POST /v1/explanations   -> { explanations: [{ id, text }], model }
//
// The ranking is computed on the device. The model only writes a short explanation for each
// already-ranked place, using ONLY the facts sent in the request.

import http from "node:http";
import Anthropic from "@anthropic-ai/sdk";
import { z } from "zod";

const PORT = Number(process.env.PORT ?? 8787);
const HOST = process.env.HOST ?? "0.0.0.0";
const MODEL = process.env.PITSTOP_MODEL ?? "claude-opus-5-5";
const MAX_BODY_BYTES = 64 * 1024;
const MAX_ITEMS = 15;
const RATE_LIMIT_PER_MIN = Number(process.env.RATE_LIMIT_PER_MIN ?? 20);

// The zero-argument client resolves credentials from the environment: ANTHROPIC_API_KEY,
// ANTHROPIC_AUTH_TOKEN, or a profile created with `ant auth login`.
const client = new Anthropic();
const hasEnvCredential = Boolean(process.env.ANTHROPIC_API_KEY || process.env.ANTHROPIC_AUTH_TOKEN || process.env.ANTHROPIC_PROFILE);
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
  id: z.string().regex(/^(node|way|relation)\/\d+$/),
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

async function explain(req) {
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

// ---------------------------------------------------------------- HTTP plumbing

const hits = new Map(); // ip -> [timestamps]
function rateLimited(ip) {
  const now = Date.now();
  const recent = (hits.get(ip) ?? []).filter((t) => now - t < 60_000);
  recent.push(now);
  hits.set(ip, recent);
  return recent.length > RATE_LIMIT_PER_MIN;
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
      return send(res, 200, { ok: true, aiConfigured: hasEnvCredential || lastCallSucceeded, model: MODEL });
    }
    if (req.method === "POST" && url.pathname === "/v1/explanations") {
      if (rateLimited(req.socket.remoteAddress ?? "?")) return send(res, 429, { error: "Too many requests" });
      let json;
      try { json = JSON.parse(await readBody(req)); } catch (e) { return send(res, e.status ?? 400, { error: e.status ? e.message : "Body must be JSON" }); }
      const parsed = ExplainRequest.safeParse(json);
      if (!parsed.success) return send(res, 400, { error: "Invalid request", details: parsed.error.issues.slice(0, 5) });
      const t0 = Date.now();
      const result = await explain(parsed.data);
      console.log(`[explain] ${parsed.data.items.length} items -> ${result.explanations.length} explanations in ${Date.now() - t0} ms`);
      return send(res, 200, result);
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
    console.log(`Pitstop AI backend on http://${HOST}:${PORT}  model=${MODEL}  credentials=${hasEnvCredential ? "env" : "auto (ant auth login profile, if any)"}`);
  });
}
