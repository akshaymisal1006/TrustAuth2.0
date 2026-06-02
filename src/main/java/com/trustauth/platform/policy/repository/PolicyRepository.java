package com.trustauth.platform.policy.repository;

import com.trustauth.platform.policy.entity.PolicyRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

// TrustAuth | Module: policy | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_28_POLICY_P1_TENANT_SCOPE.md
@Repository
public interface PolicyRepository extends JpaRepository<PolicyRule, UUID> {

    List<PolicyRule> findByOperationAndEnabledTrueOrderByPriorityAsc(String operation);

    @Query("SELECT p FROM PolicyRule p " +
           "WHERE p.operation = :operation " +
           "AND p.enabled = true " +
           "AND (p.tenantId = :tenantId OR p.tenantId IS NULL) " +
           "ORDER BY " +
           "  CASE WHEN p.tenantId = :tenantId THEN 0 ELSE 1 END ASC, " +
           "  p.priority ASC")
    List<PolicyRule> findByOperationAndTenantOrderedByPriority(
            @Param("operation") String operation,
            @Param("tenantId") String tenantId);
}
