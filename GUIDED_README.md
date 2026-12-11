# 🚀 GUIDED README: Pitstop Recommender (Demo & Code Guide)

Dokumen ini disusun sebagai **panduan komprehensif** untuk memahami arsitektur kode, struktur folder, integrasi API, penerapan AI, render peta, serta poin-poin penting yang perlu diketahui saat **demo proyek akhir**.

---

## 📋 Daftar Isi
1. [Ringkasan Proyek](#1-ringkasan-proyek)
2. [Glosarium Istilah Utama](#2-glosarium-istilah-utama)
3. [Struktur Folder dan Fungsi Kode](#3-struktur-folder-dan-fungsi-kode)
4. [Penerapan AI (Arsitektur & Lokasi Kode)](#4-penerapan-ai-arsitektur--lokasi-kode)
5. [Render Peta & Integrasi API Eksternal](#5-render-peta--integrasi-api-eksternal)
6. [Algoritma Rekomendasi & Pipeline 6 Tahap](#6-algoritma-rekomendasi--pipeline-6-tahap)
7. [Panduan Langkah Demo & Tanya-Jawab](#7-panduan-langkah-demo--tanya-jawab)

---

## 1. Ringkasan Proyek

**Pitstop Recommender** adalah aplikasi Android berbasis Jetpack Compose yang membantu pengemudi menemukan tempat pemberhentian (*pitstop*) paling efisien sepanjang rute perjalanan (*road trip*).

### Fitur Unggulan:
- 🗺️ **Routing Koridor Geodesi:** Mencari pitstop di sepanjang rute perjalanan aktual (bukan hanya radius melingkar).
- ⏱️ **Matriks Detour Akurat:** Menghitung tambahan jarak dan waktu tempuh nyata berbasis jaringan jalan (OSRM).
- ⚖️ **Multi-Factor Scoring Engine:** Memeringkatkan tempat berdasarkan efisiensi detour, posisi rute, preferensi kategori, dan kelengkapan data.
- 🤖 **Penjelasan Berbasis AI (Gemini / Claude Proxy):** Menghasilkan deskripsi alasan rekomendasi tempat secara kontekstual dengan *rule-based fallback* jika offline.
- 📍 **Interactive Map & Live Navigation:** Render peta jalan interaktif berbasis OsmDroid dengan indikator kecepatan GPS real-time.

---

## 2. Glosarium Istilah Utama

| Istilah | Definisi & Penjelasan |
| :--- | :--- |
| **Pitstop** | Tempat pemberhentian/istirahat sejenak di tengah perjalanan (Rest Area, SPBU, Rumah Makan, Minimarket, Tempat Wisata, Spot Foto). |
| **POI (Point of Interest)** | Titik lokasi spesifik yang memiliki fungsi tertentu pada peta (diambil dari OpenStreetMap atau Geoapify). |
| **Detour** | Simpangan/jarak & waktu tambahan yang harus ditempuh pengemudi untuk mendatangi suatu pitstop dari rute utama. |
| **Corridor (Koridor)** | Area batas (*buffer*) di kanan-kiri jalur rute utama tempat aplikasi mencarikan kandidat tempat pitstop. |
| **OSRM (Open Source Routing Machine)** | Engine navigasi/routing open-source untuk menghitung rute dan matriks waktu/jarak tempuh antar koordinat. |
| **Overpass QL** | Bahasa query HTTP untuk mengambil data tempat/POI secara langsung dari database OpenStreetMap (OSM). |
| **Geoapify** | Layanan REST API untuk pencarian tempat (*Corridor Places*) dan autocomplete (*Type-ahead suggestions*). |
| **Nominatim** | Layanan geocoding (pencarian nama tempat ke koordinat lat/lon dan sebaliknya). |
| **Recommendation Scorer** | Algoritma matematis untuk menghitung skor (*scoring*) kelayakan tempat berdasarkan jarak detour, posisi rute, dan kelengkapan data. |
| **Rule-Based Fallback** | Template pembuat penjelasan otomatis berbasis aturan (*deterministic templates*) yang berjalan di perangkat HP jika AI offline/gagal. |
| **Trip Facts & Explanation Facts** | Kumpulan fakta terstruktur (jarak detour, waktu tambahan, jenis tempat, tag OSM) yang dikirimkan ke LLM sebagai konteks penjelasan. |

---

## 3. Struktur Folder dan Fungsi Kode

### 📱 Client Android (`app/src/main/java/com/example/pitstoprecommender/`)

```text
app/src/main/java/com/example/pitstoprecommender/
├── core/                         -> Utility dan Konfigurasi Dasar
│   ├── location/                 -> LocationProvider.kt (Pengelola GPS & Izin Lokasi Android)
│   ├── map/                      -> PitstopMap.kt (Render OsmDroid), LocationPickerMap.kt (Picker Tap Peta)
│   ├── network/                  -> AppResult.kt (Result Wrapper), NetworkModule.kt (Inisialisasi OkHttp & Retrofit)
│   └── util/                     -> GeoUtils.kt (Formula Geodesi Haversine), Format.kt (Formatting Jarak/Waktu)
│
├── data/                         -> Layer Data & Repository
│   ├── local/                    -> ItineraryDb.kt (Database Room / SQLite Simpan Itinerary Lokal)
│   ├── remote/                   -> Apis.kt (Interface Retrofit Nominatim, OSRM, Overpass, Geoapify, AI Backend)
│   └── repository/               -> Implementasi Repository:
│       ├── AiExplanationRepositoryImpl.kt  -> Panggilan API ke Backend AI Proxy
│       ├── GeocodingRepositoryImpl.kt      -> Geocoding & Reverse Geocoding Nominatim
│       ├── PlacesPoiRepositoryImpl.kt      -> Corridor Places Search Geoapify
│       ├── PoiRepositoryImpl.kt            -> Overpass QL OpenStreetMap POI Search
│       ├── RoutingRepositoryImpl.kt        -> OSRM Routing & Detour Matrix
│       └── LocalRepositories.kt            -> Manajemen Simpan/Hapus Itinerary Lokal
│
├── di/                           -> Dependency Injection
│   └── AppContainer.kt           -> Service Locator Manual untuk Inisialisasi Repository & ViewModel
│
├── domain/                       -> Layer Logika Bisnis & Algoritma
│   ├── model/                    -> Models.kt (TripRequest, PoiCandidate, DetourMetrics, PitstopRecommendation, dll)
│   ├── recommendation/           -> Algoritma Perhitungan:
│   │   ├── CandidateFilter.kt        -> Hard limits filtering & pre-selection kandidat
│   │   ├── CategoryClassifier.kt     -> Klasifikasi tag OSM ke 8 Kategori Pitstop
│   │   ├── DetourCalculator.kt       -> Proyeksi Geometri Koridor & Estimasi Detour
│   │   ├── ExplanationTemplates.kt   -> Rule-Based Fallback Explanations
│   │   ├── ItineraryCalculator.kt    -> Kalkulasi urutan & waktu kunjungan itinerary
│   │   └── RecommendationScorer.kt   -> Algoritma Multi-Factor Scoring Engine
│   ├── repository/               -> Repositories.kt (Contract Interface Repository)
│   └── usecase/                  -> RecommendPitstopsUseCase.kt (Orchestrator utama pencarian & AI)
│
└── presentation/                 -> Layer UI (Jetpack Compose)
    ├── components/               -> PitstopBottomBar, PitstopLogo, PitstopSlider, Components.kt, dll
    ├── navigation/               -> AppNavigation.kt (Compose Navigation Controller)
    ├── screens/                  -> Screen Layar Aplikasi:
    │   ├── OnboardingScreen.kt      -> Selamat datang & Panduan Singkat
    │   ├── PlannerScreen.kt         -> Form Input Asal, Tujuan, & Slider Preferensi
    │   ├── RouteMapScreen.kt        -> Peta Rute Navigasi Interaktif & Marker Pitstop
    │   ├── RecommendationsScreen.kt  -> Daftar Kartu Hasil Rekomendasi Pitstop
    │   ├── PlaceDetailScreen.kt     -> Detail Informasi & Penjelasan AI Pitstop
    │   ├── ItineraryScreen.kt       -> Daftar Rencana Kunjungan Tersimpan
    │   ├── SettingsScreen.kt        -> Pengaturan Server AI Backend & Tes Koneksi
    │   └── SpeedometerScreen.kt     -> Speedometer Kecepatan GPS Real-time
    ├── state/                    -> TripSession.kt (State Perjalanan Aktif)
    ├── theme/                    -> Theme.kt, PitstopColor.kt (Sistem Warna Material 3)
    └── viewmodel/                -> PlannerViewModel, ItineraryViewModel, SettingsViewModel, TripViewModels
```

### ⚡ Backend AI Proxy (`backend/`)

```text
backend/
├── api/index.mjs                -> Entry point untuk deployment Serverless (Vercel)
├── server.mjs                   -> HTTP Server utama (Zod Validation, Gemini/Claude Proxy, Caching, Guard)
├── package.json                 -> Dependensi Node.js (Zod, Anthropic SDK, dll)
└── .env                         -> Environment variables (GEMINI_API_KEY, PORT, GEOAPIFY_API_KEY)
```

---

## 4. Penerapan AI (Arsitektur & Lokasi Kode)

AI pada aplikasi ini digunakan untuk memproduksi **penjelasan tekstual (*explanations*)** mengapa suatu tempat direkomendasikan. 

> ⚠️ **Prinsip Penting:** AI **TIDAK** menentukan urutan atau perangkingan tempat. Perangkingan dilakukan 100% secara deterministik & objektif di HP pengemudi. AI hanya menerima tempat yang sudah menduduki peringkat teratas (Top 6) dan membuatkan deskripsi penjelasannya.

### 🛡️ Arsitektur Security Proxy (Client-Backend)
- Aplikasi Android **TIDAK PERNAH** menyimpan API Key LLM di dalam APK.
- Aplikasi mengirim fakta terstruktur ke `backend/server.mjs`.
- Server memvalidasi input, mengontrol cache (SHA-256), memanggil Google Gemini / Claude, dan menyaring klaim halusinasi sebelum dikirim kembali ke HP.

### 📍 Lokasi Kode AI:
1. **Interface & DTO:** `app/src/main/java/com/example/pitstoprecommender/data/remote/Apis.kt` (`AiBackendApi`)
2. **Repository Android:** `app/src/main/java/com/example/pitstoprecommender/data/repository/AiExplanationRepositoryImpl.kt`
3. **Use Case Integration:** `app/src/main/java/com/example/pitstoprecommender/domain/usecase/RecommendPitstopsUseCase.kt` (Tahap 6c)
4. **Backend Server LLM:** `backend/server.mjs` (`SYSTEM_PROMPT`, `explainWithGemini`, `guardExplanations`)
5. **Rule-Based Fallback (Offline):** `app/src/main/java/com/example/pitstoprecommender/domain/recommendation/ExplanationTemplates.kt`

---

## 5. Render Peta & Integrasi API Eksternal

### 🗺️ Render Peta (OsmDroid Engine)
Peta dirender menggunakan library open-source **OsmDroid** tanpa ketergantungan Google Maps SDK berbayar.
- **File Kode utama:** [`PitstopMap.kt`](file:///C:/Users/ARUL/Documents/KULLYEAH/PEMMOB/PitstopRecommender_F/Pitstop-Recommender-Final-Project-Mobile-Program-2/app/src/main/java/com/example/pitstoprecommender/core/map/PitstopMap.kt)
- **Komponen yang Dirender:**
  1. *Tile Provider:* Memuat gambar peta ubin OpenStreetMap.
  2. *Polyline:* Menggambar garis jalur rute perjalanan.
  3. *Markers & Overlays:* Pin khusus untuk Origin, Destination, dan Kategori Pitstop.
  4. *MyLocationOverlay:* Titik lokasi pengguna aktif berbasis GPS HP.

### 📡 List 5 API Eksternal & Internal
Semua kontrak API berada di `app/src/main/java/com/example/pitstoprecommender/data/remote/Apis.kt`:

1. **Nominatim API (`NominatimApi`):** Geocoding nama tempat & reverse geocoding koordinat.
2. **OSRM API (`OsrmApi`):** Menghitung geometri rute jalan & matriks waktu/jarak tempuh detour.
3. **Overpass OSM API (`OverpassApi`):** Query tempat POI (SPBU, Rest Area, Cafe, dll) dari database OpenStreetMap.
4. **Geoapify Places & Autocomplete (`PlacesApi`, `SuggestApi`):** Alternatif pencarian koridor POI cepat & fitur autocomplete ketikan lokasi.
5. **AI Backend API (`AiBackendApi`):** Komunikasi dengan server proxy kita untuk mendapatkan penjelasan Gemini/Claude.

---

## 6. Algoritma Rekomendasi & Pipeline 6 Tahap

Seluruh logika rekomendasi dieksekusi di [`RecommendPitstopsUseCase.kt`](file:///C:/Users/ARUL/Documents/KULLYEAH/PEMMOB/PitstopRecommender_F/Pitstop-Recommender-Final-Project-Mobile-Program-2/app/src/main/java/com/example/pitstoprecommender/domain/usecase/RecommendPitstopsUseCase.kt):

```mermaid
graph TD
    A[1. Routing OSRM] --> B[2. Corridor Search Geoapify/Overpass]
    B --> C[3. Geometry Projection & Fraction]
    C --> D[4. Pre-Selection Per Category]
    D --> E[5. Detour Matrix OSRM Road Network]
    E --> F[6a. Hard Limits Filter]
    F --> G[6b. Multi-Factor Scoring]
    G --> H[6c. Explanation Generation AI / Rule-based]
```

### Formula Skoring (`RecommendationScorer.kt`):
Skor akhir ($0.0 - 1.0$) dihitung dari 4 bobot utama:
$$\text{Total Score} = (w_d \cdot \text{DetourScore}) + (w_p \cdot \text{PositionScore}) + (w_c \cdot \text{CategoryScore}) + (w_m \cdot \text{MetadataScore})$$

---

## 7. Panduan Langkah Demo & Tanya-Jawab

### 🎬 Urutan Peragaan Demo untuk Dosen/Penguji:

1. **Persiapan Backend:**
   - Jalankan `backend/start-backend.bat` atau `node backend/server.mjs`.
   - Buka menu **Settings** di aplikasi Android, pastikan status AI Backend menunjukkan **Online (gemini-2.5-flash)**.

2. **Pengisian Form Perjalanan (Planner Screen):**
   - Masukkan lokasi Asal (contoh: *Surabaya*) dan Tujuan (contoh: *Malang*).
   - Atur batas maksimal detour (misal: *15 Menit / 5 Km*).
   - Pilih preferensi kategori pitstop (misal: *Rest Area, Food & Drink, Minimarket*).
   - Tekan **"Cari Pitstop"**.

3. **Pemeriksaan Peta & Rekomendasi (Route Map Screen & Recommendations):**
   - Tunjukkan garis rute pada peta **OsmDroid**.
   - Tunjukkan pin-pin marker pitstop yang muncul tepat di sepanjang koridor rute.
   - Buka tab **Rekomendasi**, tunjukkan daftar tempat yang telah diurutkan berdasarkan skor tertinggi.

4. **Demo Penjelasan AI vs Rule-Based Fallback:**
   - Buka detail salah satu tempat pitstop ➔ Tunjukkan **Teks Penjelasan AI** yang menjelaskan alasan tempat tersebut cocok dikunjungi.
   - Matikan server backend (atau aktifkan Flight Mode) ➔ Tekan ulang pencarian ➔ Tunjukkan aplikasi tetap berjalan lancar dengan **Rule-Based Fallback Text** tanpa crash.

5. **Demo Fitur Itinerary & Speedometer:**
   - Tambahkan pitstop ke dalam **Itinerary** ➔ Tunjukkan perhitungan ulang urutan kunjungan & etimasi jadwal di `ItineraryScreen`.
   - Tunjukkan fitur **Speedometer GPS** real-time.

---

### 💡 Poin-Poin Penting untuk Dijawab saat Q&A Demo:

- **Q: Mengapa tidak pakai Google Maps SDK & Places API langsung?**
  - *Jawab:* Proyek ini menggunakan stack 100% open-source (**OsmDroid**, **OpenStreetMap**, **OSRM**) untuk menghemat biaya API dan menghindari *lock-in* vendor, serta memungkinkan kustomisasi penuh pada algoritma pencarian koridor.
- **Q: Apakah LLM yang menentukan urutan rekomendasi tempat?**
  - *Jawab:* Tidak. Perangkingan dilakukan secara objektif oleh algoritma `RecommendationScorer.kt` di HP. LLM hanya digunakan sebagai generator bahasa alami (*Natural Language Explanation*) untuk menjelaskan fakta yang sudah dihitung.
- **Q: Bagaimana jika koneksi internet terputus atau API Key AI habis kuota?**
  - *Jawab:* Sistem memiliki mekanisme *graceful degradation* melalui `ExplanationTemplates.kt`. Aplikasi otomatis berganti ke template deterministik tanpa mengganggu alur navigasi pengguna.
