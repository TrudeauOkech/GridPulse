# 0004 Idempotent, order-tolerant event processing

**Status:** accepted

## Context

Events reach the server late, twice, or out of order:

* WorkManager retries an upload if the response is lost, so the same event can arrive twice.
* Kafka delivers at least once, so a consumer can see an event again after a crash or rebalance.
* A phone that was offline for hours flushes its queue in one go, so a restore from yesterday can arrive after a loss from today.

## Decision

* Every event has an id generated on the phone when the event happens. `device_events.event_id` is the primary key, and the consumer inserts with `on conflict do nothing`. If nothing was inserted, the event is a duplicate and processing stops.
* Each phone's state keeps `last_power_event_at`. A loss or restore only applies if it is newer than the last one applied.
* Recording the event, updating the phone's state and updating the outage all happen in one transaction. A failure rolls everything back and Kafka redelivers.
* Malformed messages are logged, counted and skipped, so one bad message cannot block a partition.

## Consequences

* Processing the same event any number of times gives the same result.
* A late restore cannot clear a newer outage.
* The raw event log would grow forever, so `EventRetentionJob` deletes events received more than 30 days ago (`gridpulse.retention.events`). An event retried after it was pruned is processed again, which is harmless because the `last_power_event_at` check makes it a no-op. Keep the retention well above Kafka's topic retention and how long phones queue events offline.
