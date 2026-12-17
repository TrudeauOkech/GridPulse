package io.gridpulse.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class IngestRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-17T20:00:00Z"));
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    /** 60 events per phone, refilling at 10 a minute; 5 requests per IP, refilling at 5 a minute. */
    private IngestRateLimiter limiter(boolean enabled) {
        return new IngestRateLimiter(clock, meters, enabled, 60, 10, 5, 5);
    }

    @Test
    void rejectsAPhoneOverItsLimitAndSaysWhenToRetry() {
        IngestRateLimiter limiter = limiter(true);
        limiter.acquire("10.0.0.1", events("phone-1", 50));
        limiter.acquire("10.0.0.1", events("phone-1", 10));

        assertThatThrownBy(() -> limiter.acquire("10.0.0.1", events("phone-1", 1)))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.scope()).isEqualTo("device");
                    // One token refills every 6 seconds.
                    assertThat(e.retryAfterSeconds()).isEqualTo(6);
                });
        assertThat(meters.counter("gridpulse.events.rate_limited", "scope", "device").count()).isEqualTo(1);

        // Other phones are unaffected.
        assertThatCode(() -> limiter.acquire("10.0.0.1", events("phone-2", 1))).doesNotThrowAnyException();
    }

    @Test
    void refillsOverTime() {
        IngestRateLimiter limiter = limiter(true);
        limiter.acquire("10.0.0.1", events("phone-1", 50));
        limiter.acquire("10.0.0.2", events("phone-1", 10));

        clock.advance(Duration.ofSeconds(6));

        assertThatCode(() -> limiter.acquire("10.0.0.3", events("phone-1", 1))).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnAddressOverItsRequestLimitWhateverDeviceIdsItUses() {
        IngestRateLimiter limiter = limiter(true);
        for (int i = 0; i < 5; i++) {
            limiter.acquire("10.0.0.1", events("phone-" + i, 1));
        }

        assertThatThrownBy(() -> limiter.acquire("10.0.0.1", events("phone-new", 1)))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.scope()).isEqualTo("ip");
                    assertThat(e.retryAfterSeconds()).isEqualTo(12);
                });
        assertThatCode(() -> limiter.acquire("10.0.0.2", events("phone-new", 1))).doesNotThrowAnyException();
    }

    @Test
    void aRejectedBatchChargesNothing() {
        IngestRateLimiter limiter = limiter(true);
        limiter.acquire("10.0.0.1", events("busy-phone", 60));

        // phone-ok is checked before or after busy-phone; either way it must not be charged.
        List<String> mixed = new java.util.ArrayList<>(events("phone-ok", 50));
        mixed.add("busy-phone");
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> limiter.acquire("10.0.0.1", mixed)).isInstanceOf(RateLimitedException.class);
        }

        // Had the rejected batches been charged, both the address (5 requests) and phone-ok would be spent.
        assertThatCode(() -> limiter.acquire("10.0.0.1", events("phone-ok", 50))).doesNotThrowAnyException();
    }

    @Test
    void doesNothingWhenDisabled() {
        IngestRateLimiter limiter = limiter(false);
        for (int i = 0; i < 10; i++) {
            limiter.acquire("10.0.0.1", events("phone-1", 50));
        }
        assertThat(limiter.trackedClients()).isZero();
    }

    @Test
    void forgetsClientsOnceTheyHaveRefilled() {
        IngestRateLimiter limiter = limiter(true);
        limiter.acquire("10.0.0.1", events("phone-1", 30));
        limiter.evictIdle();
        assertThat(limiter.trackedClients()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(3));
        limiter.evictIdle();
        assertThat(limiter.trackedClients()).isZero();
    }

    @Test
    void refusesAPhoneLimitSmallerThanAFullBatch() {
        assertThatThrownBy(() -> new IngestRateLimiter(clock, meters, true, 49, 10, 5, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IngestRateLimiter(clock, meters, true, 60, 0, 5, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static List<String> events(String deviceId, int count) {
        return Collections.nCopies(count, deviceId);
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
