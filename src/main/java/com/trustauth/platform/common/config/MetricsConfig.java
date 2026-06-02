package com.trustauth.platform.common.config;

import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class MetricsConfig {

    /**
     * Dynamically adds the tenantId tag to all applicable metrics (like HTTP requests)
     * at the time the metric is recorded.
     */
    @Bean
    public MeterFilter tenantMeterFilter() {
        return MeterFilter.commonTags(List.of()); // Placeholder
    }

    // Note: For Spring Boot 3 / Micrometer 1.10+, adding dynamic tags to HTTP metrics
    // is best done via a custom WebMvcTagsContributor. For MVP, we will rely on MDC
    // for tracing and leave deep Micrometer tenant tagging for Phase 4.

    // ACTION FOR MVP: Just add a comment in this class indicating Phase 4 will
    // implement dynamic HTTP metric tagging.
}
