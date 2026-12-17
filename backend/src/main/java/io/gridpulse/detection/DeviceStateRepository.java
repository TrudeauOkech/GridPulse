package io.gridpulse.detection;

import io.gridpulse.ingest.DeviceEvent;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Raw event log plus the latest known state of every phone. The event log is append-only and doubles as the
 * deduplication guard: an event id is processed at most once.
 */
@Repository
public class DeviceStateRepository {

    private final JdbcClient jdbc;

    public DeviceStateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns false if the event was already recorded, which happens when a phone retries a request. */
    public boolean recordEvent(DeviceEvent event) {
        int inserted = jdbc.sql("""
                        insert into device_events (event_id, device_id, type, cell, confidence, occurred_at, received_at)
                        values (:eventId, :deviceId, :type, :cell, :confidence, :occurredAt, :receivedAt)
                        on conflict (event_id) do nothing
                        """)
                .param("eventId", event.eventId())
                .param("deviceId", event.deviceId())
                .param("type", event.type().name())
                .param("cell", event.cell())
                .param("confidence", event.confidence() == null ? null : event.confidence().name())
                .param("occurredAt", ts(event.occurredAt()))
                .param("receivedAt", ts(event.receivedAt()))
                .update();
        return inserted == 1;
    }

    /**
     * Returns the cell the phone was in before this event, or null if it is new. Phones can move, and the old
     * cell needs re-assessing when they do.
     */
    public String previousCell(String deviceId) {
        return jdbc.sql("select cell from device_state where device_id = :deviceId")
                .param("deviceId", deviceId)
                .query(String.class)
                .optional()
                .orElse(null);
    }

    public void touch(DeviceEvent event) {
        jdbc.sql("""
                        insert into device_state (device_id, cell, last_seen_at)
                        values (:deviceId, :cell, :seenAt)
                        on conflict (device_id) do update
                           set cell = excluded.cell,
                               last_seen_at = greatest(device_state.last_seen_at, excluded.last_seen_at)
                        """)
                .param("deviceId", event.deviceId())
                .param("cell", event.cell())
                .param("seenAt", ts(event.occurredAt()))
                .update();
    }

    /**
     * Applies a loss or restore. Events can arrive out of order after sitting in a phone's offline queue, so an
     * older power event never overwrites a newer one.
     */
    public void applyPowerChange(DeviceEvent event, boolean lost) {
        jdbc.sql("""
                        update device_state
                           set lost_at = :lostAt,
                               lost_confidence = :confidence,
                               last_power_event_at = :occurredAt
                         where device_id = :deviceId
                           and (last_power_event_at is null or last_power_event_at < :occurredAt)
                        """)
                .param("lostAt", lost ? ts(event.occurredAt()) : null)
                .param("confidence", lost ? event.confidence().name() : null)
                .param("occurredAt", ts(event.occurredAt()))
                .param("deviceId", event.deviceId())
                .update();
    }

    public List<DeviceSnapshot> devicesIn(String cell) {
        return jdbc.sql("""
                        select device_id, last_seen_at, lost_at, lost_confidence
                          from device_state
                         where cell = :cell
                        """)
                .param("cell", cell)
                .query((rs, rowNum) -> {
                    Timestamp lostAt = rs.getTimestamp("lost_at");
                    String confidence = rs.getString("lost_confidence");
                    return new DeviceSnapshot(
                            rs.getString("device_id"),
                            rs.getTimestamp("last_seen_at").toInstant(),
                            lostAt == null ? null : lostAt.toInstant(),
                            confidence == null ? null : Confidence.valueOf(confidence));
                })
                .list();
    }

    /**
     * Deletes up to {@code limit} events received before {@code cutoff} and returns how many went. Deleting in
     * small batches keeps each transaction short, so pruning never holds up event processing.
     */
    public int deleteEventsReceivedBefore(Instant cutoff, int limit) {
        return jdbc.sql("""
                        delete from device_events
                         where event_id in (
                               select event_id from device_events
                                where received_at < :cutoff
                                limit :limit)
                        """)
                .param("cutoff", ts(cutoff))
                .param("limit", limit)
                .update();
    }

    /** Serialises work on one cell across consumers and the sweeper, for the rest of the transaction. */
    public void lockCell(String cell) {
        jdbc.sql("select pg_advisory_xact_lock(hashtext(:cell))")
                .param("cell", cell)
                .query((rs, rowNum) -> 1)
                .list();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
