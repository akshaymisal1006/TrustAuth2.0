package com.trustauth.platform.audit.service;

// TrustAuth | Module: audit | Spec: TECH_SPEC_35_AUDIT_P2_RETENTION.md
import com.trustauth.platform.audit.config.AuditProperties;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditRetentionService {

    private final AuditEventRepository auditEventRepository;
    private final AuditProperties auditProperties;

    /**
     * Runs daily at 02:00 UTC.
     * Deletes audit events older than `trustauth.audit.retention-days` in batches.
     *
     * Design rationale:
     * - Small batches (default 1000 rows) avoid long-running transactions that
     *   cause table-level lock contention on MySQL and WAL bloat on PostgreSQL.
     * - Loop continues until no rows are found for deletion.
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "UTC")
    public void purgeExpiredEvents() {
        int retentionDays = auditProperties.getRetentionDays();

        if (retentionDays <= 0) {
            log.info("Audit retention is disabled (retention-days={}). Skipping purge.", retentionDays);
            return;
        }

        OffsetDateTime cutoff = OffsetDateTime.now().minusDays(retentionDays);
        log.info("Starting audit retention purge: cutoff={} retentionDays={}",
            cutoff, retentionDays);

        int totalDeleted = 0;
        int batchSize = auditProperties.getCleanupBatchSize();

        try {
            int deletedInBatch;
            do {
                deletedInBatch = deleteOneBatch(cutoff, batchSize);
                totalDeleted += deletedInBatch;
                if (deletedInBatch > 0) {
                    log.debug("Deleted batch: count={} totalDeleted={}", deletedInBatch, totalDeleted);
                }
            } while (deletedInBatch == batchSize); // continue while full batch was found

        } catch (Exception e) {
            log.error("Audit retention purge failed after deleting {} rows: {}",
                totalDeleted, e.getMessage(), e);
            return;
        }

        if (totalDeleted > 0) {
            log.info("Audit retention purge complete: totalDeleted={} cutoff={}", totalDeleted, cutoff);
        } else {
            log.debug("Audit retention purge: no events older than {} days found.", retentionDays);
        }
    }

    /**
     * Deletes one batch of expired audit events in its own transaction.
     * Separate transaction per batch keeps each DELETE small.
     */
    @Transactional
    public int deleteOneBatch(OffsetDateTime cutoff, int batchSize) {
        var page = auditEventRepository.findIdsOlderThan(cutoff, PageRequest.of(0, batchSize));
        List<UUID> ids = page.getContent();
        if (ids.isEmpty()) {
            return 0;
        }
        return auditEventRepository.deleteByIds(ids);
    }
}
