package io.gridpulse.detection;

import java.time.Instant;
import java.util.Objects;

/**
 * What the detector knows about one phone in a cell.
 *
 * @param deviceId   anonymous id generated on the phone
 * @param lastSeenAt last time the phone reported anything
 * @param lostAt     when the phone reported losing power, or null if it has power (or never reported a loss)
 * @param confidence confidence of the loss report, null when {@code lostAt} is null
 */
public record DeviceSnapshot(String deviceId, Instant lastSeenAt, Instant lostAt, Confidence confidence) {

    public DeviceSnapshot {
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(lastSeenAt, "lastSeenAt");
        if (lostAt != null && confidence == null) {
            throw new IllegalArgumentException("A power loss needs a confidence");
        }
    }

    public static DeviceSnapshot powered(String deviceId, Instant lastSeenAt) {
        return new DeviceSnapshot(deviceId, lastSeenAt, null, null);
    }

    public static DeviceSnapshot lost(String deviceId, Instant lostAt, Confidence confidence) {
        return new DeviceSnapshot(deviceId, lostAt, lostAt, confidence);
    }
}
