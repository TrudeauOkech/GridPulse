package io.gridpulse.ingest;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limits how fast events can be reported, so one broken or hostile client cannot flood Kafka and the detector.
 *
 * <p>Two limits apply:
 * <ul>
 *   <li><b>Per phone</b>, counted in events. A healthy phone sends a check-in every 15 minutes plus the odd power
 *       event, so only a misbehaving phone gets near it.</li>
 *   <li><b>Per client IP</b>, counted in requests. Device ids are chosen by the client, so this is what stops a
 *       flood that rotates them. It is deliberately generous: mobile carriers put many phones behind one shared
 *       address, and a real outage makes all of them report at once.</li>
 * </ul>
 *
 * <p>State is kept in memory, so with several backend instances each one enforces the limits separately.
 */
@Component
public class IngestRateLimiter {

    private final Clock clock;
    private final boolean enabled;
    private final int deviceCapacity;
    private final int deviceRefillPerMinute;
    private final int ipCapacity;
    private final int ipRefillPerMinute;
    private final Map<String, TokenBucket> deviceBuckets = new ConcurrentHashMap<>();
    private final Map<String, TokenBucket> ipBuckets = new ConcurrentHashMap<>();
    private final MeterRegistry meterRegistry;

    public IngestRateLimiter(
            Clock clock,
            MeterRegistry meterRegistry,
            @Value("${gridpulse.rate-limit.enabled:true}") boolean enabled,
            @Value("${gridpulse.rate-limit.device.capacity:60}") int deviceCapacity,
            @Value("${gridpulse.rate-limit.device.refill-per-minute:10}") int deviceRefillPerMinute,
            @Value("${gridpulse.rate-limit.ip.capacity:300}") int ipCapacity,
            @Value("${gridpulse.rate-limit.ip.refill-per-minute:300}") int ipRefillPerMinute) {
        if (deviceCapacity < EventBatchRequest.MAX_EVENTS) {
            // Otherwise a full batch from one phone could never be accepted, and the phone would retry forever.
            throw new IllegalArgumentException(
                    "gridpulse.rate-limit.device.capacity must be at least " + EventBatchRequest.MAX_EVENTS);
        }
        if (deviceRefillPerMinute <= 0 || ipCapacity <= 0 || ipRefillPerMinute <= 0) {
            throw new IllegalArgumentException("gridpulse.rate-limit values must be positive");
        }
        this.clock = clock;
        this.meterRegistry = meterRegistry;
        this.enabled = enabled;
        this.deviceCapacity = deviceCapacity;
        this.deviceRefillPerMinute = deviceRefillPerMinute;
        this.ipCapacity = ipCapacity;
        this.ipRefillPerMinute = ipRefillPerMinute;
    }

    /**
     * Charges one request from {@code clientIp} carrying {@code deviceIds} (one entry per event). Either every
     * limit has room and all are charged, or nothing is charged and {@link RateLimitedException} is thrown.
     */
    public void acquire(String clientIp, List<String> deviceIds) {
        if (!enabled) {
            return;
        }
        long now = nanos(clock.instant());
        TokenBucket ipBucket = ipBuckets.computeIfAbsent(clientIp, ip -> new TokenBucket(ipCapacity, ipRefillPerMinute, now));
        if (!ipBucket.tryTake(1, now)) {
            throw rejected("ip", ipBucket.timeUntil(1, now));
        }

        Map<String, Long> eventsPerDevice = deviceIds.stream()
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        List<Map.Entry<TokenBucket, Integer>> charged = new ArrayList<>();
        for (Map.Entry<String, Long> entry : eventsPerDevice.entrySet()) {
            int cost = entry.getValue().intValue();
            TokenBucket bucket = deviceBuckets.computeIfAbsent(
                    entry.getKey(), id -> new TokenBucket(deviceCapacity, deviceRefillPerMinute, now));
            if (!bucket.tryTake(cost, now)) {
                ipBucket.giveBack(1);
                charged.forEach(c -> c.getKey().giveBack(c.getValue()));
                throw rejected("device", bucket.timeUntil(cost, now));
            }
            charged.add(Map.entry(bucket, cost));
        }
    }

    /** Forgets clients whose buckets have refilled, so memory stays bounded by recent traffic. */
    @Scheduled(fixedDelay = 60_000)
    public void evictIdle() {
        long now = nanos(clock.instant());
        deviceBuckets.values().removeIf(bucket -> bucket.isFull(now));
        ipBuckets.values().removeIf(bucket -> bucket.isFull(now));
    }

    int trackedClients() {
        return deviceBuckets.size() + ipBuckets.size();
    }

    private RateLimitedException rejected(String scope, Duration wait) {
        meterRegistry.counter("gridpulse.events.rate_limited", "scope", scope).increment();
        long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
        return new RateLimitedException(scope, seconds);
    }

    private static long nanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }
}
