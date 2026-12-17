package io.gridpulse.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.gridpulse.detection.Confidence;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(IngestController.class)
@Import({IngestControllerTest.FixedClock.class, IngestRateLimiter.class})
class IngestControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-17T20:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DeviceEventPublisher publisher;

    @Test
    @SuppressWarnings("unchecked")
    void acceptsValidBatch() throws Exception {
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [
                          {"eventId": "7b0c1a52-6a0e-4c4e-9a43-1c3f7b2f4a10", "deviceId": "phone-1", "type": "POWER_LOST",
                           "cell": "kzf0tv", "confidence": "HIGH", "occurredAt": "2026-12-17T19:59:30Z"},
                          {"eventId": "0e7f0e0e-5a55-4b8e-9f3e-8c2b8e6c1d22", "deviceId": "phone-2", "type": "HEARTBEAT",
                           "cell": "kzf0tv", "confidence": "HIGH", "occurredAt": "2026-12-17T19:58:00Z"}
                        ]}
                        """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(2));

        ArgumentCaptor<List<DeviceEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(publisher).publishAll(captor.capture());
        List<DeviceEvent> events = captor.getValue();
        assertThat(events).hasSize(2);
        assertThat(events.get(0).confidence()).isEqualTo(Confidence.HIGH);
        assertThat(events.get(0).receivedAt()).isEqualTo(NOW);
        // Confidence only means something on a loss, so it is dropped elsewhere.
        assertThat(events.get(1).confidence()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void clampsTimestampsFromTheFuture() throws Exception {
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [{"eventId": "7b0c1a52-6a0e-4c4e-9a43-1c3f7b2f4a10", "deviceId": "phone-1",
                          "type": "HEARTBEAT", "cell": "kzf0tv", "occurredAt": "2027-01-01T00:00:00Z"}]}
                        """))
                .andExpect(status().isAccepted());

        ArgumentCaptor<List<DeviceEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(publisher).publishAll(captor.capture());
        assertThat(captor.getValue().getFirst().occurredAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsLossWithoutConfidence() throws Exception {
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [{"eventId": "7b0c1a52-6a0e-4c4e-9a43-1c3f7b2f4a10", "deviceId": "phone-1",
                          "type": "POWER_LOST", "cell": "kzf0tv", "occurredAt": "2026-12-17T19:59:30Z"}]}
                        """))
                .andExpect(status().isBadRequest());
        verify(publisher, never()).publishAll(anyList());
    }

    @Test
    void rejectsInvalidCell() throws Exception {
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [{"eventId": "7b0c1a52-6a0e-4c4e-9a43-1c3f7b2f4a10", "deviceId": "phone-1",
                          "type": "HEARTBEAT", "cell": "nairobi", "occurredAt": "2026-12-17T19:59:30Z"}]}
                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsEmptyBatch() throws Exception {
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("{\"events\": []}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returns503WhenKafkaIsDown() throws Exception {
        doThrow(new EventStoreUnavailableException("down", null)).when(publisher).publishAll(anyList());

        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content("""
                        {"events": [{"eventId": "7b0c1a52-6a0e-4c4e-9a43-1c3f7b2f4a10", "deviceId": "phone-1",
                          "type": "HEARTBEAT", "cell": "kzf0tv", "occurredAt": "2026-12-17T19:59:30Z"}]}
                        """))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void returns429WithRetryAfterWhenAPhoneSendsTooMuch() throws Exception {
        // The clock is fixed, so nothing refills: a phone gets 60 events, one full batch of 50 and then 10 more.
        String fullBatch = batchOf("flooding-phone", 50);
        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content(fullBatch))
                .andExpect(status().isAccepted());

        mvc.perform(post("/v1/events").contentType(MediaType.APPLICATION_JSON).content(fullBatch))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "240"))
                .andExpect(jsonPath("$.scope").value("device"));
    }

    private static String batchOf(String deviceId, int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> """
                        {"eventId": "%s", "deviceId": "%s", "type": "HEARTBEAT", "cell": "kzf0tv",
                         "occurredAt": "2026-12-17T19:59:30Z"}""".formatted(UUID.randomUUID(), deviceId))
                .collect(Collectors.joining(",", "{\"events\": [", "]}"));
    }

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
