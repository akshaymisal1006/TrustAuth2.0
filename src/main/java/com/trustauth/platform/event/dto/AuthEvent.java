package com.trustauth.platform.event.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.event.entity.AuthEventType;
import org.slf4j.MDC;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

// TrustAuth | Module: event | Day: 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_09_EVENT.md
public record AuthEvent(

    @JsonProperty("specversion")
    String specversion,

    @JsonProperty("type")
    String type,

    @JsonProperty("source")
    String source,

    @JsonProperty("id")
    String id,

    @JsonProperty("time")
    OffsetDateTime time,

    @JsonProperty("correlationId")
    String correlationId,

    @JsonProperty("tenantId")
    String tenantId,

    @JsonProperty("data")
    Map<String, Object> data
) {
    public static AuthEvent of(AuthEventType eventType,
                               String source,
                               Map<String, Object> data) {
        String correlationId = MDC.get("correlationId");
        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
        }
        return new AuthEvent(
                "1.0",
                eventType.toCloudEventType(),
                source,
                UUID.randomUUID().toString(),
                OffsetDateTime.now(),
                correlationId,
                TenantContextHolder.getTenantIdOrNull(),
                data
        );
    }
}
