package io.gridpulse.detection;

import io.gridpulse.ingest.DeviceEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads device events from Kafka. Events are keyed by cell, so each cell is handled by exactly one consumer
 * thread at a time and the detector can be scaled out by adding partitions and instances.
 */
@Component
public class DeviceEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(DeviceEventConsumer.class);

    private final DetectionService detection;
    private final JsonMapper jsonMapper;
    private final Counter processed;
    private final Counter duplicates;
    private final Counter malformed;

    public DeviceEventConsumer(DetectionService detection, JsonMapper jsonMapper, MeterRegistry meterRegistry) {
        this.detection = detection;
        this.jsonMapper = jsonMapper;
        this.processed = meterRegistry.counter("gridpulse.events.processed");
        this.duplicates = meterRegistry.counter("gridpulse.events.duplicates");
        this.malformed = meterRegistry.counter("gridpulse.events.malformed");
    }

    @KafkaListener(
            id = "gridpulse-detector",
            topics = "${gridpulse.kafka.device-events-topic}",
            concurrency = "${gridpulse.kafka.consumer-concurrency:3}")
    public void onEvent(ConsumerRecord<String, String> record) {
        DeviceEvent event;
        try {
            event = jsonMapper.readValue(record.value(), DeviceEvent.class);
        } catch (JacksonException e) {
            // A poison message would block the partition forever if we rethrew. Log it and move on.
            malformed.increment();
            log.warn("Dropping malformed event at {}-{} offset {}", record.topic(), record.partition(),
                    record.offset(), e);
            return;
        }
        if (detection.apply(event)) {
            processed.increment();
        } else {
            duplicates.increment();
        }
    }
}
