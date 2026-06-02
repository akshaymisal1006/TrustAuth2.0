package com.trustauth.platform.audit.repository;

import com.trustauth.platform.audit.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    boolean existsByCorrelationId(String correlationId);

    // PERFORMANCE NOTE: LOWER(a.payload) LIKE % ... % is a full-table scan.
    // Acceptable for audit log search at current volumes (<100K rows per tenant).
    // At >1M rows per tenant, add a PostgreSQL GIN index on the payload column:
    //   CREATE INDEX CONCURRENTLY idx_audit_events_payload_gin
    //   ON audit_events USING gin (payload jsonb_path_ops);
    // Or migrate the read-path to Elasticsearch (see Docs/INTERVIEW_PREP.md for analysis).
    @Query("SELECT a FROM AuditEvent a WHERE " +
           "(:userId IS NULL OR a.userId = :userId) AND " +
           "(:eventType IS NULL OR a.eventType = :eventType) AND " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to) AND " +
           "(:keyword IS NULL OR LOWER(a.payload) LIKE LOWER(CONCAT('%', :keyword, '%'))) " +
           "ORDER BY a.createdAt DESC")
    Page<AuditEvent> findWithFilters(
        @Param("userId") UUID userId,
        @Param("eventType") String eventType,
        @Param("from") OffsetDateTime from,
        @Param("to") OffsetDateTime to,
        @Param("keyword") String keyword,
        Pageable pageable);

    /**
     * Export query — same filters as findWithFilters() but used for streaming.
     * Ordered by createdAt ASC for deterministic export output.
     */
    @Query("SELECT a FROM AuditEvent a WHERE " +
           "(:userId IS NULL OR a.userId = :userId) AND " +
           "(:eventType IS NULL OR a.eventType = :eventType) AND " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to) " +
           "ORDER BY a.createdAt ASC")
    Page<AuditEvent> findForExport(
        @Param("userId") UUID userId,
        @Param("eventType") String eventType,
        @Param("from") OffsetDateTime from,
        @Param("to") OffsetDateTime to,
        Pageable pageable);

    /** Total event count in date range */
    @Query("SELECT COUNT(a) FROM AuditEvent a WHERE " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to)")
    long countByDateRange(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    /** Event count grouped by eventType, descending by count */
    @Query("SELECT a.eventType, COUNT(a) FROM AuditEvent a WHERE " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to) " +
           "GROUP BY a.eventType ORDER BY COUNT(a) DESC")
    List<Object[]> countByEventType(
        @Param("from") OffsetDateTime from,
        @Param("to") OffsetDateTime to);

    /** Top N IP addresses by event volume */
    @Query("SELECT a.ipAddress, COUNT(a) FROM AuditEvent a WHERE " +
           "a.ipAddress IS NOT NULL AND " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to) " +
           "GROUP BY a.ipAddress ORDER BY COUNT(a) DESC")
    List<Object[]> topIpAddresses(
        @Param("from") OffsetDateTime from,
        @Param("to") OffsetDateTime to,
        Pageable pageable);

    /** Number of distinct users who generated events in the period */
    @Query("SELECT COUNT(DISTINCT a.userId) FROM AuditEvent a WHERE " +
           "a.userId IS NOT NULL AND " +
           "(:from IS NULL OR a.createdAt >= :from) AND " +
           "(:to IS NULL OR a.createdAt <= :to)")
    long countDistinctUsers(
        @Param("from") OffsetDateTime from,
        @Param("to") OffsetDateTime to);

    @Query("SELECT a.id FROM AuditEvent a WHERE a.createdAt < :cutoff")
    Page<UUID> findIdsOlderThan(
        @Param("cutoff") OffsetDateTime cutoff,
        Pageable pageable);

    @Modifying
    @Transactional
    @Query("DELETE FROM AuditEvent a WHERE a.id IN :ids")
    int deleteByIds(@Param("ids") List<UUID> ids);
}
