package io.gridpulse.detection;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Decides whether a cell is in an outage from the phones known to be in it.
 *
 * <p>The key signal is correlation in time. One phone losing power says little, because people unplug
 * chargers all the time. Several phones in the same cell losing power within a few minutes of each other
 * is very unlikely to be coincidence. The assessor finds the strongest burst of losses inside
 * {@link DetectionPolicy#burstWindow()} and scores it by confidence.
 *
 * <p>This class has no framework dependencies and no side effects, so it is easy to test and to reuse.
 */
public final class OutageAssessor {

    private final DetectionPolicy policy;

    public OutageAssessor(DetectionPolicy policy) {
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public CellAssessment assess(String cell, List<DeviceSnapshot> devices, Instant now) {
        Instant lossCutoff = now.minus(policy.lossTtl());
        Instant activeCutoff = now.minus(policy.activeWindow());

        List<DeviceSnapshot> lost = new ArrayList<>();
        int active = 0;
        for (DeviceSnapshot device : devices) {
            boolean currentlyLost = device.lostAt() != null && !device.lostAt().isBefore(lossCutoff);
            if (currentlyLost) {
                lost.add(device);
            }
            if (currentlyLost || !device.lastSeenAt().isBefore(activeCutoff)) {
                active++;
            }
        }
        if (lost.isEmpty()) {
            return CellAssessment.none(cell, active);
        }

        lost.sort(Comparator.comparing(DeviceSnapshot::lostAt));
        Burst burst = strongestBurst(lost);

        OutageStatus status = OutageStatus.NONE;
        if (burst.score >= policy.confirmScore() && hasEnoughShare(lost.size(), active)) {
            status = OutageStatus.CONFIRMED;
        } else if (burst.score >= policy.suspectScore()) {
            status = OutageStatus.SUSPECTED;
        }
        if (status == OutageStatus.NONE) {
            return CellAssessment.none(cell, active);
        }
        return new CellAssessment(cell, status, burst.startedAt, burst.score, lost.size(), active);
    }

    private boolean hasEnoughShare(int affected, int active) {
        if (active < policy.busyCellThreshold()) {
            return true;
        }
        return (double) affected / active >= policy.minAffectedShare();
    }

    /** Sliding window over losses sorted by time. Returns the window with the highest weighted score. */
    private Burst strongestBurst(List<DeviceSnapshot> sortedLosses) {
        double bestScore = 0;
        Instant bestStart = null;
        double windowScore = 0;
        int start = 0;
        for (int end = 0; end < sortedLosses.size(); end++) {
            DeviceSnapshot latest = sortedLosses.get(end);
            windowScore += latest.confidence().weight();
            Instant windowStart = latest.lostAt().minus(policy.burstWindow());
            while (sortedLosses.get(start).lostAt().isBefore(windowStart)) {
                windowScore -= sortedLosses.get(start).confidence().weight();
                start++;
            }
            if (windowScore > bestScore) {
                bestScore = windowScore;
                bestStart = sortedLosses.get(start).lostAt();
            }
        }
        return new Burst(bestScore, bestStart);
    }

    private record Burst(double score, Instant startedAt) {
    }
}
