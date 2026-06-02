package com.trustauth.platform.audit.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

// TrustAuth | Module: audit | Day: 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_10_AUDIT.md
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditEventDto {

    private UUID id;
    private String eventType;
    private UUID userId;
    private String correlationId;
    private String ipAddress;
    private Object payload;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private OffsetDateTime createdAt;
}
