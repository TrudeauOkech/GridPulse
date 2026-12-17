package io.gridpulse.detection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OutageAssessorTest {

    private static final String CELL = "kzf0q3";
    private static final Instant NOW = Instant.parse("2026-12-17T20:00:00Z");

    private final OutageAssessor assessor = new OutageAssessor(DetectionPolicy.defaults());

    @Test
    void quietCellHasNoOutage() {
        List<DeviceSnapshot> devices = List.of(
                DeviceSnapshot.powered("a", NOW.minusSeconds(60)),
                DeviceSnapshot.powered("b", NOW.minusSeconds(600)));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.NONE);
        assertThat(result.activeDevices()).isEqualTo(2);
        assertThat(result.affectedDevices()).isZero();
    }

    @Test
    void oneHighConfidenceLossIsSuspected() {
        List<DeviceSnapshot> devices = List.of(
                lost("a", 30, Confidence.HIGH),
                DeviceSnapshot.powered("b", NOW.minusSeconds(60)));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.SUSPECTED);
        assertThat(result.affectedDevices()).isEqualTo(1);
        assertThat(result.startedAt()).isEqualTo(NOW.minusSeconds(30));
    }

    @Test
    void oneLowConfidenceLossIsIgnored() {
        CellAssessment result = assessor.assess(CELL, List.of(lost("a", 30, Confidence.LOW)), NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.NONE);
    }

    @Test
    void threePhonesLosingPowerTogetherConfirmsOutage() {
        List<DeviceSnapshot> devices = List.of(
                lost("a", 100, Confidence.HIGH),
                lost("b", 90, Confidence.HIGH),
                lost("c", 40, Confidence.HIGH),
                DeviceSnapshot.powered("d", NOW.minusSeconds(120)));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.CONFIRMED);
        assertThat(result.score()).isEqualTo(3.0);
        assertThat(result.affectedDevices()).isEqualTo(3);
        assertThat(result.activeDevices()).isEqualTo(4);
        assertThat(result.startedAt()).isEqualTo(NOW.minusSeconds(100));
    }

    @Test
    void lowConfidenceLossesCountHalf() {
        List<DeviceSnapshot> devices = List.of(
                lost("a", 60, Confidence.HIGH),
                lost("b", 50, Confidence.HIGH),
                lost("c", 40, Confidence.LOW),
                lost("d", 30, Confidence.LOW));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.score()).isEqualTo(3.0);
        assertThat(result.status()).isEqualTo(OutageStatus.CONFIRMED);
    }

    @Test
    void lossesSpreadOverHoursDoNotAddUp() {
        // Three people unplugging chargers at different times of the evening is not an outage.
        List<DeviceSnapshot> devices = List.of(
                lost("a", 3 * 3600, Confidence.HIGH),
                lost("b", 2 * 3600, Confidence.HIGH),
                lost("c", 3600, Confidence.HIGH));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.SUSPECTED);
        assertThat(result.score()).isEqualTo(1.0);
        assertThat(result.affectedDevices()).isEqualTo(3);
    }

    @Test
    void picksTheStrongestBurst() {
        List<DeviceSnapshot> devices = List.of(
                lost("early", 7200, Confidence.HIGH),
                lost("a", 300, Confidence.HIGH),
                lost("b", 240, Confidence.HIGH),
                lost("c", 200, Confidence.HIGH));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.CONFIRMED);
        assertThat(result.startedAt()).isEqualTo(NOW.minusSeconds(300));
    }

    @Test
    void lossesOlderThanTtlExpire() {
        Duration ttl = DetectionPolicy.defaults().lossTtl();
        List<DeviceSnapshot> devices = List.of(
                DeviceSnapshot.lost("a", NOW.minus(ttl).minusSeconds(60), Confidence.HIGH),
                DeviceSnapshot.lost("b", NOW.minus(ttl).minusSeconds(50), Confidence.HIGH),
                DeviceSnapshot.lost("c", NOW.minus(ttl).minusSeconds(40), Confidence.HIGH));

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.NONE);
        assertThat(result.activeDevices()).isZero();
    }

    @Test
    void busyCellNeedsAMeaningfulShareOfPhones() {
        // 3 out of 20 phones losing power in a busy area looks like one building, not the whole area.
        List<DeviceSnapshot> devices = new ArrayList<>();
        devices.add(lost("a", 60, Confidence.HIGH));
        devices.add(lost("b", 50, Confidence.HIGH));
        devices.add(lost("c", 40, Confidence.HIGH));
        for (int i = 0; i < 17; i++) {
            devices.add(DeviceSnapshot.powered("p" + i, NOW.minusSeconds(300)));
        }

        CellAssessment result = assessor.assess(CELL, devices, NOW);

        assertThat(result.status()).isEqualTo(OutageStatus.SUSPECTED);
        assertThat(result.activeDevices()).isEqualTo(20);
    }

    @Test
    void phonesNotSeenRecentlyAreNotCountedAsActive() {
        List<DeviceSnapshot> devices = List.of(
                DeviceSnapshot.powered("stale", NOW.minus(Duration.ofHours(3))),
                DeviceSnapshot.powered("fresh", NOW.minusSeconds(60)));

        assertThat(assessor.assess(CELL, devices, NOW).activeDevices()).isEqualTo(1);
    }

    private static DeviceSnapshot lost(String id, long secondsAgo, Confidence confidence) {
        return DeviceSnapshot.lost(id, NOW.minusSeconds(secondsAgo), confidence);
    }
}
