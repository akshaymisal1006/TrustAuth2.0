package com.trustauth.platform.common.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;

import java.time.OffsetDateTime;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
@Getter
public class ProblemDetail {

    private String type;
    private String title;
    private int status;
    private String detail;
    private String instance;
    private String correlationId;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private OffsetDateTime timestamp;

    private ProblemDetail(String type, String title, int status, String detail, String instance, String correlationId) {
        this.type = type;
        this.title = title;
        this.status = status;
        this.detail = detail;
        this.instance = instance;
        this.correlationId = correlationId;
        this.timestamp = OffsetDateTime.now();
    }

    public static ProblemDetail of(String type, String title, int status, String detail, String correlationId) {
        return new ProblemDetail(type, title, status, detail, null, correlationId);
    }

    public static ProblemDetail of(String type, String title, int status, String detail, String instance, String correlationId) {
        return new ProblemDetail(type, title, status, detail, instance, correlationId);
    }
}
