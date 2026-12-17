package io.gridpulse.ingest;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes accepted events to Kafka and waits for the broker to acknowledge them. The HTTP request only
 * succeeds once every event is durably stored, so a phone never deletes an event the backend did not keep.
 */
@Component
public class DeviceEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final String topic;
    private final Duration ackTimeout;
    private final Counter published;

    public DeviceEventPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            JsonMapper jsonMapper,
            MeterRegistry meterRegistry,
            @Value("${gridpulse.kafka.device-events-topic}") String topic,
            @Value("${gridpulse.kafka.ack-timeout:5s}") Duration ackTimeout) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.topic = topic;
        this.ackTimeout = ackTimeout;
        this.published = Counter.builder("gridpulse.events.published")
                .description("Device events accepted and written to Kafka")
                .register(meterRegistry);
    }

    public void publishAll(List<DeviceEvent> events) {
        CompletableFuture<?>[] sends = events.stream()
                .map(event -> kafkaTemplate.send(topic, event.cell(), jsonMapper.writeValueAsString(event)))
                .toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(sends).get(ackTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventStoreUnavailableException("Interrupted while publishing events", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new EventStoreUnavailableException("Kafka did not acknowledge the events in time", e);
        }
        published.increment(events.size());
    }
}
