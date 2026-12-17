# QA strategy

Quality is built into each change, not checked at the end. This page says what each kind of test is for, so we don't test the same thing three times and miss the thing that matters.

## What can go wrong, and where we catch it

| Risk | Example | Caught by |
|---|---|---|
| Wrong outage decision | Three unplugs spread over an evening counted as an outage | Unit tests on `OutageAssessor` |
| Wrong phone-side decision | Unplug with Wi-Fi still up reported as a power cut | Unit tests on `OutageDetector` |
| Duplicate or out-of-order events corrupting state | A late restore clears a newer outage | Integration tests against real Kafka and Postgres |
| API contract broken for old app versions | A field renamed in the request | Controller tests and the OpenAPI diff in review |
| App killed in the background | Tecno battery saver stops the service overnight | Manual soak test on real devices |
| Events lost while offline | Upload fails during the outage and is never retried | Manual power cut test, server-side duplicate metric. A metric for missing heartbeats is planned, not built. |
| Map shows stale outages | Phones die and never send a restore | Sweeper integration test |
| One client floods the API | A phone stuck in a loop, or fake device ids from one address | Unit tests on `IngestRateLimiter`, controller test for the 429 response |

## The layers

**Unit tests (fast, run on every push).** All decision logic lives in plain classes with an injected clock: `OutageAssessor` and `Geohash` on the backend, `OutageDetector` and `Geohash` on the phone. Every rule in the decision records has a test, and every bug we fix gets a test that would have caught it.

**Integration tests (backend, run on every push).** Spring Boot with Testcontainers: real Kafka, real Postgres, the real HTTP API. These cover idempotency, ordering, the sweeper and the query API. They don't mock the database, because most of the interesting behaviour is in the SQL.

**Contract checks (in review).** The OpenAPI document at `/v3/api-docs` is the contract with the app. Any pull request that changes a request or response shape must say whether old app versions still work. New fields are optional; fields are never renamed or removed while a supported app version uses them.

**Device testing (before each release).** Emulators can't fake a router losing power, so the release checklist includes real hardware:

| Device | Why |
|---|---|
| Samsung Galaxy A series | Most common financed phone in Kenya |
| Tecno or Infinix (HiOS / XOS) | Most aggressive at killing background apps |
| Xiaomi (HyperOS) | Its own autostart and battery restrictions |
| Pixel or emulator on the latest Android | New platform restrictions land here first |
| Android 8 device or emulator | Oldest supported version |

**Manual power cut test.** Phone on charge and on a router's Wi-Fi, router and charger on the same extension lead. Switch the lead off. Expected: a high-confidence loss reaches the server within about a minute over mobile data. Switch it back on: a restore arrives. Then repeat with the phone's mobile data off during the cut, and check the events arrive once data is back, exactly once each.

**Soak test.** Monitoring on, phone left overnight on a battery-saver setting. In the morning the app is still running and heartbeats arrived every 15 minutes.

## What we don't test

* Google Play Services location accuracy. We only need the area, and the area is fixed when the app is open.
* Leaflet and the map tiles. The map page is tested by looking at it with simulated data from `tools/simulator`.

## Coverage

CI fails the backend build if line coverage drops below 75% (configured in `backend/build.gradle.kts`). Coverage is a floor, not a goal: a test that executes a line without asserting what it does doesn't count in review.

## Bugs

Every bug report gets a failing test before the fix. If it can't be reproduced in a test (device-specific behaviour, for example) the fix includes a note in the device testing table above so it gets checked every release.
