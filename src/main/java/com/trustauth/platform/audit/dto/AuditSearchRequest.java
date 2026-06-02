package com.trustauth.platform.audit.dto;

// TrustAuth | Module: audit | Spec: TECH_SPEC_31_AUDIT_P0_SEARCH_REQUEST.md, TECH_SPEC_36_AUDIT_P3_PAYLOAD_SEARCH.md
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Query parameters for audit log search.
 * All fields are optional — null means "no filter applied".
 */
@Getter
@Setter
public class AuditSearchRequest {

    /** Filter by specific user. Optional. */
    private UUID userId;

    /** Filter by event type (e.g. LOGIN_SUCCESS, ACCOUNT_LOCKED). Optional. */
    private String eventType;

    /** Include events on or after this timestamp (ISO-8601). Optional. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;

    /** Include events on or before this timestamp (ISO-8601). Optional. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;

    /** Optional free-text search across the event payload JSON. Max 100 chars. */
    @Size(max = 100, message = "keyword must be 100 characters or fewer")
    private String keyword;

    /** Zero-based page number. */
    @Min(value = 0, message = "page must be >= 0")
    private int page = 0;

    /** Page size — maximum 100 to prevent accidental full-table dumps. */
    @Min(value = 1, message = "size must be >= 1")
    @Max(value = 100, message = "size must be <= 100")
    private int size = 20;
}
