package io.gridpulse.ingest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Phones queue events while offline and send them together once they have data again. */
public record EventBatchRequest(@NotEmpty @Size(max = MAX_EVENTS) List<@Valid DeviceEventRequest> events) {

    public static final int MAX_EVENTS = 50;
}
