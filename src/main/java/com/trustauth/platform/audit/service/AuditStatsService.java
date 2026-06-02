package com.trustauth.platform.audit.service;

// TrustAuth | Module: audit | Spec: TECH_SPEC_34_AUDIT_P2_STATS.md
import com.trustauth.platform.audit.dto.AuditStatsDto;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditStatsService {

    private final AuditEventRepository auditEventRepository;

    private static final int TOP_IPS_LIMIT = 10;

    /**
     * Compute aggregated statistics for the given time window.
     * If both from and to are null, defaults to last 7 days.
     */
    @Transactional(readOnly = true)
    public AuditStatsDto getStats(OffsetDateTime from, OffsetDateTime to) {
        // Default window: last 7 days
        if (from == null && to == null) {
            to = OffsetDateTime.now();
            from = to.minusDays(7);
        }

        final OffsetDateTime effectiveFrom = from;
        final OffsetDateTime effectiveTo = to;

        // 1. Total events
        long total = auditEventRepository.countByDateRange(effectiveFrom, effectiveTo);

        // 2. Events by type (returns List<Object[]> → [eventType, count])
        List<Object[]> byTypeRaw = auditEventRepository.countByEventType(effectiveFrom, effectiveTo);
        Map<String, Long> byType = new LinkedHashMap<>();
        for (Object[] row : byTypeRaw) {
            byType.put((String) row[0], ((Number) row[1]).longValue());
        }

        // 3. Top IPs
        List<Object[]> topIpsRaw = auditEventRepository.topIpAddresses(effectiveFrom, effectiveTo,
                                                                         PageRequest.of(0, TOP_IPS_LIMIT));
        List<AuditStatsDto.IpCount> topIps = topIpsRaw.stream()
            .map(row -> AuditStatsDto.IpCount.builder()
                .ipAddress(row[0] != null ? (String) row[0] : "unknown")
                .count(((Number) row[1]).longValue())
                .build())
            .collect(Collectors.toList());

        // 4. Unique users
        long uniqueUsers = auditEventRepository.countDistinctUsers(effectiveFrom, effectiveTo);

        // 5. Block rate
        long blockCount = byType.getOrDefault("POLICY_BLOCK", 0L);
        double blockRate = total > 0
            ? BigDecimal.valueOf((double) blockCount / total * 100)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue()
            : 0.0;

        log.debug("Audit stats computed: total={} from={} to={}", total, effectiveFrom, effectiveTo);

        return AuditStatsDto.builder()
            .periodFrom(effectiveFrom)
            .periodTo(effectiveTo)
            .totalEvents(total)
            .eventsByType(byType)
            .topIpAddresses(topIps)
            .uniqueUsers(uniqueUsers)
            .blockRate(blockRate)
            .build();
    }
}
