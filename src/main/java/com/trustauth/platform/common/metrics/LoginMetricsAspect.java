package com.trustauth.platform.common.metrics;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

// TrustAuth | Module: common.metrics | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_11_OBSERVABILITY.md
@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class LoginMetricsAspect {

    private final AuthMetrics authMetrics;

    @Around("execution(* com.trustauth.platform.fido2.service.Fido2LoginService.verifyAssertion(..))")
    public Object aroundLoginVerify(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.currentTimeMillis();
        String outcome = "error";
        try {
            Object result = joinPoint.proceed();
            outcome = "allow";
            if (result instanceof com.trustauth.platform.fido2.dto.LoginVerifyResponse response) {
                String action = response.getAction();
                if (action != null) {
                    outcome = action.toLowerCase();
                }
            }
            return result;
        } catch (com.trustauth.platform.policy.exception.PolicyBlockException e) {
            outcome = "block";
            throw e;
        } catch (com.trustauth.platform.fido2.exception.Fido2VerificationException e) {
            outcome = "error";
            throw e;
        } catch (Exception e) {
            outcome = "error";
            throw e;
        } finally {
            long millis = System.currentTimeMillis() - start;
            authMetrics.recordLoginDuration(outcome, millis);
            authMetrics.incrementLogin(outcome);
            log.debug("Login verify duration={}ms outcome={}", millis, outcome);
        }
    }
}
