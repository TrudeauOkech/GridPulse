package io.gridpulse.ingest;

import java.time.Duration;

/**
 * Classic token bucket: holds up to {@code capacity} tokens and refills continuously at {@code refillPerMinute}.
 * Time is passed in, so the bucket has no clock of its own and is easy to test.
 */
final class TokenBucket {

    private static final double NANOS_PER_MINUTE = 60e9;

    private final double capacity;
    private final double refillPerNano;
    private double tokens;
    private long updatedAtNanos;

    TokenBucket(int capacity, int refillPerMinute, long nowNanos) {
        this.capacity = capacity;
        this.refillPerNano = refillPerMinute / NANOS_PER_MINUTE;
        this.tokens = capacity;
        this.updatedAtNanos = nowNanos;
    }

    /** Takes {@code cost} tokens if there are enough. Takes nothing otherwise. */
    synchronized boolean tryTake(int cost, long nowNanos) {
        refill(nowNanos);
        if (tokens < cost) {
            return false;
        }
        tokens -= cost;
        return true;
    }

    /** Gives back tokens taken by a request that was rejected for another reason. */
    synchronized void giveBack(int cost) {
        tokens = Math.min(capacity, tokens + cost);
    }

    /** How long until {@code cost} tokens are available. Zero if they already are. */
    synchronized Duration timeUntil(int cost, long nowNanos) {
        refill(nowNanos);
        double missing = cost - tokens;
        return missing <= 0 ? Duration.ZERO : Duration.ofNanos((long) Math.ceil(missing / refillPerNano));
    }

    /** True once the bucket has refilled completely, when forgetting it changes nothing. */
    synchronized boolean isFull(long nowNanos) {
        refill(nowNanos);
        return tokens >= capacity;
    }

    private void refill(long nowNanos) {
        long elapsed = nowNanos - updatedAtNanos;
        if (elapsed > 0) {
            tokens = Math.min(capacity, tokens + elapsed * refillPerNano);
            updatedAtNanos = nowNanos;
        }
    }
}
