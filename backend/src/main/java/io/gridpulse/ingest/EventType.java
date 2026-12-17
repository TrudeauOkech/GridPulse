package io.gridpulse.ingest;

public enum EventType {
    /** Periodic check-in so the backend knows how many phones are in each cell. */
    HEARTBEAT,
    /** The phone stopped charging and believes mains power is gone. */
    POWER_LOST,
    /** The phone started charging again after a reported loss. */
    POWER_RESTORED
}
