package io.gridpulse.detection;

import java.time.Instant;

/**
 * The detector's view of one cell at one moment.
 *
 * @param cell            geohash cell
 * @param status          outage status
 * @param startedAt       first loss in the strongest burst, null when status is NONE
 * @param score           weighted count of phones in the strongest burst
 * @param affectedDevices phones in the cell that currently report no power
 * @param activeDevices   phones known to be in the cell recently, including affected ones
 */
public record CellAssessment(
        String cell,
        OutageStatus status,
        Instant startedAt,
        double score,
        int affectedDevices,
        int activeDevices) {

    public static CellAssessment none(String cell, int activeDevices) {
        return new CellAssessment(cell, OutageStatus.NONE, null, 0, 0, activeDevices);
    }

    public boolean isOutage() {
        return status != OutageStatus.NONE;
    }
}
