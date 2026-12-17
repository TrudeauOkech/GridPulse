package io.gridpulse.detection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Prunes the raw event log, which would otherwise grow with every heartbeat forever.
 *
 * <p>The log is also the deduplication guard, so an event retried after it has been pruned is processed again.
 * That is harmless: power changes only apply when newer than the phone's last one, so a replayed old event
 * changes nothing. Keep the retention well above how long phones queue events offline and how long Kafka keeps
 * the topic, so a replay rarely reaches past it.
 */
@Component
public class EventRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(EventRetentionJob.class);

    private final DeviceStateRepository devices;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;

    public EventRetentionJob(
            DeviceStateRepository devices,
            Clock clock,
            @Value("${gridpulse.retention.events:30d}") Duration retention,
            @Value("${gridpulse.retention.batch-size:5000}") int batchSize) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("gridpulse.retention.events must be positive");
        }
        if (batchSize <= 0) {
            throw new IllegalArgumentException("gridpulse.retention.batch-size must be positive");
        }
        this.devices = devices;
        this.clock = clock;
        this.retention = retention;
        this.batchSize = batchSize;
    }

    /** Returns the number of events deleted. */
    @Scheduled(
            fixedDelayString = "${gridpulse.retention.interval-ms:3600000}",
            initialDelayString = "${gridpulse.retention.interval-ms:3600000}")
    public int prune() {
        Instant cutoff = clock.instant().minus(retention);
        int total = 0;
        int deleted;
        do {
            deleted = devices.deleteEventsReceivedBefore(cutoff, batchSize);
            total += deleted;
        } while (deleted == batchSize);
        if (total > 0) {
            log.info("Pruned {} events received before {}", total, cutoff);
        }
        return total;
    }
}
