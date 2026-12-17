package io.gridpulse.detection;

import io.gridpulse.ingest.DeviceEvent;
import io.gridpulse.outage.OutageRepository;
import java.time.Clock;
import java.util.Objects;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one event to the stored phone state and re-assesses the affected cell. Everything happens in one
 * transaction, so a crash half way through leaves nothing behind and Kafka redelivers the event.
 */
@Service
public class DetectionService {

    private static final Logger log = LoggerFactory.getLogger(DetectionService.class);

    private final DeviceStateRepository devices;
    private final OutageRepository outages;
    private final OutageAssessor assessor;
    private final Clock clock;

    public DetectionService(
            DeviceStateRepository devices, OutageRepository outages, OutageAssessor assessor, Clock clock) {
        this.devices = devices;
        this.outages = outages;
        this.assessor = assessor;
        this.clock = clock;
    }

    /** Returns false when the event was a duplicate and nothing changed. */
    @Transactional
    public boolean apply(DeviceEvent event) {
        String previousCell = devices.previousCell(event.deviceId());
        boolean moved = previousCell != null && !previousCell.equals(event.cell());
        // Always take cell locks in the same order so two phones moving in opposite directions cannot deadlock.
        Stream.of(event.cell(), moved ? previousCell : null)
                .filter(Objects::nonNull)
                .sorted()
                .forEach(devices::lockCell);
        if (!devices.recordEvent(event)) {
            log.debug("Skipping duplicate event {}", event.eventId());
            return false;
        }
        devices.touch(event);
        switch (event.type()) {
            case POWER_LOST -> devices.applyPowerChange(event, true);
            case POWER_RESTORED -> devices.applyPowerChange(event, false);
            case HEARTBEAT -> {
                // Only updates presence, already done above.
            }
        }
        reassess(event.cell());
        if (moved) {
            reassess(previousCell);
        }
        return true;
    }

    /** Re-assesses a cell with no new event, used by the sweeper so stale losses expire. */
    @Transactional
    public CellAssessment reassessLocked(String cell) {
        devices.lockCell(cell);
        return reassess(cell);
    }

    private CellAssessment reassess(String cell) {
        CellAssessment assessment = assessor.assess(cell, devices.devicesIn(cell), clock.instant());
        outages.apply(assessment, clock.instant());
        return assessment;
    }
}
