package io.gridpulse.ingest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/events")
@Tag(name = "Events", description = "Power events reported by phones")
public class IngestController {

    /** Phone clocks drift. Anything further in the future than this is treated as happening now. */
    private static final Duration MAX_CLOCK_AHEAD = Duration.ofMinutes(2);

    private final DeviceEventPublisher publisher;
    private final IngestRateLimiter rateLimiter;
    private final Clock clock;

    public IngestController(DeviceEventPublisher publisher, IngestRateLimiter rateLimiter, Clock clock) {
        this.publisher = publisher;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Report a batch of events from one or more phones")
    @ApiResponse(responseCode = "202", description = "All events were stored and will be processed")
    @ApiResponse(responseCode = "400", description = "The batch is invalid; nothing was stored")
    @ApiResponse(responseCode = "429", description = "Too many events; nothing was stored, retry after Retry-After seconds")
    @ApiResponse(responseCode = "503", description = "Events could not be stored; retry later")
    public Map<String, Integer> report(@Valid @RequestBody EventBatchRequest batch, HttpServletRequest http) {
        rateLimiter.acquire(http.getRemoteAddr(), batch.events().stream().map(DeviceEventRequest::deviceId).toList());
        Instant receivedAt = clock.instant();
        List<DeviceEvent> events = batch.events().stream()
                .map(request -> toEvent(request, receivedAt))
                .toList();
        publisher.publishAll(events);
        return Map.of("accepted", events.size());
    }

    @ExceptionHandler(RateLimitedException.class)
    ResponseEntity<ProblemDetail> rateLimited(RateLimitedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        problem.setProperty("scope", e.scope());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfterSeconds()))
                .body(problem);
    }

    private static DeviceEvent toEvent(DeviceEventRequest request, Instant receivedAt) {
        Instant occurredAt = request.occurredAt().isAfter(receivedAt.plus(MAX_CLOCK_AHEAD))
                ? receivedAt
                : request.occurredAt();
        return new DeviceEvent(
                request.eventId(),
                request.deviceId(),
                request.type(),
                request.cell(),
                request.type() == EventType.POWER_LOST ? request.confidence() : null,
                occurredAt,
                receivedAt);
    }
}
