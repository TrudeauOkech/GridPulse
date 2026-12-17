package io.gridpulse.outage;

import io.gridpulse.detection.OutageStatus;
import java.time.Instant;

/**
 * An outage as shown on the map and returned by the API.
 *
 * @param peakAffected highest number of phones without power at any point during the outage
 */
public record OutageView(
        long id,
        String cell,
        OutageStatus status,
        Instant startedAt,
        Instant confirmedAt,
        Instant endedAt,
        int affectedDevices,
        int activeDevices,
        int peakAffected,
        double score,
        Area area) {

    /** Bounding box and centre of the cell, so clients do not need geohash code to draw it. */
    public record Area(double south, double west, double north, double east, double latitude, double longitude) {
    }
}
