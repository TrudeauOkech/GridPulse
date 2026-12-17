package io.gridpulse.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

@Configuration(proxyBeanMethods = false)
public class WebConfig {

    /**
     * The map polls the outage API. With an ETag, a poll where nothing changed gets an empty 304 response
     * instead of the full list, which saves mobile data.
     */
    @Bean
    FilterRegistrationBean<ShallowEtagHeaderFilter> outageEtagFilter() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> registration =
                new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        registration.addUrlPatterns("/v1/outages", "/v1/outages/*");
        return registration;
    }
}
