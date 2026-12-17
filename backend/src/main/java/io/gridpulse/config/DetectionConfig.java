package io.gridpulse.config;

import io.gridpulse.detection.DetectionPolicy;
import io.gridpulse.detection.OutageAssessor;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class DetectionConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    DetectionPolicy detectionPolicy(
            @Value("${gridpulse.detection.suspect-score:1.0}") double suspectScore,
            @Value("${gridpulse.detection.confirm-score:3.0}") double confirmScore,
            @Value("${gridpulse.detection.burst-window:3m}") Duration burstWindow,
            @Value("${gridpulse.detection.loss-ttl:12h}") Duration lossTtl,
            @Value("${gridpulse.detection.active-window:45m}") Duration activeWindow,
            @Value("${gridpulse.detection.min-affected-share:0.3}") double minAffectedShare,
            @Value("${gridpulse.detection.busy-cell-threshold:10}") int busyCellThreshold) {
        return new DetectionPolicy(
                suspectScore, confirmScore, burstWindow, lossTtl, activeWindow, minAffectedShare, busyCellThreshold);
    }

    @Bean
    OutageAssessor outageAssessor(DetectionPolicy policy) {
        return new OutageAssessor(policy);
    }
}
