package io.gridpulse.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class EventRetentionJobTest {

    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final DeviceStateRepository devices = mock(DeviceStateRepository.class);

    @Test
    void deletesInBatchesUntilABatchComesBackShort() {
        when(devices.deleteEventsReceivedBefore(any(), eq(100))).thenReturn(100, 100, 37);
        EventRetentionJob job = new EventRetentionJob(devices, CLOCK, Duration.ofDays(30), 100);

        assertThat(job.prune()).isEqualTo(237);
        verify(devices, times(3)).deleteEventsReceivedBefore(NOW.minus(Duration.ofDays(30)), 100);
    }

    @Test
    void stopsAfterOneQueryWhenNothingIsOld() {
        EventRetentionJob job = new EventRetentionJob(devices, CLOCK, Duration.ofDays(30), 100);

        assertThat(job.prune()).isZero();
        verify(devices, times(1)).deleteEventsReceivedBefore(any(), eq(100));
    }

    @Test
    void rejectsNonPositiveSettings() {
        assertThatThrownBy(() -> new EventRetentionJob(devices, CLOCK, Duration.ZERO, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EventRetentionJob(devices, CLOCK, Duration.ofDays(1), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
