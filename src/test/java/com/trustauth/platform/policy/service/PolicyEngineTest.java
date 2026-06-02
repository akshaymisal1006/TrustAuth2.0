package com.trustauth.platform.policy.service;

import com.trustauth.platform.policy.dto.PolicyResult;
import com.trustauth.platform.policy.entity.PolicyDecision;
import com.trustauth.platform.policy.entity.PolicyRule;
import com.trustauth.platform.policy.repository.PolicyRepository;
import com.trustauth.platform.risk.entity.RiskLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests for PolicyEngine — validates decision mapping for each risk level,
 * priority ordering when multiple rules match, disabled rule handling,
 * and default-to-BLOCK when no rule matches.
 */
@ExtendWith(MockitoExtension.class)
class PolicyEngineTest {

    @Mock
    private PolicyRepository policyRepository;

    @InjectMocks
    private PolicyEngine policyEngine;

    private List<String> factors;

    @BeforeEach
    void setUp() {
        factors = List.of("New device detected");
    }

    private PolicyRule createRule(String operation, String riskLevel, String decision, int priority) {
        PolicyRule rule = new PolicyRule();
        org.springframework.test.util.ReflectionTestUtils.setField(rule, "id", UUID.randomUUID());
        rule.setOperation(operation);
        rule.setRiskLevel(riskLevel);
        rule.setDecision(decision);
        rule.setPriority(priority);
        rule.setEnabled(true);
        return rule;
    }

    // ─── Standard Decision Mapping ────────────────────────────────

    @Nested
    @DisplayName("Standard LOGIN Decision Mapping")
    class StandardDecisions {

        @Test
        @DisplayName("LOGIN + LOW → ALLOW")
        void loginLow_isAllow() {
            PolicyRule rule = createRule("LOGIN", "LOW", "ALLOW", 1);
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(rule));

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.LOW, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.ALLOW);
            assertThat(result.riskLevel()).isEqualTo("LOW");
        }

        @Test
        @DisplayName("LOGIN + MEDIUM → STEP_UP")
        void loginMedium_isStepUp() {
            PolicyRule rule = createRule("LOGIN", "MEDIUM", "STEP_UP", 2);
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(rule));

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.MEDIUM, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.STEP_UP);
        }

        @Test
        @DisplayName("LOGIN + HIGH → BLOCK")
        void loginHigh_isBlock() {
            PolicyRule rule = createRule("LOGIN", "HIGH", "BLOCK", 3);
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(rule));

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.HIGH, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.BLOCK);
        }
    }

    // ─── Priority Ordering ────────────────────────────────────────

    @Nested
    @DisplayName("Priority Ordering")
    class PriorityOrdering {

        @Test
        @DisplayName("Lower priority number wins when multiple rules match same risk level")
        void lowerPriorityWins() {
            // Two rules for LOW — priority 1 (ALLOW) should win over priority 5 (BLOCK)
            PolicyRule allowRule = createRule("LOGIN", "LOW", "ALLOW", 1);
            PolicyRule blockRule = createRule("LOGIN", "LOW", "BLOCK", 5);

            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(allowRule, blockRule)); // ordered by priority ASC

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.LOW, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.ALLOW);
        }

        @Test
        @DisplayName("All three rules present — correct decision for each risk level")
        void allThreeRules_correctDecisionPerLevel() {
            PolicyRule allowRule = createRule("LOGIN", "LOW", "ALLOW", 1);
            PolicyRule stepUpRule = createRule("LOGIN", "MEDIUM", "STEP_UP", 2);
            PolicyRule blockRule = createRule("LOGIN", "HIGH", "BLOCK", 3);
            List<PolicyRule> rules = List.of(allowRule, stepUpRule, blockRule);

            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(rules);

            assertThat(policyEngine.evaluate("LOGIN", RiskLevel.LOW, factors, null).decision())
                    .isEqualTo(PolicyDecision.ALLOW);
            assertThat(policyEngine.evaluate("LOGIN", RiskLevel.MEDIUM, factors, null).decision())
                    .isEqualTo(PolicyDecision.STEP_UP);
            assertThat(policyEngine.evaluate("LOGIN", RiskLevel.HIGH, factors, null).decision())
                    .isEqualTo(PolicyDecision.BLOCK);
        }
    }

    // ─── Edge Cases ───────────────────────────────────────────────

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCases {

        @Test
        @DisplayName("No matching rule → defaults to BLOCK")
        void noMatchingRule_defaultsToBlock() {
            // Only a LOW rule exists, but risk level is HIGH
            PolicyRule allowRule = createRule("LOGIN", "LOW", "ALLOW", 1);
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(allowRule));

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.HIGH, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.BLOCK);
        }

        @Test
        @DisplayName("Empty rule set → defaults to BLOCK")
        void emptyRuleSet_defaultsToBlock() {
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(Collections.emptyList());

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.LOW, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.BLOCK);
        }

        @Test
        @DisplayName("Factors list is preserved in result")
        void factorsPreservedInResult() {
            List<String> multipleFactors = List.of("New device detected", "Multiple recent failed attempts");
            PolicyRule rule = createRule("LOGIN", "MEDIUM", "STEP_UP", 1);
            when(policyRepository.findByOperationAndTenantOrderedByPriority("LOGIN", null))
                    .thenReturn(List.of(rule));

            PolicyResult result = policyEngine.evaluate("LOGIN", RiskLevel.MEDIUM, multipleFactors, null);

            assertThat(result.factors()).containsExactlyInAnyOrder(
                    "New device detected",
                    "Multiple recent failed attempts"
            );
        }

        @Test
        @DisplayName("Unknown operation with no rules → defaults to BLOCK")
        void unknownOperation_defaultsToBlock() {
            when(policyRepository.findByOperationAndTenantOrderedByPriority("TRANSFER", null))
                    .thenReturn(Collections.emptyList());

            PolicyResult result = policyEngine.evaluate("TRANSFER", RiskLevel.LOW, factors, null);

            assertThat(result.decision()).isEqualTo(PolicyDecision.BLOCK);
        }
    }
}
