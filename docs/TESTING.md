# Testing report

Automated tests were last run on 11 December 2026. The live and device runs (§1 *Live integration
run*, §2, §3) date from 3–4 December 2026, **before** place search moved from Overpass to Geoapify
and before the interface redesign and speedometer. They have not been repeated.

## 1. Automated tests

```bash
./gradlew :app:testDebugUnitTest            # Android app, JVM unit tests
cd backend && npm test                      # backend
PITSTOP_LIVE=1 ./gradlew :app:testDebugUnitTest --tests "*LiveIntegrationTest*" --rerun   # opt-in, hits real services
```

| Suite | Tests | Result | What it covers |
|---|:-:|---|---|
| GeoUtilsTest | 11 | pass | haversine, polyline length, point→polyline projection, Douglas–Peucker, coordinate validation |
| DetourCalculatorTest | 4 | pass | via − direct, clamp at 0, distance-to-route ≠ detour, route fraction |
| CategoryClassifierTest | 7 | pass | tag → category, unnamed rules, filters for selected categories |
| CandidateFilterTest | 9 | pass | limits, categories, names, pre-selection spreads along the route |
| RecommendationScorerTest | 11 | pass | weights, detour, route position, affordability |
| ExplanationTemplateTest | 4 | pass | uses only real facts, says "estimated", states missing data |
| UserPreferencesTest | 4 | pass | sanitizing out-of-range and non-finite values |
| ItineraryCalculatorTest | 7 | pass | order along route, move and remove, waypoints, totals and extras |
| RecommendPitstopsUseCaseTest | 15 | pass | happy path and failure scenarios |
| PoiRepositoryTest | 18 | pass | the Overpass repository (no longer used by the app) |
| RoutingRepositoryTest | 5 | pass | GeoJSON route, NoRoute, fallback server, detour matrix |
| AiSanitizeTest | 2 | pass | unknown ids and blank text dropped, long text truncated |
| **Total (app)** | **97 + 1 live** | **97 pass, 0 fail**; the live test is skipped unless `PITSTOP_LIVE=1` | |
| backend `npm test` | 9 | **8 pass, 1 fail** | Gemini provider with mocked fetch, schema validation, output guard, HTTP errors, `/health` |

The failing backend test is *rejects bad ids, too many items, negative numbers*: the id format check
in `server.mjs` is commented out so that Geoapify ids pass, but the test still expects `"drop table"`
to be rejected.

Not covered by automated tests: the Geoapify repository, `/v1/places`, `/v1/autocomplete` and the
speedometer.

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

## 2. Device testing (earlier version, 3–4 December)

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

No physical-device run is recorded. The physical-device steps are in the README §5.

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
| Permission denied | Onboarding → *Allow* → *Deny*, then *Use current location* and deny | planner shows "Location permission denied…" + *Settings*; typed origin works |
| Location off | turn off location, tap *Use current location* | "Location services are turned off" + *Turn on* |
| No internet | airplane mode, plan a trip | "No Internet connection…" + *Retry* |
| No route | Walking, Jakarta → an island destination | "No route could be found… for the selected travel mode" |
| No backend | stop the backend, plan a trip | the pitstop search fails with an error |
| No AI | backend running without an AI key | warning + rule-based explanations; ranking unchanged |
| Tight limits | max extra 0.5 km / 2 min | empty state that suggests raising limits |

## 5. Demo scenario (about 5 minutes)

Before presenting, start the backend (`start-backend.bat`) with a Geoapify key.

1. **Onboarding**: read the problem statement and point to the location rationale. Tap
   *Allow location & continue*.
2. **Plan**: *Use current location* (emulator location set to Monas, Jakarta). Type "Gedung Sate"
   and pick a suggestion; show the map picker too. Mode Car. Categories Food, Attraction, Travel
   facility and Minimarket (Rest area and Photo spot return nothing yet). Max 5 km / 15 min.
3. **Plan trip & find pitstops**: narrate the stages (route → search → detours → ranking →
   explaining).
4. **Maps**: the real route and coloured markers. Filter by category, open the pitstop list.
5. **Details**: detour impact, *Why this pitstop*, and the score breakdown. Point out that no
   ratings are shown because none are invented.
6. **Itinerary**: add 2 stops, *Order along route*, show the totals, then
   *Start navigation (external app)*.
7. **Speedometer**: speed, G-force and compass (best on a physical phone).
8. **Settings**: default travel mode and preferred categories, which change the ranking.

## 6. Known limitations

- **Backend required** for finding pitstops.
- **Rest area** and **Photo spot** return no results: no Geoapify category is mapped yet.
- **Place detail is thin**: Geoapify results carry no opening hours, contacts or other OSM tags.
- **At most 100 places** are fetched per search, across all selected categories.
- **Suggestions** are limited to Indonesia.
- **Public services**: OSRM demo servers, Nominatim and the Geoapify free tier are rate-limited.
  They suit a university demo, not production traffic.
- **Map** needs OpenGL ES 3.0.
- **Speedometer** depends on the sensors of the device; the speed unit is km/h only.
- **Not implemented**: turn-by-turn navigation (handed to an external app, on purpose), offline
  maps, and live re-ranking while driving.
