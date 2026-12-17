package io.gridpulse.detection;

import java.time.Duration;
import java.util.Objects;

/**
 * Tunable thresholds for deciding whether a cell is in an outage.
 *
 * @param suspectScore      score at which a cell is marked suspected (one high-confidence phone by default)
 * @param confirmScore      score at which a cell is marked confirmed
 * @param burstWindow       losses must fall inside this window to count towards the same burst
 * @param lossTtl           a loss report older than this is ignored, in case the restore event never arrives
 * @param activeWindow      a phone counts as present in a cell if it reported within this window
 * @param minAffectedShare  in busy cells, the share of active phones that must be affected to confirm
 * @param busyCellThreshold a cell with at least this many active phones is treated as busy
 */
public record DetectionPolicy(
        double suspectScore,
        double confirmScore,
        Duration burstWindow,
        Duration lossTtl,
        Duration activeWindow,
        double minAffectedShare,
        int busyCellThreshold) {

    public DetectionPolicy {
        Objects.requireNonNull(burstWindow, "burstWindow");
        Objects.requireNonNull(lossTtl, "lossTtl");
        Objects.requireNonNull(activeWindow, "activeWindow");
        if (suspectScore <= 0 || confirmScore < suspectScore) {
            throw new IllegalArgumentException("Need 0 < suspectScore <= confirmScore");
        }
        if (minAffectedShare < 0 || minAffectedShare > 1) {
            throw new IllegalArgumentException("minAffectedShare must be between 0 and 1");
        }
    }

    public static DetectionPolicy defaults() {
        return new DetectionPolicy(
                1.0,
                3.0,
                Duration.ofMinutes(3),
                Duration.ofHours(12),
                Duration.ofMinutes(45),
                0.3,
                10);
    }
}
