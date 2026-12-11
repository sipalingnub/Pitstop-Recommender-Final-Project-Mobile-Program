# Phase 0: academic topic validation

**Theme:** *Mobile Application Based on GPS and Digital Map Integration*
**Topic:** Pitstop Recommender, which recommends multi-category stops along a planned route,
ranked by the measured extra distance and time they add.

Scores run from 1 (weak) to 5 (strong). They were set conservatively and revised after
implementation and testing. The evidence column points to the code or test that supports each
score.

## 1. Evaluation matrix

| # | Criterion | Score | Evidence | Risks | Improvement |
|---|---|:-:|---|---|---|
| 1 | Relevance to native Android programming | **5** | Kotlin, Jetpack Compose, Material 3, Navigation Compose, MVVM, Coroutines/Flow, Room, DataStore, runtime permissions, device sensors, lifecycle-aware MapView; earlier version tested on API 24 and API 33 | none significant | — |
| 2 | Meaningful GPS use | **3** | GPS gives the trip origin (Fused with LocationManager fallback, accuracy shown, every permission and service state handled) the *you are here* marker on maps, and live speed on the speedometer screen | continuous GPS is used only for viewing and speed, not for the recommendation; a reviewer may see it as lighter than a tracker | optional "during the trip" mode: re-rank remaining stops from the live position (foreground only) |
| 3 | Meaningful digital map integration | **4** | interactive MapLibre map with the real route polyline, origin, destination and user markers, category-coloured pitstop markers, marker tap → bottom sheet, fit-to-route, itinerary map | needs OpenGL ES 3.0 (handled with a fallback notice); tiles depend on a free public provider | offline tile caching for the planned corridor |
| 4 | Geospatial processing | **5** | point-to-polyline projection, along-route fraction, Douglas–Peucker simplification, corridor buffer query, section-based spatial sampling, proximity dedup (`GeoUtils`, `CandidateFilter`, 11 + 9 unit tests) | — | — |
| 5 | Route calculation | **5** | OSRM route per travel mode, plus **many-to-many OSRM table** to compute O→P→D detours on the road network; itinerary re-routed with all stops | public demo servers (rate and availability) | self-hosted OSRM for production |
| 6 | AI necessity | **2** | ranking is deterministic and transparent **by design**; the LLM only turns facts into natural-language explanations, with a template fallback | AI can look decorative; a reviewer may ask "why AI?" | be explicit that the *recommendation* is algorithmic and the AI adds explanation; the value is readability, not decisions. This is the honest framing used in the app ("Rule-based explanation" / "AI explanation" label) |
| 7 | Technical feasibility | **4** | built; 97 unit tests pass, 8 of 9 backend tests pass; earlier version verified on two emulators | depends on our backend and the Geoapify quota; TLS and GPU quirks on old Android (found and fixed) | deploy the backend; caching of place results per route |
| 8 | Data reliability | **3** | OSM-based data (via Geoapify) is real and attributable; nothing is invented (no ratings, no "open now"); missing data is labelled "limited details" | OSM coverage varies by region; place details such as opening hours are not returned; Rest area and Photo spot are not mapped yet | show the OSM "last edited" date; link to OSM to fix data |
| 9 | Differentiation from other groups | **4** | the *route-corridor + measured-detour* question is not a nearby search, a navigation app or a recorder (see §2) | overlap with food-discovery (LokaRasa) and navigation (ARAHIN) topics, depending on their real scope | keep the demo focused on "stop without unnecessary detour" and avoid presenting it as a restaurant guide |
| 10 | Demonstration feasibility | **4** | works on an emulator with a mocked GPS fix, a running backend and a free Geoapify key; a fixed demo route (Jakarta → Bandung) is the planned demo | live public APIs during the presentation (slow or busy) | rehearse; keep screenshots and a screen recording as backup; run the backend locally |

**Total: 39 / 50.** Strong on Android, geospatial and routing; deliberately modest on AI and GPS
intensity.

### Modifications made after evaluation (before and during implementation)

1. **AI role narrowed** from "AI recommends" to "algorithm recommends, AI explains". This keeps the
   recommendation verifiable and testable, avoids hallucinated facts, and lets the app work
   without AI.
2. **Detour measured on the road network** (OSRM table) instead of straight-line distance, because
   that is the actual differentiator.
3. **Route-section sampling** was added after testing showed that dense cities at both ends of the
   trip dominated the results.
4. **Place search moved from public Overpass to Geoapify** through our own backend, because the
   public Overpass instances were slow and often failed.
5. **Speedometer screen added**, using GPS and motion sensors.

## 2. Comparison with other topics

> **Note.** The assignment lists these topics **by name only**. The "presumed scope" column is
> inferred from the names and the course theme; it is *not* taken from the groups' actual
> proposals. Please check it against the real descriptions before submitting.

| Topic | Presumed scope (from name) | Overlap with Pitstop Recommender | Difference |
|---|---|---|---|
| Path Recorder | records a GPS track | GPS, map polyline | we plan *before* the trip and query places; we do not record |
| AI wildlife reporting with GPS | geotagged citizen reports + AI identification | GPS, map markers, AI | user-generated reports vs. route-based discovery of existing places |
| Emergency reporting & environmental risk mapping | report incidents, map risk zones | map layers, location | safety and reporting vs. trip-stop planning |
| PlayOn | (likely) finding sports or play venues nearby | nearby-place search | nearby radius vs. **route corridor + detour cost** |
| PLOOP | unknown from the name | — | to be confirmed |
| ROVE | (likely) travel or exploration | travel theme | to be confirmed; if it is "explore places around me", our corridor and detour model is the difference |
| Tilas | (likely) trail or track related | GPS track or map | to be confirmed |
| OBATIN | (likely) finding pharmacies or medicine | POI search | single-category nearby search vs. multi-category along a route |
| MotoPulse | (likely) motorcycle trip or vehicle telemetry | road trips | vehicle monitoring vs. stop recommendation |
| **LokaRasa** | (likely) local culinary discovery | **Food category, POI cards, explanations** | LokaRasa (presumably) answers "what to eat around here"; we answer "*where to stop on the way*", across several categories, ranked by extra distance and time. Food is only one category, and a café scores lower than a rest area if it costs a bigger detour |
| KoncoDalan | (likely) travel companion | travel theme | to be confirmed |
| **ARAHIN** | (likely) directions or navigation | **Routing, route polyline, external navigation** | ARAHIN (presumably) guides you from A to B; we **do not do turn-by-turn navigation**. We hand the final itinerary to an external navigation app and use routing only to *measure* detours |

### Unique value

The core question is *"which stops fit **this** trip, and what does each one cost me in extra
kilometres and minutes?"* Answering it needs four things together:

1. a real route,
2. a spatial corridor query,
3. a road-network detour calculation for every candidate, and
4. a transparent ranking.

None of the presumed scopes above combines all four.

### Possible overlaps to watch

- A demo that shows mostly restaurants would look like LokaRasa. Use mixed categories and
  emphasise the detour numbers.
- A demo that shows mostly the route line would look like ARAHIN. Emphasise that the route is an
  *input* to the recommendation.
