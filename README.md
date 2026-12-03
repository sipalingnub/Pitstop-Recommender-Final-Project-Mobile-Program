# Pitstop Recommender

**"Where can I stop on my journey without an unnecessary detour?"**

Native Android app (Kotlin, Jetpack Compose) for the Final Project theme *Mobile Application Based
on GPS and Digital Map Integration*. You enter an origin (GPS or search) and a destination. The app
calculates the road route, finds real places along the corridor of that route (rest areas, food,
viewpoints, photo spots, attractions, travel facilities), **measures the extra distance and time each
stop adds on the road network**, ranks them with a transparent score, and explains every pick. You
can build a multi-stop itinerary, which is routed again with all stops, and open it in an external
navigation app.

| Route map (Android 13) | Recommendations (Android 7.0) | Itinerary (Android 13) |
|---|---|---|
| ![](docs/screenshots/02_route_map_api33.png) | ![](docs/screenshots/03_recommendations_api24.png) | ![](docs/screenshots/05_itinerary_api33.png) |

More documents:

- [docs/PHASE0_EVALUATION.md](docs/PHASE0_EVALUATION.md): topic validation, evaluation matrix, and comparison with other topics.
- [docs/TECHNICAL.md](docs/TECHNICAL.md): GPS, map, routing, corridor search, detour, scoring, AI, error handling, and third-party services.
- [docs/TESTING.md](docs/TESTING.md): test results, device testing, bugs found and fixed, known limitations, and the demo scenario.

---

## 1. Project structure

```
fp/
├─ app/                         Android app (single module)
│  └─ src/main/java/com/example/pitstoprecommender/
│     ├─ core/        location (GPS), map (MapLibre composable), network (OkHttp/Retrofit, errors), util (geo math, formatting)
│     ├─ data/        remote APIs + DTOs, repositories (OSRM, Overpass, Nominatim, AI backend), Room DB, DataStore
│     ├─ domain/      models, recommendation logic (classifier, filter, detour, scorer, templates, itinerary), use case
│     ├─ presentation/ screens (7), view models, navigation, theme, shared components
│     └─ di/AppContainer.kt     manual dependency injection
│  └─ src/test/...              88 JVM unit tests (+1 opt-in live test)
├─ backend/                     Node.js AI explanation service (holds the LLM key; the app never does)
│  ├─ server.mjs, test/, .env.example
└─ docs/                        evaluation, technical design, testing, screenshots
```

Architecture: **MVVM + repository pattern + use case**, Kotlin Coroutines and Flow, and manual DI
through `AppContainer`. Hilt was not used, to avoid annotation-processing and plugin risk on AGP 9.
The recommendation logic in `domain/` is pure Kotlin and fully unit tested.

## 2. Requirements

| Tool | Version used |
|---|---|
| Android Studio | a recent version supporting AGP 9.3 (uses its bundled JBR); Gradle wrapper 9.5 is included |
| Android Gradle Plugin / Kotlin | 9.3.3 / 2.4.10 (built-in Kotlin) |
| compileSdk / targetSdk / minSdk | 37 / 37 / 24 (Android 7.0) |
| Node.js (only for the AI backend) | 20+ (tested with 22.12) |

The app needs **no API keys**. Every map, routing and place service it uses is a free, keyless
OpenStreetMap-based service (see [docs/TECHNICAL.md §9](docs/TECHNICAL.md#9-third-party-services-and-usage-policies)).

## 3. Build and run the app

1. Open the `fp` folder in Android Studio and let Gradle sync.
2. *(Optional, for AI explanations)* create the AI URL setting, see §4. Without it the app uses
   rule-based explanations and says so on screen.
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
  needs **OpenGL ES 3.0**. Old API 24 emulator images only expose ES 2.0; there the app works but
  shows "Map display is not supported on this device" instead of the map (tested and handled).
- Set a GPS position: Emulator **Extended controls → Location** (e.g. Monas, Jakarta:
  `-6.1754, 106.8272`), or `adb emu geo fix 106.8272 -6.1754` (longitude first).
- The emulator reaches the host computer at `10.0.2.2`.

### Physical device

1. Enable *Developer options → USB debugging*, connect, then `adb devices`.
2. Run from Android Studio. Location: allow *While using the app*. The app never asks for
   background location.
3. For the AI backend running on your laptop: `adb reverse tcp:8787 tcp:8787` and set
   `pitstop.aiBaseUrl=http://127.0.0.1:8787`. Alternatively, deploy the backend and use its HTTPS
   URL.

## 4. AI explanation backend (optional)

The ranking is computed **on the device** and never depends on AI. The backend only rewrites the
explanation text from the facts the app sends, and the app falls back to templates whenever it is
unavailable.

Supported providers (chosen in `backend/.env`):

| Provider | Cost | Key |
|---|---|---|
| **Google Gemini** (default, recommended) | free tier | https://aistudio.google.com → *Get API key* (Google account, no credit card) |
| Claude (Anthropic) | paid | `ANTHROPIC_API_KEY`, or run `ant auth login` once |

```bash
cd backend
npm install
cp .env.example .env        # put GEMINI_API_KEY=... in .env
npm start                   # http://0.0.0.0:8787  (GET /health, POST /v1/explanations)
npm test                    # 9 tests, no real API calls
curl http://127.0.0.1:8787/health   # {"ok":true,"aiConfigured":true,"provider":"gemini",...}
```

**The key stays in `backend/.env` and never goes into the APK.** `.env` is git-ignored. Note that
on Gemini's free tier, Google may use the prompts to improve its products. The app sends only place
facts from OpenStreetMap and the route summary (place names, distances); it never sends your GPS
location.

Point the app at the backend in `local.properties` (see `local.properties.example`):

```properties
pitstop.aiBaseUrl=http://10.0.2.2:8787     # emulator
# pitstop.aiBaseUrl=http://127.0.0.1:8787  # physical device + adb reverse
```

or pass `-Ppitstop.aiBaseUrl=...` to Gradle. Cleartext HTTP is allowed **only** for `10.0.2.2`,
`127.0.0.1` and `localhost` (`res/xml/network_security_config.xml`). The Settings screen shows
whether the AI service is online.

## 5. Status (honest summary)

- **Built and tested.** 88 unit tests pass (plus 1 opt-in live test) and 9 backend tests pass. The full user flow was driven
  on an **Android 7.0 (API 24)** emulator and an **Android 13 (API 33)** emulator against the real
  public services, including the map, markers, bottom sheet and itinerary on API 33. Details are in
  [docs/TESTING.md](docs/TESTING.md).
- **AI explanations through a real LLM were not exercised end-to-end**, because no API credential
  was available on the development machine. The full app↔backend contract *was* tested: the
  request passes the backend's validation, the backend answers `503 not configured`, and the app
  falls back to rule-based explanations and shows a warning. Set a key and run the backend to enable
  AI text.
- Public OSM services are shared and sometimes slow. A full search on a 170 km route takes about
  40–120 s, dominated by Overpass. See *Known limitations* in [docs/TESTING.md](docs/TESTING.md#6-known-limitations).
