# Mobile API guidelines

The GridPulse API is used by phones on mobile data, often on cheap plans and weak signal, and most importantly during a power cut, when the home Wi-Fi is gone. These rules apply to every endpoint the app calls.

## Assume the request will fail

* **Every write is idempotent.** The phone generates the id (`eventId`) when the event happens, not when it sends it. Retrying the same request any number of times has the same effect as sending it once. The server stores ids and ignores repeats ([decision 0004](decisions/0004-idempotent-processing.md)).
* **Queue on the phone, send when possible.** The app never needs a network connection at the moment something happens. Events go into WorkManager with a network constraint and are sent when any connection is available.
* **Tell the phone whether to retry.** `202` means stored, delete it. `400` means the request is wrong and retrying won't help, so drop it and log it. `429` (rate limited) and `503` mean try again later; `429` carries a `Retry-After` header. The app retries with exponential backoff starting at 15 seconds.
* **Accept late and out-of-order data.** Events carry the time they happened (`occurredAt`). The server orders by that time, not by arrival time, and clamps timestamps from phones whose clocks run ahead.

## Keep payloads small

* Batch: the API accepts up to 50 events in one request, so a phone that was offline for hours could send one or two requests, not hundreds. The app doesn't do this yet: today it sends each event in its own request.
* Send only what the server needs. An area code, not coordinates. No device model, no IMEI, no phone number.
* JSON with short, flat objects. No nesting for its own sake.
* Responses that the phone doesn't need (like the map data) are not part of the phone's API.

## Make the contract explicit

* Every endpoint is documented in OpenAPI (`/v3/api-docs`, browsable at `/docs`). The annotations live next to the controller code, so the docs change in the same pull request as the behaviour.
* Versions are in the path (`/v1/...`). Within a version, changes are additive only: new optional fields, new endpoints. A field is never renamed, retyped or removed while any supported app version sends or reads it.
* Errors use the standard problem format (`application/problem+json`, RFC 9457) with a human-readable `detail`.
* Validation happens at the edge: a bad request is rejected before anything reaches Kafka, so bad data never enters the pipeline.

## Respect the user's data and battery

* Background work is batched and scheduled by the system (WorkManager), not by our own timers, so the phone can group it with other apps' work.
* Heartbeats are every 15 minutes, the shortest periodic interval Android allows, and only while monitoring is on.
* Debug builds may use plain HTTP to reach a laptop on the same network. Release builds only talk HTTPS.

## Checklist for a new endpoint

- [ ] What happens if the phone sends it twice? If it never arrives? If it arrives a day late?
- [ ] Which status codes mean "retry" and which mean "give up"?
- [ ] Is every field needed? Could it be smaller?
- [ ] Is it in OpenAPI with examples and error responses?
- [ ] Does an app version from six months ago still work?
