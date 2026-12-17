package io.gridpulse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.gridpulse.detection.EventRetentionJob;
import io.gridpulse.detection.OutageStatus;
import io.gridpulse.detection.OutageSweeper;
import io.gridpulse.outage.OutageRepository;
import io.gridpulse.outage.OutageView;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * End to end through real Kafka and Postgres: phones report over HTTP, the consumer detects the outage, and the
 * query API shows it.
 */
@SpringBootTest(properties = "gridpulse.detection.sweep-interval-ms=3600000")
@AutoConfigureMockMvc
@Testcontainers
class GridPulseIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OutageRepository outages;

    @Autowired
    private OutageSweeper sweeper;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private EventRetentionJob retention;

    @Test
    void detectsAnOutageAndItsRecovery() throws Exception {
        String cell = "kzf0tv";
        Instant now = Instant.now();

        for (int i = 0; i < 5; i++) {
            send(UUID.randomUUID(), "phone-" + i, "HEARTBEAT", cell, null, now.minusSeconds(600));
        }
        send(UUID.randomUUID(), "phone-0", "POWER_LOST", cell, "HIGH", now.minusSeconds(50));
        awaitStatus(cell, OutageStatus.SUSPECTED);

        send(UUID.randomUUID(), "phone-1", "POWER_LOST", cell, "HIGH", now.minusSeconds(45));
        send(UUID.randomUUID(), "phone-2", "POWER_LOST", cell, "HIGH", now.minusSeconds(40));
        awaitStatus(cell, OutageStatus.CONFIRMED);

        // Other tests share the database, so look the outage up by cell rather than by position.
        String byCell = "$[?(@.cell == '" + cell + "')]";
        mvc.perform(get("/v1/outages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(byCell + ".status").value("CONFIRMED"))
                .andExpect(jsonPath(byCell + ".affectedDevices").value(3))
                .andExpect(jsonPath(byCell + ".activeDevices").value(5));

        mvc.perform(get("/v1/outages").param("bbox", "-1.45,36.65,-1.15,37.05"))
                .andExpect(jsonPath(byCell + ".cell").value(cell));
        mvc.perform(get("/v1/outages").param("bbox", "0.1,36.65,0.5,37.05"))
                .andExpect(jsonPath("$.length()").value(0));

        for (int i = 0; i < 3; i++) {
            send(UUID.randomUUID(), "phone-" + i, "POWER_RESTORED", cell, null, now);
        }
        await().atMost(Duration.ofSeconds(20)).until(() -> outages.findOpen(cell).isEmpty());

        mvc.perform(get("/v1/outages/history").param("hours", "1"))
                .andExpect(jsonPath(byCell + ".peakAffected").value(3))
                .andExpect(jsonPath(byCell + ".endedAt").isNotEmpty());
    }

    @Test
    void duplicateEventsAreProcessedOnce() throws Exception {
        String cell = "kzf0ty";
        UUID eventId = UUID.randomUUID();
        Instant at = Instant.now().minusSeconds(30);

        send(eventId, "dup-phone", "POWER_LOST", cell, "HIGH", at);
        send(eventId, "dup-phone", "POWER_LOST", cell, "HIGH", at);
        awaitStatus(cell, OutageStatus.SUSPECTED);

        Integer stored = jdbc.sql("select count(*) from device_events where event_id = :id")
                .param("id", eventId)
                .query(Integer.class)
                .single();
        assertThat(stored).isEqualTo(1);
    }

    @Test
    void olderRestoreDoesNotCancelANewerLoss() throws Exception {
        String cell = "kzf0tw";
        Instant now = Instant.now();

        send(UUID.randomUUID(), "late-phone", "POWER_LOST", cell, "HIGH", now.minusSeconds(10));
        awaitStatus(cell, OutageStatus.SUSPECTED);
        // A restore from an earlier outage arrives late from the phone's offline queue.
        send(UUID.randomUUID(), "late-phone", "POWER_RESTORED", cell, null, now.minusSeconds(3600));

        Thread.sleep(1500);
        assertThat(outages.findOpen(cell)).isPresent();
    }

    @Test
    void sweeperClosesOutagesWhosePhonesWentSilent() throws Exception {
        String cell = "kzf0tx";
        send(UUID.randomUUID(), "silent-phone", "POWER_LOST", cell, "HIGH", Instant.now().minusSeconds(20));
        awaitStatus(cell, OutageStatus.SUSPECTED);

        // Pretend the report is older than the loss TTL, as if the phone died and never reported back.
        jdbc.sql("update device_state set lost_at = now() - interval '13 hours' where device_id = 'silent-phone'")
                .update();
        sweeper.sweep();

        assertThat(outages.findOpen(cell)).isEmpty();
    }

    @Test
    void retentionPrunesOnlyOldEvents() {
        String deviceId = "retention-phone";
        for (int i = 0; i < 3; i++) {
            insertEvent(deviceId, "40 days");
        }
        insertEvent(deviceId, "1 hour");

        retention.prune();

        Integer left = jdbc.sql("select count(*) from device_events where device_id = :deviceId")
                .param("deviceId", deviceId)
                .query(Integer.class)
                .single();
        assertThat(left).isEqualTo(1);
    }

    private void insertEvent(String deviceId, String age) {
        jdbc.sql("""
                        insert into device_events (event_id, device_id, type, cell, occurred_at, received_at)
                        values (:id, :deviceId, 'HEARTBEAT', 'kzf0tz', now() - cast(:age as interval),
                                now() - cast(:age as interval))
                        """)
                .param("id", UUID.randomUUID())
                .param("deviceId", deviceId)
                .param("age", age)
                .update();
    }

    @Test
    void unchangedOutageListIsAnsweredWith304() throws Exception {
        String etag = mvc.perform(get("/v1/outages"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();

        mvc.perform(get("/v1/outages").header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    private void awaitStatus(String cell, OutageStatus expected) {
        await().atMost(Duration.ofSeconds(20)).until(() -> {
            Optional<OutageView> open = outages.findOpen(cell);
            return open.isPresent() && open.get().status() == expected;
        });
    }

    private void send(UUID eventId, String deviceId, String type, String cell, String confidence, Instant at)
            throws Exception {
        String confidenceJson = confidence == null ? "null" : "\"" + confidence + "\"";
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [{"eventId": "%s", "deviceId": "%s", "type": "%s", "cell": "%s",
                                     "confidence": %s, "occurredAt": "%s"}]}
                        """.formatted(eventId, deviceId, type, cell, confidenceJson, at)))
                .andExpect(status().isAccepted());
    }
}
