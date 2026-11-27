# Trip Navigator

An Android app that turns the trip plan you already wrote (in a `.txt`, `.md` or Word `.docx`
file) into a day-by-day navigation plan. Each day lists its stops in order, with links that
open Google Maps, typical driving times between stops, photos and a few fun facts. Everything
is saved on the phone, so the trip works offline and without location access.

## What it does

- **Reads your plan.** It recognises trip names, flights, hotels, days, timed and untimed
  places, and notes. Parsing is rule-based and runs offline. Any line the app had to guess is
  shown with a hint, and nothing is dropped: lines it doesn't understand are kept as notes.
- **Builds each day.** A day starts at the hotel you woke up in, or the airport you landed at.
  Stops follow your times and order, and the day ends at that night's hotel. A travel day is
  added for any flight that falls outside your plan.
- **Fetches details once, then works offline.** It gets:
  - map locations and typical drive times from Google Maps Platform (with your own API key)
  - photos and fun facts from Wikipedia and Wikimedia Commons (free)

  Results are cached and shared between trips, so opening or editing a trip doesn't cost
  another API call.
- **Navigates.** Navigate, Map, Directions and "whole day in Maps" buttons open plain Google
  Maps links. These links are free and need no API key.
- **Warns about tight gaps.** If the drive between two stops is longer than the time between
  them, the leg is flagged.

| Trip | Day | Place | Import review |
|---|---|---|---|
| ![Trip](docs/screenshots/2-trip.png) | ![Day](docs/screenshots/3-day1.png) | ![Place](docs/screenshots/5-place.png) | ![Review](docs/screenshots/6-review.png) |

These screenshots come from the Robolectric screenshot test, so the photos are generated placeholders.

## Writing a plan

Use the templates in [`docs/templates`](docs/templates). In the app, tap **Get a template** to
save them, share them or edit them in place. They come in three formats:

| File | Use it for |
|---|---|
| `trip-template.md` / `.docx` / `.txt` | A filled-in 7-day example |
| `trip-template-blank.md` / `.docx` / `.txt` | The same layout with placeholders |

```markdown
# Portugal Winter Trip

## Flights
- Flight: TP 204 · JFK → LIS · 2026-12-04 18:30 → 2026-12-05 06:40

## Hotels
- Hotel: Memmo Alfama · Travessa das Merceeiras 27, Lisbon · check-in 2026-12-05 · check-out 2026-12-09

## Day 1 – 2026-12-05 – Lisbon
- 09:00 Belém Tower
- 10:30–12:00 Jerónimos Monastery
- 13:00 Lunch @ Pastéis de Belém
- Quinta da Regaleira
- Note: buy a Lisboa Card at the airport
```

The rules:

- **Days:** `## Day N – YYYY-MM-DD – City` starts a day.
- **Times:** a time at the start of a line (`09:00`, `10:30–12:00`, `9am`, `14h`) schedules it.
  Lines without a time are visited in the order you list them.
- **`Activity @ Place`:** the part after `@` is what gets looked up on the map.
- **`(City)` at the end:** picks the right town when a name exists in several places.
- **`Note:` lines:** kept as notes and not put on the map.
- **Comments:** lines starting with `>` or `//` are ignored.

Free-form plans also work, with dates like `Dec 12`, `12/05/2026` or `Friday, December 12th`.
The review screen shows what the app understood before you save, and you can edit the text
there.

The `.txt` and `.docx` templates are generated from the Markdown files by
`./gradlew :parser:generateTemplates`. A test fails if they go stale.

## Google Maps Platform setup (pay as you go)

1. In [Google Cloud Console](https://console.cloud.google.com/), create a project and attach a
   billing account.
2. Enable **Places API (New)** and **Routes API**.
3. Create an API key and restrict it:
   - **Application restriction:** Android apps. Use package `com.tripnavigator.app` and your
     signing certificate's SHA-1. Settings → "How do I get a key?" shows both for the build
     you're running.
   - **API restriction:** Places API (New) and Routes API.
4. Optionally, set a small budget with email alerts (Billing → Budgets & alerts) and per-day
   quota caps on each API.
5. Paste the key in the app under **Settings**. For your own debug builds you can instead add
   `MAPS_API_KEY=...` to `local.properties`.

### Will it stay in the free tier?

Since March 2025, Google gives free calls per SKU each month: 10,000 for Essentials, 5,000
for Pro and 1,000 for Enterprise. The app makes two kinds of call:

| Call | SKU | Free per month | When |
|---|---|---|---|
| Place lookup | Text Search (Pro) | 5,000 | Once per distinct place |
| Drive time | Compute Routes (Essentials) | 10,000 | Once per distinct leg |

A 7-day trip with about 40 stops costs about 80 calls the first time and nothing afterwards.
The app counts calls per month on the device (Settings → Usage). It also stops calling Google
at a limit you choose, which defaults to 4,000 per API per month.

### What is stored, and why photos come from Wikipedia

Google's terms allow keeping **place IDs** indefinitely, but other Places and Routes content
only for limited periods: coordinates for up to 30 days. The app therefore stores place IDs,
coordinates and drive times, and refreshes them when you tap Refresh on data older than 30
days. Photos and facts come from Wikipedia and Wikimedia Commons, which are openly licensed and
can be kept on the device with attribution. Attribution is shown under each photo.

Without an API key, the app still finds most places, photos and facts through Wikipedia, but
it can't show drive times.

## Building and testing

You need JDK 17+ and the Android SDK (platform 37). The project uses Gradle 9.9, AGP 9.5
(with its built-in Kotlin support), Kotlin 2.3, Jetpack Compose, Room, WorkManager, OkHttp,
kotlinx.serialization and Coil.

```bash
./gradlew :parser:test
```

```bash
./gradlew :app:testDebugUnitTest
```

```bash
./gradlew :app:assembleDebug
```

What the commands do:

- **`:parser:test`:** parser tests on plain JVM. They include checks that every template
  format parses fully, plus `.docx` files made by pandoc and LibreOffice.
- **`:app:testDebugUnitTest`:** Robolectric tests for the repository, enrichment (against a
  fake Google and Wikipedia server, including the monthly limit and a refused key), and
  screenshots of every screen, written to `app/build/screenshots`.
- **`:app:assembleDebug`:** builds the APK to `app/build/outputs/apk/debug/app-debug.apk`.

Add `-PliveTests` to the app tests to also check the real Wikipedia API. The screenshots then
use real photos and facts.

## Project layout

```
parser/   Pure Kotlin (JVM) — no Android dependencies
  extract/      PlanExtractor (txt/md/docx → text), DocxExtractor (SAX), DocxWriter
  TripParser    rule-based parser → ParsedTrip (+ issues with hints)
  Itinerary     ItineraryBuilder → per-day stops; Legs.drivingPairs
  template/     md → txt/docx template generator
app/      Android app
  data/db       Room: trips, days, stops, places (shared cache), photos, legs, api_usage
  data/net      PlacesClient, RoutesClient, WikiClient (OkHttp + kotlinx.serialization)
  data/enrich   Enricher (lookup pipeline), EnrichTripWorker (WorkManager), FunFacts, PhotoStore
  data/         TripRepository, ApiBudget, MapsLinks
  ui/           Compose screens: trips, review, trip, day, place, settings, template
docs/templates  The user-facing plan templates (bundled into the app as assets)
```

## Roadmap

- **Phase 2: live travel times.** This needs optional location permission. On active trip
  days it refreshes the drive time from your current position to the next stop (traffic-aware)
  and shows a "leave by HH:MM" notification. Without location access, the stored typical times
  are used. `Enricher` and the leg cache are keyed so that a live origin can be added.
- In-app editing of single stops, without re-editing the plan text.
- An offline map view of each day.
