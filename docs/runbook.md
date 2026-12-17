# Runbook

## Health

| Check | Where |
|---|---|
| Liveness | `GET /actuator/health/liveness` |
| Readiness (database reachable) | `GET /actuator/health/readiness` |
| Events accepted | metric `gridpulse.events.published` |
| Events processed | metric `gridpulse.events.processed` |
| Duplicates dropped | metric `gridpulse.events.duplicates` |
| Malformed messages skipped | metric `gridpulse.events.malformed` |

Metrics are at `/actuator/metrics/<name>`.

## Configuration

| Variable | Default |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/gridpulse` |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `gridpulse` / `gridpulse` |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` |

Old rows in `device_events` are pruned every hour. Events received more than 30 days ago are deleted, 5000 rows per transaction. Change this with `GRIDPULSE_RETENTION_EVENTS` (for example `90d`) and `GRIDPULSE_RETENTION_BATCH_SIZE`. Keep it longer than Kafka's topic retention, so a replay only meets events that are still stored.

Detection thresholds are under `gridpulse.detection` in `application.yml` and can be overridden with environment variables, for example `GRIDPULSE_DETECTION_CONFIRM_SCORE=4`.

## Common problems

**Phones get 503 from `/v1/events`.** Kafka is down or slow to acknowledge. Phones keep events queued and retry, so no data is lost, but the map will lag. Check the broker, then watch `gridpulse.events.published` recover.

**Map is behind but ingest is fine.** The detector is lagging. Check consumer lag:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --describe --group gridpulse-detector
```

If the database is slow, consumers retry with exponential backoff (up to 2 minutes per event) before logging and moving on.

**An outage stays on the map after power is back.** Phones that died during the outage never send a restore. The sweeper re-checks open outages every minute and losses expire after 12 hours (`gridpulse.detection.loss-ttl`). To close one by hand:

```sql
update outages set ended_at = now(), affected_devices = 0, updated_at = now()
 where cell = '<cell>' and ended_at is null;
```

**Too many false outages in one area.** Raise `confirm-score` or `min-affected-share`, or look at `device_events` for that cell to see whether one phone is flapping.

**`device_events` keeps growing.** Check the logs for `Pruned … events`. If no pruning is logged, nothing is older than the retention yet. If the table is big after a long outage of the job, pruning catches up in batches on the next run.

## Replaying events

Detection is idempotent, so the topic can be replayed safely. Stop the backend, reset the consumer group, then start it again:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --group gridpulse-detector \
  --topic gridpulse.device-events --reset-offsets --to-earliest --execute
```

Events already in `device_events` are skipped. To rebuild state from scratch, truncate `device_events`, `device_state` and `outages` first.
