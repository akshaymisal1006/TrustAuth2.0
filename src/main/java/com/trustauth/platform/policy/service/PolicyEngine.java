package com.trustauth.platform.policy.service;

import com.trustauth.platform.policy.dto.PolicyResult;
import com.trustauth.platform.policy.entity.PolicyDecision;
import com.trustauth.platform.policy.entity.PolicyRule;
import com.trustauth.platform.policy.repository.PolicyRepository;
import com.trustauth.platform.risk.entity.RiskLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

// TrustAuth | Module: policy | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_28 + TECH_SPEC_29
@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyEngine {

    private final PolicyRepository policyRepository;

    @Cacheable(value = "policyRules",
               key = "#operation + '_' + #riskLevel.name() + '_' + #tenantId")
    public PolicyResult evaluate(String operation,
                                  RiskLevel riskLevel,
                                  List<String> factors,
                                  String tenantId) {

        List<PolicyRule> rules = policyRepository
                .findByOperationAndTenantOrderedByPriority(operation, tenantId);

        String riskLevelName = riskLevel.name();

        // Pass 1: Factor-pattern rules (most specific)
        for (PolicyRule rule : rules) {
            if (rule.getRiskLevel().equals(riskLevelName)
                    && rule.getFactorPattern() != null
                    && factorMatches(factors, rule.getFactorPattern())) {
                PolicyDecision decision = PolicyDecision.valueOf(rule.getDecision());
                log.info("Policy factor-match: op={} level={} pattern='{}' tenant={} -> {}",
                        operation, riskLevelName, rule.getFactorPattern(), tenantId, decision);
                return new PolicyResult(decision, riskLevelName, factors);
            }
        }

        // Pass 2: Risk-level-only rules (existing behavior)
        for (PolicyRule rule : rules) {
            if (rule.getRiskLevel().equals(riskLevelName)
                    && rule.getFactorPattern() == null) {
                PolicyDecision decision = PolicyDecision.valueOf(rule.getDecision());
                log.debug("Policy risk-match: op={} level={} tenant={} -> {}",
                        operation, riskLevelName, tenantId, decision);
                return new PolicyResult(decision, riskLevelName, factors);
            }
        }

        log.warn("No policy rule for op={} level={} tenant={} -> BLOCK (default)",
                operation, riskLevelName, tenantId);
        return new PolicyResult(PolicyDecision.BLOCK, riskLevelName, factors);
    }

    private boolean factorMatches(List<String> factors, String pattern) {
        if (factors == null || pattern == null) return false;
        String lower = pattern.toLowerCase();
        return factors.stream().anyMatch(f -> f.toLowerCase().contains(lower));
    }

    @CacheEvict(value = "policyRules", allEntries = true)
    public void evictPolicyCache() {
        log.info("Policy rule cache evicted — all entries cleared");
    }
}
