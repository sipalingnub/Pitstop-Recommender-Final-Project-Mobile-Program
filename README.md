# Pitstop Recommender

**"Where can I stop on my journey without an unnecessary detour?"**

Native Android app (Kotlin, Jetpack Compose) for the Final Project theme *Mobile Application Based
on GPS and Digital Map Integration*. You enter an origin and a destination (type it, pick it on the
map, or use GPS). The app calculates the road route, finds real places along the corridor of that
route (food, viewpoints, attractions, travel facilities, minimarkets), **measures the extra distance
and time each stop adds on the road network**, ranks them with a transparent score, and explains
every pick. You can build a multi-stop itinerary, which is routed again with all stops, and open it
in an external navigation app. A separate speedometer screen shows speed, G-force and compass
heading from the phone's sensors.

| Route map (Android 13) | Recommendations (Android 7.0) | Itinerary (Android 13) |
|---|---|---|
| ![](docs/screenshots/02_route_map_api33.png) | ![](docs/screenshots/03_recommendations_api24.png) | ![](docs/screenshots/05_itinerary_api33.png) |

*The screenshots are from an earlier version of the interface.*

More documents:

- [docs/PHASE0_EVALUATION.md](docs/PHASE0_EVALUATION.md): topic validation, evaluation matrix, and comparison with other topics.
- [docs/TECHNICAL.md](docs/TECHNICAL.md): GPS, map, routing, corridor search, detour, scoring, AI, error handling, and third-party services.
- [docs/TESTING.md](docs/TESTING.md): test results, device testing, bugs found and fixed, known limitations, and the demo scenario.

---

## 1. Features

| Screen | What it does |
|---|---|
| Onboarding | explains the app and asks for foreground location (optional) |
| Plan | origin and destination with type-ahead suggestions, map picker or GPS; travel mode (car, bicycle, walking); categories; maximum extra distance and time |
| Maps | route and category-coloured markers, category filters, ranked pitstop panel, add to itinerary |
| Place details | detour impact, explanation, score breakdown, available data, navigate |
| Itinerary | reorder and remove stops, *Order along route*, totals, external navigation |
| Speedometer | GPS speed, G-force, compass heading and turn rate |
| Settings | default travel mode and preferred categories |

## 2. Project structure

```
.
├─ app/                          Android app (single module)
│  └─ src/main/java/com/example/pitstoprecommender/
│     ├─ core/           location (GPS), map (MapLibre composables), network (OkHttp/Retrofit, errors), util
│     ├─ data/           remote APIs + DTOs, repositories (OSRM, places and suggestions via backend,
│     │                  Nominatim, AI), Room DB, DataStore
│     ├─ domain/         models, recommendation logic, repository interfaces, use case
│     ├─ presentation/   screens, view models, navigation, theme, shared components, TripSession
│     └─ di/AppContainer.kt      manual dependency injection
│  └─ src/test/                  JVM unit tests
├─ backend/                      Node.js service: places, suggestions, AI explanations (holds all API keys)
│  ├─ server.mjs                 the HTTP server
│  ├─ api/index.mjs, vercel.json deployment to Vercel
│  └─ test/
├─ docs/                         evaluation, technical design, testing, screenshots
└─ start-backend.bat             Windows helper: adb reverse + npm start
```

Architecture: **MVVM + repository pattern + use case**, Kotlin Coroutines and Flow, and manual DI
through `AppContainer`. Hilt was not used, to avoid annotation-processing and plugin risk on AGP 9.
The recommendation logic in `domain/` is pure Kotlin and unit tested.

## 3. Requirements

| Tool | Version used |
|---|---|
| Android Studio | a recent version supporting AGP 9.3 (uses its bundled JBR); Gradle wrapper 9.5 is included |
| Android Gradle Plugin / Kotlin | 9.3.3 / 2.4.10 (built-in Kotlin) |
| compileSdk / targetSdk / minSdk | 37 / 37 / 24 (Android 7.0) |
| Node.js (for the backend) | 20+ (tested with 22.12) |
| Geoapify API key | free tier, from https://www.geoapify.com |
| Gemini or Anthropic API key | optional, only for AI explanations |

The APK contains **no API keys**. Keys live only in the backend.

## 4. Backend setup

**The backend is required to find pitstops.** The map, routing and the Search button work without
it, but the pitstop search goes through the backend.

| Endpoint | Purpose | Key needed |
|---|---|---|
| `GET /health` | status of the service and AI configuration | none |
| `POST /v1/places` | places along the route (Geoapify Places) | `GEOAPIFY_API_KEY` |
| `GET /v1/autocomplete` | type-ahead place suggestions, Indonesia only (Geoapify) | `GEOAPIFY_API_KEY` |
| `POST /v1/explanations` | AI explanation text (Gemini or Claude) | `GEMINI_API_KEY` or `ANTHROPIC_API_KEY` |

Create `backend/.env` (git-ignored):

```properties
# required
GEOAPIFY_API_KEY=your-key

# optional: AI explanations
AI_PROVIDER=gemini                 # gemini or anthropic
GEMINI_API_KEY=your-key            # free tier: https://aistudio.google.com
# GEMINI_MODEL=gemini-2.5-flash
# ANTHROPIC_API_KEY=your-key
# PITSTOP_MODEL=claude-opus-5-5

# optional: server
# PORT=8787
# HOST=0.0.0.0
# AI_MAX_ITEMS=6
# RATE_LIMIT_PER_MIN=20
# SUGGEST_RATE_LIMIT_PER_MIN=60
```

Run it:

```bash
cd backend
npm install
npm start                             # http://0.0.0.0:8787
curl http://127.0.0.1:8787/health     # {"ok":true,"aiConfigured":true,"provider":"gemini",...}
npm test
```

On Windows with a USB phone, run `start-backend.bat` instead. It forwards port 8787 to the phone and
starts the server. Run it again after reconnecting the phone.

### Deploy to Vercel (optional)

`backend/` is ready for Vercel (`vercel.json`, `api/index.mjs`). Deploy that folder, set the same
variables in the Vercel project settings, and use the HTTPS URL in the app.

### Point the app at the backend

In `local.properties` (see `local.properties.example`), then rebuild:

```properties
pitstop.aiBaseUrl=http://10.0.2.2:8787             # emulator
# pitstop.aiBaseUrl=http://127.0.0.1:8787          # physical device + adb reverse
# pitstop.aiBaseUrl=https://your-backend.vercel.app
```

or pass `-Ppitstop.aiBaseUrl=...` to Gradle. Despite its name, this URL is used for places and
suggestions as well as AI. Cleartext HTTP is allowed **only** for `10.0.2.2`, `127.0.0.1` and
`localhost` (`res/xml/network_security_config.xml`).

The ranking is computed **on the device** and never depends on AI. Without an AI key, the app uses
rule-based explanations. Note that on Gemini's free tier, Google may use the prompts to improve its
products. The AI request contains place facts and the trip summary (including origin and destination
names), not raw GPS coordinates.

## 5. Build and run the app

1. Start the backend and set `pitstop.aiBaseUrl` (§4).
2. Open the project folder in Android Studio and let Gradle sync.
3. Run the `app` configuration on an emulator or a device.

From the command line:

```bash
# Windows (Git Bash): use Android Studio's JDK
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"
./gradlew :app:assembleDebug          # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # unit tests
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Emulator

- Use a **Google Play / Google APIs system image, API 26 or newer** (tested: API 33). The map
  needs **OpenGL ES 3.0**. Old API 24 emulator images only expose ES 2.0; there the app shows a
  notice instead of the map.
- Set a GPS position: Emulator **Extended controls → Location** (e.g. Monas, Jakarta:
  `-6.1754, 106.8272`), or `adb emu geo fix 106.8272 -6.1754` (longitude first).
- The emulator reaches the host computer at `10.0.2.2`.

### Physical device

1. Enable *Developer options → USB debugging*, connect, then `adb devices`.
2. For a backend on your laptop: set `pitstop.aiBaseUrl=http://127.0.0.1:8787` and run
   `start-backend.bat` (or `adb reverse tcp:8787 tcp:8787` and `npm start`).
3. Run from Android Studio. Location: allow *While using the app*. The app never asks for
   background location.

## 6. Status

As of 11 December 2026:

- **Android unit tests:** 97 pass, 1 opt-in live test skipped.
- **Backend tests:** 8 of 9 pass. The failing one expects `/v1/explanations` to reject a malformed
  place id, but that format check is currently disabled in `server.mjs` so that Geoapify ids are
  accepted.
- **Rest area** and **Photo spot** can be selected in the app but return no results yet, because
  they have no Geoapify category mapped.
- Device testing was done on the earlier version; see [docs/TESTING.md](docs/TESTING.md).
