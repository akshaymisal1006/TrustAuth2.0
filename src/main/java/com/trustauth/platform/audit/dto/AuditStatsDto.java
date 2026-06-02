package com.trustauth.platform.audit.dto;

// TrustAuth | Module: audit | Spec: TECH_SPEC_34_AUDIT_P2_STATS.md
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@Getter
@Builder
public class AuditStatsDto {

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private OffsetDateTime periodFrom;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private OffsetDateTime periodTo;

    private long totalEvents;

    /** Count per event type, e.g. {"LOGIN_SUCCESS": 8000, "LOGIN_FAILURE": 2300} */
    private Map<String, Long> eventsByType;

    /** Top 10 IP addresses by event count */
    private List<IpCount> topIpAddresses;

    /** Number of distinct userId values in the period */
    private long uniqueUsers;

    /**
     * Percentage of events that resulted in a POLICY_BLOCK.
     * Rounded to 2 decimal places.
     */
    private double blockRate;

    @Getter
    @Builder
    public static class IpCount {
        private String ipAddress;
        private long count;
    }
}
