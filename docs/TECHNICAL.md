# Pitstop Recommender: technical design

All numbers below are the values in the code; the main files are named in each section.

## 1. Pipeline overview

`domain/usecase/RecommendPitstopsUseCase.kt` runs five visible stages (shown in the UI as progress):

```
ROUTING ──► SEARCHING ──► DETOURS ──► RANKING ──► EXPLAINING
 OSRM        Overpass      OSRM table   on-device    AI backend
 route O→D   corridor POIs  O→P, P→D    score        (optional) or templates
```

1. **Route**: OSRM computes the road route O→D (geometry, distance, duration).
2. **Corridor search**: the route is simplified to ≤120 points, and Overpass returns OSM places
   within the corridor around it.
3. **Filter + pre-select**: places are classified into categories, unusable ones are rejected, and
   up to 12 per category are chosen, spread over the length of the route.
4. **Detour**: the OSRM table API measures O→P and P→D for every chosen place on the road network.
5. **Rank + explain**: a transparent score; the top results get an AI explanation or a template one.

The use case runs in an app-scoped `TripSession` (`presentation/state/TripSession.kt`), so a
rotation or a tab switch does not restart a search.

## 2. GPS and location (`core/location/LocationProvider.kt`)

- **Permissions**: `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` only, requested at runtime
  from onboarding or the *Use current location* button. **No background location.** The rationale
  is shown before the system dialog. Approximate-only grants (Android 12+) are accepted.
- **Provider**: on devices with Google Play services it uses the Fused Location Provider
  `getCurrentLocation(PRIORITY_HIGH_ACCURACY)`; otherwise it falls back to `LocationManagerCompat.getCurrentLocation`
  on the GPS or network provider. If no fresh fix arrives, the last known location is used if it is
  recent.
- **Outcomes** are typed (`LocationOutcome`): success with accuracy, permission denied, location
  services off, or unavailable. Each maps to a specific UI message with an action (*Settings*,
  *Turn on*, *Retry*). The typed address is always an alternative.
- The accuracy is shown to the user (e.g. "✓ GPS ±5 m"), and the coordinate is reverse-geocoded to
  a readable name.
- While a map is visible, a lifecycle-aware `callbackFlow` of location updates shows *you are here*.
  It stops when the screen stops.

## 3. Digital map (`core/map/PitstopMap.kt`)

- **MapLibre Native 13.8** (OpenGL ES build) with the **OpenFreeMap "liberty"** vector style
  (OpenStreetMap data, no key).
- The route line, origin and destination markers, the user location and the pitstop markers are
  GeoJSON sources with data-driven Circle, Line and Symbol layers, with colours per category.
  Marker taps use `queryRenderedFeatures`, which opens the bottom sheet on the *Route map* screen.
- The camera fits the route bounds, or focuses on one place on the details screen.
- The OSM attribution is always visible.
- `MapView` is hosted in Compose via `AndroidView`, and its lifecycle is forwarded from the
  `LifecycleOwner`.
- **Renderer choice (found in testing):** the default MapLibre 13 artifact renders with **Vulkan**
  and crashes with `No Vulkan compatible GPU found` on devices without Vulkan. The app therefore
  uses `android-sdk-opengl`. MapLibre needs **OpenGL ES 3.0**, so on ES 2.0-only hardware (e.g. the
  API 24 emulator image) the map is replaced by a message and every other feature keeps working.

## 4. Routing (`data/repository/RoutingRepositoryImpl.kt`)

- **OSRM** on the FOSSGIS servers: `routing.openstreetmap.de/routed-car|routed-bike|routed-foot`,
  so each travel mode uses its own profile. For car there is a fallback to
  `router.project-osrm.org`.
- `route`: `overview=full&geometries=geojson`. OSRM error codes are parsed (`NoRoute`, `NoSegment`
  → *No route for this travel mode*). Network errors try the fallback server, but a real
  "no route" result does not.
- `table`: `sources`/`destinations` with `annotations=distance,duration`, batched at 40 places.
  Two calls per batch:
  - `O → {D, P1…Pn}`
  - `{P1…Pn} → D`
- **TLS 1.3 (found in testing):** the FOSSGIS OSRM servers accept *only* TLS 1.3, which Android
  supports natively from Android 10. On API 24–28 the app uses the bundled **Conscrypt** provider
  for its sockets, while keeping the platform trust manager so the network security config still
  applies (`core/network/NetworkModule.kt`).

## 5. Corridor POI discovery (`data/repository/PoiRepositoryImpl.kt`)

- **Corridor half-width** = `maxExtraKm × 1000 / 2.8`, clamped to **250–2 500 m**. A place
  further than this from the route cannot fit the user's extra-distance limit (going there and back
  needs ≥ 2 × the distance, times a road factor of about 1.4).
- The route is simplified with **Douglas–Peucker** down to **≤120 points**
  (`GeoUtils.simplifyToMaxPoints`).
- The **Overpass QL** query uses `nwr[tag](around:R, lat1,lon1, …)` per OSM key: an exact match
  for single values (measured about 3× faster) and a regex for several values. Output is
  `out center tags 400`.
- **One query per category, at most 2 concurrent.** Measured against public instances: a single
  combined query costs the *sum* of its statements (45–55 s), while parallel per-category queries
  cost roughly the slowest one.
- **Mirrors**: overpass-api.de → overpass.openstreetmap.fr → private.coffee → maps.mail.ru →
  kumi.systems. The search is "sticky" to the mirror that answered last, runs 2 rounds with
  exponential back-off, and treats 429/502/503/504 as retryable.
- **Overall budget** of 90 s. A category that fails or runs out of time becomes a **partial-result
  warning** ("Couldn't load Scenic viewpoint… other categories are shown"). The search fails
  completely only if *every* category fails.
- Results are **deduplicated** by id and by same name and category within 80 m (e.g. a node and a
  building for the same place).

### Categories (`domain/recommendation/CategoryClassifier.kt`)

| Category | OSM tags (examples) | Notes |
|---|---|---|
| Rest area | `highway=rest_area\|services`, `tourism=picnic_site`, `leisure=park` | parks must have a name |
| Food & drink | `amenity=restaurant\|cafe\|fast_food\|food_court` | must have a name |
| Scenic viewpoint | `tourism=viewpoint`, `waterway=waterfall` | waterfalls must have a name |
| Photo spot | `tourism=artwork`, `historic=monument\|memorial`, `man_made=lighthouse` | artwork, monuments and memorials must have a name |
| Attraction | `tourism=attraction\|museum\|theme_park\|zoo\|gallery`, `historic=castle\|ruins\|archaeological_site` | must have a name |
| Travel facility | `amenity=fuel\|charging_station\|toilets` | |
| Minimarket | `shop=convenience` + `brand=Indomaret\|Alfamart\|Alfamidi` | only these brands; Geoapify: `commercial.convenience`, filtered by name |

## 6. Detour calculation (`domain/recommendation/DetourCalculator.kt`)

Detour = the **extra** cost of the trip O→P→D compared with the direct trip O→D, **on the road network**:

```
extra_distance = d(O→P) + d(P→D) − d(O→D)
extra_time     = t(O→P) + t(P→D) − t(O→D)
```

Small negative values can appear because the table snaps P to the nearest road, so results are
clamped to ≥ 0. Every place also gets:

- *distance to route*: perpendicular projection onto the route polyline.
- *route fraction*: how far along the trip it is, 0–100 %.

**Fallback (labelled "estimated").** If the OSRM table call fails, or a pair has no route:

```
extra_distance ≈ 2 × distance_to_route × 1.4      (road factor)
extra_time     ≈ extra_distance / mode speed + 60 s
```

The UI and the explanation then say **"estimated"**, and the result screen shows a warning.
Places whose extra distance or time exceeds the user's limits are removed.

## 7. Hybrid recommendation

### Stage 1: rule-based filtering (`CandidateFilter.kt`)

Places are rejected if:

- their coordinates are invalid,
- their category is not selected,
- they are unnamed where a name is required, or
- after measurement, their extra distance or extra time exceeds the user's limits.

Being outside the corridor and being a duplicate are handled earlier, in the corridor query and in
deduplication.

**Pre-selection**: the route is split into **6 sections**, and places are picked round-robin
through the sections, nearest to the route first, **12 per category**. Without this, dense cities
at both ends of a trip took every slot (seen in testing).

### Stage 2: transparent scoring (`RecommendationScorer.kt`)

```
score = 0.315·E + 0.18·C + 0.135·Q + 0.27·S + 0.10·A    (0 … 1, shown as 0 … 100)

E  detour efficiency    = 1 − (0.6·t/t_max + 0.4·d/d_max)      t, d = extra time, extra distance; max = user limits
C  category relevance   = 1.0 if a preferred category (Settings), else 0.6
Q  metadata quality     = (number of OSM field groups present) / 4, capped at 1
                          groups: name · opening_hours · website · phone · wheelchair · details · wiki/image · address
S  route suitability    = 0.7·position + 0.3·proximity
                          position  = 1 between 20 % and 80 % of the trip, falling linearly to 0 at the ends
                          proximity = 1 − distance_to_route / corridor_width
A  affordability        = estimate from the place type (OSM has no prices):
                          restaurant 0.25 (expensive) · cafe 0.5 (moderate) · food court 0.75 (neutral) · other 1.0 (cheap)
```

Why these weights: the problem statement is *"without an unnecessary detour"*, so detour carries
the most weight. *Where* in the trip a stop falls is next, because a stop 2 km after
departure is rarely useful. Category preference and data quality break ties. Affordability (0.10)
was added later; the original four weights (0.35/0.20/0.15/0.30) were scaled by 0.9 so their
balance is unchanged. **No ratings,
reviews, popularity or opening status are used or invented.** OSM has none of these reliably, and
only tag *presence* is scored. The full breakdown is shown on the Place details screen.

Results: the 25 highest-scoring places are kept.

### Stage 3: grounded explanations

- **Template** (always available, `ExplanationTemplates.kt`) is generated from the facts:
  - type, position along the trip, and distance from the route;
  - the measured or estimated extra cost, or "practically on your way" below 100 m and 60 s;
  - OSM cuisine, opening hours ("verify before going") and wheelchair access;
  - a "limited details" note when OSM has little data.
- **AI** (optional): the top ≤12 items are sent to the backend with only these facts. Allow-listed
  OSM keys go in `osmFacts`: `cuisine, opening_hours, wheelchair, brand, operator, description, …`.
  The backend (`backend/server.mjs`):
  - validates input with zod (64 KB limit, ≤15 items, strict id format), and rate-limits to 20 requests per minute per IP;
  - calls the configured LLM with a system prompt that forbids unsupported claims, using structured
    JSON output (`{explanations:[{id,text}]}`):
    - **Google Gemini** (default, free tier, `AI_PROVIDER=gemini`): `generateContent` with
      `responseMimeType: application/json` and a response schema. The key is sent in the
      `x-goog-api-key` header, and there is a 25 s timeout.
    - **Claude** (`AI_PROVIDER=anthropic`, `claude-opus-5-5`): structured output, low effort, and
      server-side fallbacks;
  - **guards the output**: unknown ids are dropped, and texts mentioning ratings, stars or reviews
    are dropped, so that id falls back to its template.
- The app **sanitizes again**: only known ids are accepted, and text is cut to 600 characters. Every
  card shows its source: "AI explanation" or "Rule-based explanation".
- **The API key exists only on the backend.** The APK contains just the backend URL.

## 8. Error handling and data honesty

| Situation | Behaviour |
|---|---|
| No internet / DNS failure | "No Internet connection…" with *Retry* |
| Server slow or 502/503/504 | mirror failover and retry rounds, then "took too long" |
| 429 rate limit | "public service is busy, wait and retry" |
| TLS failure | "Secure connection failed…" (distinct from no internet) |
| No route for the mode | "No route… for the selected travel mode" (no pointless retry on another server) |
| Some POI categories failed | results for the rest, plus a warning naming the failed categories |
| Detour table failed | estimated detours, labelled as such, plus a warning |
| AI not configured, down or invalid | template explanations plus a warning; ranking unchanged |
| Nothing within the limits | an empty state that suggests raising the limits |
| GPS denied, off or no fix | a specific message plus an action; a typed origin always works |
| No OpenGL ES 3.0 | map replaced by a notice; lists and itinerary still work |

Persistence:

- **Room** stores the itinerary (`pitstop.db`).
- **DataStore** stores preferences and the last trip.

Both survive app restarts; this was verified on the emulator.

## 9. Third-party services and usage policies

| Service | Used for | Policy notes and how the app complies |
|---|---|---|
| **OpenStreetMap data** (ODbL) | all place data | attribution "© OpenStreetMap contributors" is always shown on the map and in the planner |
| **Nominatim** (nominatim.openstreetmap.org) | place search, reverse geocoding | [usage policy](https://operations.osmfoundation.org/policies/nominatim/): ≤1 request/s (the app throttles to 1.1 s with a mutex), identifying User-Agent, **search only on explicit submit (no autocomplete)**, viewbox bias |
| **Overpass API** (public instances) | corridor POI search | shared, free; queries are bounded (`timeout:80`, `out … 400`, ≤2 concurrent) with back-off on 429/5xx |
| **OSRM** (FOSSGIS `routing.openstreetmap.de`, demo `router.project-osrm.org`) | routes and detour tables | demo servers for light, non-commercial use: one route plus 2 table calls per search, User-Agent set |
| **OpenFreeMap** | vector map tiles and style | free, no key; attribution "© OpenFreeMap © OpenMapTiles" shown |
| **MapLibre Native** (BSD-2) | map rendering | |
| **Google Play services Location** | Fused Location Provider | falls back to the platform LocationManager when unavailable |
| **Conscrypt** (Apache-2.0) | TLS 1.3 on Android 7–9 | |
| **Google Gemini API** (via own backend, default) | explanation text only | free tier; key kept server-side; free-tier prompts may be used by Google to improve products, so only place facts and the route summary are sent (no user location) |
| **Anthropic Claude API** (via own backend, optional) | explanation text only | key kept server-side; same minimal facts |
| **Let's Encrypt ISRG Root X1/X2** (bundled in `res/raw`) | trust on Android 7.0, where these roots are missing | added via network security config, as recommended by Let's Encrypt |

For production use or a large user base, the public demo instances should be replaced by self-hosted
or commercial OSRM, Overpass and Nominatim instances. All endpoints are constants in the
repositories, and the mirror list is a constructor parameter.
