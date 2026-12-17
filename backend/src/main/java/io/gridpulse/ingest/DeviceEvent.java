package io.gridpulse.ingest;

import io.gridpulse.detection.Confidence;
import java.time.Instant;
import java.util.UUID;

/**
 * An accepted event as it travels through Kafka. Keyed by {@code cell} so every event for a cell lands on the
 * same partition and is processed in order by a single consumer.
 */
public record DeviceEvent(
        UUID eventId,
        String deviceId,
        EventType type,
        String cell,
        Confidence confidence,
        Instant occurredAt,
        Instant receivedAt) {
}
