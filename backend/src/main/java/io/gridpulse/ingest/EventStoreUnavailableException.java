package io.gridpulse.ingest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Returned to phones as 503 so they keep the events queued and retry with backoff. */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class EventStoreUnavailableException extends RuntimeException {

    public EventStoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
