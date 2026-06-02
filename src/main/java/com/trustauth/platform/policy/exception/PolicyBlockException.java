package com.trustauth.platform.policy.exception;

import com.trustauth.platform.common.exception.AuthorizationException;
import lombok.Getter;

import java.util.List;

// TrustAuth | Module: policy | Day: 4
// Tool: Kimi K2.6 | Spec: TECH_SPEC_06_POLICY.md
@Getter
public class PolicyBlockException extends AuthorizationException {

    private final List<String> factors;

    public PolicyBlockException(List<String> factors) {
        super("Login blocked by policy: " + String.join(", ", factors),
              "policy/blocked");
        this.factors = List.copyOf(factors);
    }
}
