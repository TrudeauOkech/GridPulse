package io.gridpulse.ingest;

/** Returned to phones as 429 with a Retry-After header. The app keeps the events queued and retries. */
public class RateLimitedException extends RuntimeException {

    private final String scope;
    private final long retryAfterSeconds;

    public RateLimitedException(String scope, long retryAfterSeconds) {
        super("Too many events from this " + scope);
        this.scope = scope;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public String scope() {
        return scope;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
