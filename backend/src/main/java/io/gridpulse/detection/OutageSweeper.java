package io.gridpulse.detection;

import io.gridpulse.outage.OutageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Re-checks open outages on a timer. Without this, an outage whose phones never report power coming back
 * (battery died, app killed) would stay on the map forever. Re-assessing lets old losses expire.
 */
@Component
public class OutageSweeper {

    private static final Logger log = LoggerFactory.getLogger(OutageSweeper.class);

    private final OutageRepository outages;
    private final DetectionService detection;

    public OutageSweeper(OutageRepository outages, DetectionService detection) {
        this.outages = outages;
        this.detection = detection;
    }

    @Scheduled(fixedDelayString = "${gridpulse.detection.sweep-interval-ms:60000}", initialDelayString = "${gridpulse.detection.sweep-interval-ms:60000}")
    public void sweep() {
        for (String cell : outages.cellsWithOpenOutage()) {
            try {
                detection.reassessLocked(cell);
            } catch (RuntimeException e) {
                log.warn("Sweep failed for cell {}", cell, e);
            }
        }
    }
}
