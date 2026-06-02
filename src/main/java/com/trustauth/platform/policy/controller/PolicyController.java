package com.trustauth.platform.policy.controller;

import com.trustauth.platform.policy.entity.PolicyRule;
import com.trustauth.platform.policy.repository.PolicyRepository;
import com.trustauth.platform.policy.service.PolicyEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// TrustAuth | Module: policy | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_29_POLICY_P2_FACTOR_OVERRIDE.md
@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
public class PolicyController {

    private final PolicyRepository policyRepository;
    private final PolicyEngine policyEngine;

    @GetMapping
    public ResponseEntity<List<PolicyRule>> listRules() {
        return ResponseEntity.ok(policyRepository.findAll());
    }

    @PostMapping
    public ResponseEntity<PolicyRule> createRule(@RequestBody PolicyRule rule) {
        PolicyRule saved = policyRepository.save(rule);
        policyEngine.evictPolicyCache();
        return ResponseEntity.status(201).body(saved);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PolicyRule> updateRule(@PathVariable UUID id, @RequestBody PolicyRule rule) {
        return policyRepository.findById(id).map(existing -> {
            existing.setOperation(rule.getOperation());
            existing.setRiskLevel(rule.getRiskLevel());
            existing.setDecision(rule.getDecision());
            existing.setPriority(rule.getPriority());
            existing.setEnabled(rule.isEnabled());
            existing.setTenantId(rule.getTenantId());
            existing.setFactorPattern(rule.getFactorPattern());
            PolicyRule saved = policyRepository.save(existing);
            policyEngine.evictPolicyCache();
            return ResponseEntity.ok(saved);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<PolicyRule> toggleRule(@PathVariable UUID id) {
        return policyRepository.findById(id).map(rule -> {
            rule.setEnabled(!rule.isEnabled());
            PolicyRule saved = policyRepository.save(rule);
            policyEngine.evictPolicyCache();
            return ResponseEntity.ok(saved);
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteRule(@PathVariable UUID id) {
        policyRepository.deleteById(id);
        policyEngine.evictPolicyCache();
        return ResponseEntity.noContent().build();
    }
}
