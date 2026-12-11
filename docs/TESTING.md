# Testing report

Test date: 3–4 December 2026. Everything below was run, not assumed.

## 1. Automated tests

```bash
./gradlew :app:testDebugUnitTest            # Android app, JVM unit tests
cd backend && npm test                      # AI backend
PITSTOP_LIVE=1 ./gradlew :app:testDebugUnitTest --tests "*LiveIntegrationTest*" --rerun   # opt-in, hits real services
```

| Suite | Tests | Result | What it covers |
|---|:-:|---|---|
| GeoUtilsTest | 11 | pass | haversine, polyline length, point→polyline projection, Douglas–Peucker, coordinate validation |
| DetourCalculatorTest | 4 | pass | via − direct, clamp at 0, distance-to-route ≠ detour, route fraction |
| CategoryClassifierTest | 5 | pass | tag → category, unnamed rules, Overpass filters only for selected categories |
| CandidateFilterTest | 9 | pass | limits, categories, names, **pre-selection spreads along the route** |
| RecommendationScorerTest | 8 | pass | weights sum to 1, smaller detour wins, position peaks mid-trip, **mid-trip stop beats a zero-detour stop at the trip end** |
| ExplanationTemplateTest | 4 | pass | uses only real facts, says "estimated", states missing data, natural wording for ~0 detour |
| UserPreferencesTest | 4 | pass | sanitizing out-of-range and non-finite values |
| ItineraryCalculatorTest | 7 | pass | order along route, move and remove, waypoints, backtracking, totals and extras |
| RecommendPitstopsUseCaseTest | 15 | pass | happy path and **failure scenarios**: no route, no internet, Overpass timeout, partial POI failure, no POIs, routing-table failure → estimates, unreachable stop, AI down → templates, AI ids filtered, AI not configured, limits too tight, invalid input |
| PoiRepositoryTest | 14 | pass | parsing (centres, duplicates, HTML error page, timeout remark), **mirror failover**, second round, sticky mirror, per-category partial failure, overall time budget, exact-match query |
| RoutingRepositoryTest | 5 | pass | GeoJSON route, NoRoute without pointless retry, fallback server, two-call detour matrix |
| AiSanitizeTest | 2 | pass | unknown ids and blank text dropped, long text truncated, not configured |
| **Total (app)** | **88 + 1 live** | **88 pass, 0 fail**; the live test is skipped unless `PITSTOP_LIVE=1` | |
| backend `npm test` | 9 | **9 pass** | Gemini provider with mocked fetch (key in header, schema, parsing, 429/403/404/blocked/invalid-JSON/network mapping), schema validation (bad ids, too many items, negatives), output guard (unknown ids, duplicates, "4.5 stars"), HTTP 404/400/413, `/health` |

Android Lint (`lintDebug`): **0 errors**. The remaining warnings are style only (`UseKtx`), version
hints and one redundant label.

### Live integration run (real OSRM, Overpass and Nominatim, JVM)

Monumen Nasional, Jakarta → Gedung Sate, Bandung, by car, default limits (5 km / 15 min),
categories Rest, Food and Scenic:

- route **170 km / 2 h 8 min** (4 768 points);
- **625** places found in the corridor; **36** measured on the road network; **25** within limits; no warnings;
- top picks:
  - Restaurant 123 (64 % into trip, +0 m);
  - Parking Bay KM 18 (20 %);
  - taman pembaharuan (59 %, +90 m);
  - Field (75 %, +140 m);
  - Rest Area KM 57 (43 %, +260 m, +2 min);
- pipeline time **≈68 s**, mostly Overpass;
- a 2-stop itinerary re-routed in 3 legs;
- with the local backend running **without** an API key: the backend accepted the app's request
  (schema valid), answered `503 AI service credentials are not configured`, and the app showed
  "AI explanations unavailable… using rule-based explanations".

## 2. Device testing (real APK, real public services)

The debug APK was installed and driven through the UI (adb + uiautomator) on two emulators.
Screenshots are in [`screenshots/`](screenshots/).

| Step | Android 7.0 (API 24, minSdk) | Android 13 (API 33) |
|---|---|---|
| Onboarding + permission rationale | ✅ | ✅ |
| Runtime permission dialog (no background) | ✅ "Allow" | ✅ "While using the app" |
| GPS fix → origin + reverse-geocoded name | ✅ ±20 m | ✅ ±5 m |
| Destination search (Nominatim) | ✅ (after TLS fix, see §3) | ✅ |
| Plan trip → staged progress → results | ✅ 170 km, 25 pitstops | ✅ 170 km, 20 pitstops + partial warning |
| **Interactive map**: route, markers, attribution | ⚠️ replaced by notice (emulator has OpenGL ES 2.0 only) | ✅ |
| Marker tap → bottom sheet | n/a | ✅ |
| Recommendations list (score, detour pills, explanation, source label) | ✅ | ✅ |
| Place details (metrics, road-network note, explanation, score) | ✅ | ✅ |
| Add to itinerary → itinerary routed with stops | ✅ (109 km / 1 h 22 min first leg) | ✅ with map |
| Settings (preferences, AI status "Unavailable: no key") | ✅ | ✅ |
| Persistence across restart (onboarding done, last trip, itinerary) | ✅ | ✅ |
| Crashes during the final runs | **0** | **0** |

**Physical device: not tested.** No phone was connected during development. The emulator runs
cover the same code paths. The physical-device steps are in the README §3.

## 3. Bugs found by testing and fixed

| # | Found on | Symptom | Root cause | Fix |
|---|---|---|---|---|
| 1 | API 24 emulator | every request failed: `Trust anchor for certification path not found` | Let's Encrypt **ISRG Root X1/X2** are missing from Android 7.0's trust store (all OSM services use Let's Encrypt) | bundled both roots via `network_security_config.xml`; added a distinct "secure connection failed" error |
| 2 | API 24 emulator | crash on opening the map: `No Vulkan compatible GPU found` | MapLibre 13's default artifact renders with **Vulkan** | switched to `android-sdk-opengl` |
| 3 | API 24 emulator | native SIGSEGV in the map render thread | MapLibre needs **OpenGL ES 3.0**; this image has ES 2.0 | runtime GLES check → a notice instead of the map; `uses-feature glEsVersion` (not required) |
| 4 | API 24 emulator | routing failed: `SSLHandshakeException: Handshake failed` | FOSSGIS OSRM servers are **TLS 1.3-only**; Android < 10 has no TLS 1.3 | bundled **Conscrypt** for API 24–28, keeping the platform trust manager |
| 5 | live run | Overpass "at capacity" and broken mirrors → empty results | public instances overloaded | mirror list, retry rounds with back-off, one query per category, partial results, sticky mirror, 90 s budget |
| 6 | live run | top picks were zero-detour restaurants at 2 % and 98 % of the trip | pre-selection took the nearest places, i.e. dense city ends | route-section sampling, plus the position term in the score |
| 7 | live run | explanation text "a services", "+0 m" | template wording | type labels with articles; "practically on your way" |
| 8 | emulator | keyboard stayed open after picking a search result, covering the button | focus not cleared on pick | `focus.clearFocus()` on selection |
| 9 | backend | missing key gave HTTP 500 | SDK raises a plain error before any request | mapped to `503 not configured` |

## 4. Failure scenarios: how to reproduce manually

| Scenario | How | Expected |
|---|---|---|
| Permission denied | Onboarding → *Allow* → *Deny* | planner shows "Location permission denied…" + *Settings*; typed origin works |
| Location off | turn off location, tap *Use current location* | "Location services are turned off" + *Turn on* |
| No internet | airplane mode, plan a trip | "No Internet connection…" + *Retry* |
| No route | Walking, Jakarta → an island destination | "No route could be found… for the selected travel mode" |
| No AI | backend not running or no key | warning card + "Rule-based explanation" labels; ranking unchanged |
| Tight limits | max extra 0.5 km / 2 min | empty state that suggests raising limits |

## 5. Demo scenario (about 5 minutes)

1. **Onboarding**: read the one-line problem statement and point to the location rationale. Tap
   *Allow location & continue*.
2. **Planner**: *Use current location* (emulator location set to Monas, Jakarta) shows the
   accuracy. Search "Gedung Sate" and pick it. Mode Car. Categories Rest, Food and Scenic. Max
   5 km / 15 min.
3. **Plan trip**: narrate the stages (route → searching along the route → measuring detours →
   ranking → explaining).
4. **Route map**: the real route; markers coloured by category. Tap a mid-route marker to open the
   bottom sheet: "+260 m, +2 min, 43 % into trip".
5. **Pitstops**: #1 is a mid-trip stop with almost zero detour. Explain the score
   (35 % detour, 30 % position, 20 % preference, 15 % data completeness) and the label
   "Rule-based / AI explanation".
6. **Details**: "measured on the road network: trip via this stop is 170 km / 2 h 8 min". Point
   out that no ratings are shown because none are invented.
7. **Itinerary**: add 2 stops, then *Order along route*. Show the totals and the "added by stops"
   cost. Then *Start navigation (external app)*.
8. **Settings**: preferred categories change the ranking; the AI status shows that ranking never
   depends on AI.

Backup: public Overpass can take 1–2 minutes. Plan the demo trip once before presenting (the last
trip is restored), and keep the screenshots in `docs/screenshots/` ready.

## 6. Known limitations

- **Speed**: a long route takes about 40–120 s, mostly in the shared Overpass instances. One
  category can time out; this is shown as a partial-result warning.
- **Public services**: OSRM demo servers and Overpass are free, shared and rate-limited. They are
  suitable for a university demo, not for production traffic.
- **OSM data**: coverage and naming vary; opening hours are often missing; there are **no ratings
  or reviews, by design**.
- **AI**: not yet exercised against a real LLM (no key on the development machine). Gemini (free) and Claude are supported; add `GEMINI_API_KEY` to test it. The
  contract, validation, fallback and guards are tested.
- **Map** needs OpenGL ES 3.0. Some old emulator images and very old phones show a notice instead.
- **APK size** (debug about 75 MB) is inflated by MapLibre and Conscrypt native libraries for all
  ABIs. Use App Bundles or ABI splits for release.
- **Not implemented**: turn-by-turn navigation (handed to an external app, on purpose), offline
  maps, live re-ranking while driving, and a physical-device test run.
- `maps.mail.ru` (one Overpass mirror) uses a HARICA root CA that older Android versions do not
  trust; it is simply skipped in failover.
