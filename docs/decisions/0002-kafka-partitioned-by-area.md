# 0002 Kafka partitioned by area

**Status:** accepted

## Context

A real outage produces a burst: hundreds of phones in a few areas report within seconds of each other, often after sitting in an offline queue. The ingest API has to stay fast during that burst, and the detector has to process each area's events without races.

## Decision

* The ingest API validates the batch, publishes each event to the `gridpulse.device-events` topic with the area as the key, and waits for the broker to acknowledge (`acks=all`, idempotent producer) before returning `202`.
* If Kafka does not acknowledge within 5 seconds the API returns `503`. The phone keeps the event queued and retries with backoff, so nothing is lost.
* Detector consumers process one event at a time in a single database transaction.

## Consequences

* All events for an area land on the same partition, so one consumer thread owns an area at any moment and events for that area are applied in order.
* The detector scales horizontally by adding partitions and instances.
* The sweeper also touches areas, outside Kafka. It and the consumers take a Postgres advisory lock per area (`pg_advisory_xact_lock`) for the duration of the transaction. Locks are always taken in sorted order, so a phone moving between two areas cannot deadlock with another phone moving the other way.
* Ingest is decoupled from detection. A slow database delays the map, not the phones.
