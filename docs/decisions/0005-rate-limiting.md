# 0005 Rate limiting the event API

**Status:** accepted

## Context

`POST /v1/events` has no authentication. One broken phone or one script could send events fast enough to fill Kafka and slow the detector for everyone.

A simple per-IP limit is risky here. Mobile carriers in Kenya put many phones behind one shared public address (CGNAT). During a real outage, many of those phones report at the same moment. A tight per-IP limit would delay the reports we need most.

## Decision

* Two token buckets per request, both kept in memory:

  | Limit | Counts | Default |
  |---|---|---|
  | Per device id | events | burst of 60, refills 10 a minute |
  | Per client IP | requests | burst of 300, refills 300 a minute |

* The device limit catches a single misbehaving phone. A healthy phone sends a check-in every 15 minutes and a few power events.
* The IP limit is loose. It only stops floods that make up new device ids for each request.
* Over a limit, the API returns `429` with `Retry-After` and stores nothing. A rejected request uses up no tokens.
* The app treats `429` like `503`: it keeps the event and retries with backoff. Nothing is lost, only delayed.
* The device limit must be at least 50, the largest batch. Otherwise a full batch could never be accepted.

## Consequences

* A flood from one client is capped without slowing a real outage.
* Each backend instance has its own limits. With N instances, a client can send up to N times the limit. A shared store such as Redis would fix this, but is not worth it at the current scale.
* Behind a reverse proxy the client IP must come from `X-Forwarded-For` (see the [runbook](../runbook.md)).
* It does not stop someone faking an outage with many device ids from many addresses. That needs install tokens (see [SECURITY.md](../../SECURITY.md)).
