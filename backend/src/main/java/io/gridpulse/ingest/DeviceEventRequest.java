package io.gridpulse.ingest;

import io.gridpulse.detection.Confidence;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * One event as sent by a phone.
 *
 * @param eventId    generated on the phone; retries reuse it, so the backend can drop duplicates
 * @param deviceId   anonymous id generated on the phone at install time
 * @param type       what happened
 * @param cell       geohash cell (precision 6) the phone saved when the user last opened the app
 * @param confidence required for {@link EventType#POWER_LOST}, ignored otherwise
 * @param occurredAt when it happened, by the phone's clock
 */
public record DeviceEventRequest(
        @NotNull UUID eventId,
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9-]+$") String deviceId,
        @NotNull EventType type,
        @NotNull @Pattern(regexp = "^[0123456789bcdefghjkmnpqrstuvwxyz]{6}$") String cell,
        Confidence confidence,
        @NotNull Instant occurredAt) {

    @AssertTrue(message = "confidence is required for POWER_LOST")
    public boolean isConfidencePresentWhenNeeded() {
        return type != EventType.POWER_LOST || confidence != null;
    }
}
