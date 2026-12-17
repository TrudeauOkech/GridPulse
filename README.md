# GridPulse

**Live power outage detection from phones that stop charging at the same time.**

When the power goes out in Nairobi, everyone finds out the same way: the lights go off, the router dies, and someone asks the WhatsApp group whether it's just them. GridPulse answers that question automatically. A small Android app notices when a charging phone loses mains power. A backend combines reports from many phones, and when several phones in the same area lose power within minutes of each other, the area shows up on a live map as an outage. That usually happens long before any official announcement.

| Phone | Backend | Map |
|---|---|---|
| Kotlin, Jetpack Compose, WorkManager | Java 21, Spring Boot 4, Kafka, PostgreSQL | Leaflet, served by the backend |

![Live map of Nairobi with two confirmed outages and one possible outage](docs/screenshots/map-live.jpg)

## How it works

```mermaid
flowchart LR
    A[Android app] -- "POST /v1/events" --> B[Ingest API]
    B -- "keyed by area" --> K[(Kafka: device-events)]
    K --> C[Detector consumers]
    C --> P[(PostgreSQL)]
    S[Sweeper] --> P
    P --> Q[Query API]
    Q --> M[Live map]
```

**On the phone.** A home router has no battery. When mains power fails, the phone stops charging and its Wi-Fi network disappears a few seconds later. When someone just pulls the cable, the Wi-Fi stays up. The app uses that difference:

| What the phone sees | Result |
|---|---|
| Charging stops, Wi-Fi drops within 45 seconds | Power cut, high confidence |
| Charging stops, Wi-Fi stays up | Ignored |
| Charging stops while not on Wi-Fi | Power cut, low confidence |
| Charging starts again after a reported cut | Power restored |

The phone has no Wi-Fi during an outage, so events are queued and sent over mobile data as soon as it's available. Every event carries an id fixed on the phone, so retries never double count.

**On the server.** Events are published to Kafka keyed by area, so every event for an area is processed in order by one consumer, and the detector scales by adding partitions. For each event the detector updates that phone's state and re-assesses the area:

* One high-confidence phone makes an area **suspected**.
* A weighted score of 3 inside a 3-minute burst makes it **confirmed** (high confidence counts 1, low counts 0.5).
* In busy areas (10+ phones), at least 30% of phones must be affected, so one building's tripped breaker doesn't light up a whole neighbourhood.
* Losses older than 12 hours expire, in case a phone dies and never reports power coming back.

The thresholds live in `application.yml` and the detection rules are a plain Java class with no framework code ([`OutageAssessor`](backend/src/main/java/io/gridpulse/detection/OutageAssessor.java)), so they are easy to read and test.

**Privacy.** The app asks for coarse location only, once, while it is open. It converts that to a [geohash](https://en.wikipedia.org/wiki/Geohash) area about 1.2 km by 0.6 km and stores only that. Exact coordinates never leave the phone, no background location permission is needed, and the device id is a random UUID with no link to the phone number or account.

## The map

The map updates every 10 seconds. Each outage shows by colour, symbol and outline, so it can be read without colour:

| Mark | Meaning |
|---|---|
| Red, "!", solid outline | Confirmed outage |
| Amber, "?", dashed outline | Possible outage (not enough phones yet) |
| Grey, dotted outline | Past outage, in the History tab |

The History tab shows the last 6 hours, 24 hours or 7 days. An area that lost power many times looks darker. On a phone the panel is a sheet at the bottom of the screen that opens to show the list.

| History, last 7 days | Phone | Phone, list open |
|---|---|---|
| <img src="docs/screenshots/map-history.jpg" alt="History tab with past outages as dotted grey areas" width="420"> | <img src="docs/screenshots/phone-collapsed.jpg" alt="Map on a phone with the panel collapsed" width="180"> | <img src="docs/screenshots/phone-list.jpg" alt="Map on a phone with the outage list open" width="180"> |

The screenshots use simulated phones from `tools/simulator`.

## Run it locally

You need Docker and JDK 21. Android Studio for the app.

```bash
docker compose up -d --build      # Postgres, Kafka and the backend
open http://localhost:8080        # live map
java tools/simulator/Simulator.java demo
```

The simulator plays a two-minute story across Nairobi with 72 simulated phones. Other commands:

```bash
java tools/simulator/Simulator.java random          # random outages until you stop it
java tools/simulator/Simulator.java join kzf0tv 3   # add 3 phones to an area and cut their power
java tools/simulator/Simulator.java restore kzf0tv  # bring them back
```

To work on the backend from your IDE, start only the infrastructure with `docker compose up -d postgres kafka` and run `./gradlew bootRun` in `backend/`.

API docs are at http://localhost:8080/docs.

### The Android app

Open `android/` in Android Studio and run it on a phone or emulator. The emulator reaches your laptop at `http://10.0.2.2:8080`, which is the default. On a real phone, set the server address in the app to your laptop's address on the same network, or to a deployed server.

To install the app without Android Studio, download the APK from [Releases](https://github.com/TrudeauOkech/GridPulse/releases). See [Get the Android app as an APK](docs/android-apk.md) for the full steps.

## Demo

See [docs/demo.md](docs/demo.md) for a step-by-step presentation script using one real phone plus the simulator.

## Tests

```bash
cd backend && ./gradlew check     # unit tests, integration tests against real Kafka and Postgres, coverage gate
cd android && ./gradlew testDebugUnitTest
```

The integration tests use Testcontainers, so Docker must be running. CI runs both on every push.

## Design decisions

* [0001 Geohash areas instead of PostGIS](docs/decisions/0001-geohash-areas.md)
* [0002 Kafka partitioned by area](docs/decisions/0002-kafka-partitioned-by-area.md)
* [0003 Wi-Fi loss as the second signal](docs/decisions/0003-wifi-loss-as-second-signal.md)
* [0004 Idempotent, order-tolerant event processing](docs/decisions/0004-idempotent-processing.md)
* [0005 Rate limiting the event API](docs/decisions/0005-rate-limiting.md)

## How we work

* [Contributing](CONTRIBUTING.md): branching, pull requests and what reviewers look for
* [Definition of Done](docs/definition-of-done.md)
* [Android release process](docs/release-process.md): tracks, staged rollout, halt criteria, rollback and feature flags
* [QA strategy](docs/qa-strategy.md): what each layer of testing is for, and the device matrix
* [Mobile API guidelines](docs/mobile-api-guidelines.md): offline-first, idempotent, low-bandwidth
* [Runbook](docs/runbook.md) for operations
* [Security](SECURITY.md): secrets, data we hold and OWASP Top 10 notes

## Known limits

* Only phones that are plugged in when the power goes can see it, so detection is strongest at night.
* A router on a UPS or a home with a generator keeps Wi-Fi up, so those phones report nothing.
* Some Android brands close background apps aggressively. The app asks to be excluded from battery optimisation, but users can still refuse.
* Android requires a permanent notification while the app is watching.

## Licence

Apache 2.0. See [LICENSE](LICENSE).
