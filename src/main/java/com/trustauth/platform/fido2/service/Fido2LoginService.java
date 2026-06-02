package com.trustauth.platform.fido2.service;

import com.trustauth.platform.auth.dto.TokenResponse;
import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.common.tenant.TenantKeyPrefix;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.fido2.config.Fido2Properties;
import com.trustauth.platform.fido2.config.TenantRelyingPartyResolver;
import com.trustauth.platform.fido2.dto.LoginOptionsRequest;
import com.trustauth.platform.fido2.dto.LoginOptionsResponse;
import com.trustauth.platform.fido2.dto.LoginVerifyRequest;
import com.trustauth.platform.fido2.dto.LoginVerifyResponse;
import com.trustauth.platform.fido2.entity.Fido2Credential;
import com.trustauth.platform.fido2.exception.AccountLockedException;
import com.trustauth.platform.fido2.exception.CredentialNotFoundException;
import com.trustauth.platform.fido2.exception.Fido2ChallengeExpiredException;
import com.trustauth.platform.fido2.exception.Fido2VerificationException;
import com.trustauth.platform.fido2.exception.SignCounterViolationException;
import com.trustauth.platform.fido2.repository.Fido2CredentialRepository;
import com.trustauth.platform.mfa.service.TotpService;
import com.trustauth.platform.policy.dto.PolicyResult;
import com.trustauth.platform.policy.entity.PolicyDecision;
import com.trustauth.platform.policy.exception.PolicyBlockException;
import com.trustauth.platform.policy.service.PolicyEngine;
import com.trustauth.platform.risk.dto.RiskResult;
import com.trustauth.platform.risk.entity.LoginHistory;
import com.trustauth.platform.risk.entity.RiskLevel;
import com.trustauth.platform.risk.repository.LoginHistoryRepository;
import com.trustauth.platform.risk.service.DeviceFingerprintService;
import com.trustauth.platform.risk.service.GeoLookupService;
import com.trustauth.platform.risk.service.RiskEngine;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.service.UserService;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.authenticator.Authenticator;
import com.webauthn4j.authenticator.AuthenticatorImpl;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.COSEKey;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.slf4j.MDC;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

// TrustAuth | Module: fido2 | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + Phase 6 specs
@Service
@RequiredArgsConstructor
@Slf4j
public class Fido2LoginService {

    private final UserService userService;
    private final Fido2CredentialRepository fido2CredentialRepository;
    private final Fido2ChallengeService fido2ChallengeService;
    private final Fido2Properties fido2Properties;
    private final TenantRelyingPartyResolver rpResolver;
    private final WebAuthnManager webAuthnManager;
    private final LoginHistoryRepository loginHistoryRepository;
    private final RiskEngine riskEngine;
    private final PolicyEngine policyEngine;
    private final GeoLookupService geoLookupService;
    private final DeviceFingerprintService fingerprintService;
    private final AuthService authService;
    private final TotpService totpService;
    private final AuthEventPublisher eventPublisher;
    private final ObjectConverter objectConverter = new ObjectConverter();

    public LoginOptionsResponse generateOptions(LoginOptionsRequest request) {
        List<Map<String, Object>> allowCredentials;
        String challengeUserId;

        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            User user = userService.getByUsername(request.getUsername());
            if (userService.isLocked(user)) {
                throw new AccountLockedException();
            }
            List<Fido2Credential> credentials = fido2CredentialRepository.findByUserIdAndIsRevokedFalse(user.getId());
            allowCredentials = buildAllowCredentials(credentials);
            challengeUserId = user.getId().toString();
        } else {
            allowCredentials = List.of();
            challengeUserId = "passkey-discovery";
        }

        byte[] challengeBytes = new byte[32];
        new SecureRandom().nextBytes(challengeBytes);
        String challengeId = UUID.randomUUID().toString();
        fido2ChallengeService.storeChallenge(
                TenantKeyPrefix.key("fido2", "challenge", challengeId),
                challengeUserId + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(challengeBytes),
                Duration.ofMinutes(fido2Properties.getChallengeTtlMinutes())
        );

        return LoginOptionsResponse.builder()
                .challengeId(challengeId)
                .challenge(Base64.getUrlEncoder().withoutPadding().encodeToString(challengeBytes))
                .rpId(rpResolver.getRpId())
                .timeout(60000)
                .userVerification("required")
                .allowCredentials(allowCredentials)
                .build();
    }

    private List<Map<String, Object>> buildAllowCredentials(List<Fido2Credential> credentials) {
        return credentials.stream().map(c -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", Base64.getUrlEncoder().withoutPadding().encodeToString(c.getCredentialId()));
            entry.put("type", "public-key");
            if (c.getTransports() != null) {
                entry.put("transports", parseTransports(c.getTransports()));
            }
            return entry;
        }).collect(Collectors.toList());
    }

    private List<String> parseTransports(String transportsJson) {
        return java.util.Arrays.stream(transportsJson.replaceAll("[\\[\\]\\s]", "").split(","))
                .filter(s -> !s.isBlank())
                .collect(Collectors.toList());
    }

    @Transactional(noRollbackFor = {SignCounterViolationException.class, PolicyBlockException.class})
    public LoginVerifyResponse verifyAssertion(LoginVerifyRequest request,
            String ipAddress, String userAgent,
            String acceptLanguage, String acceptEncoding) {

        GeoLookupService.GeoLocation geo = geoLookupService.lookup(ipAddress);
        String deviceFingerprint = fingerprintService.compute(
                userAgent, acceptLanguage, acceptEncoding, ipAddress);

        String redisVal = fido2ChallengeService.getAndDeleteChallenge(TenantKeyPrefix.key("fido2", "challenge", request.getChallengeId()));
        if (redisVal == null) {
            throw new Fido2ChallengeExpiredException();
        }

        String[] parts = redisVal.split(":");
        UUID userId;
        if ("passkey-discovery".equals(parts[0])) {
            String userHandle = request.getResponse().getUserHandle();
            if (userHandle == null || userHandle.isBlank()) {
                throw new Fido2VerificationException("User handle required for passkey login");
            }
            userId = UUID.fromString(
                    new String(Base64.getUrlDecoder().decode(userHandle), StandardCharsets.UTF_8));
        } else {
            userId = UUID.fromString(parts[0]);
        }
        byte[] challengeBytes = Base64.getUrlDecoder().decode(parts[1]);

        User user = userService.getById(userId);

        byte[] credentialIdBytes = Base64.getUrlDecoder().decode(request.getRawId());
        Fido2Credential stored = fido2CredentialRepository.findByCredentialIdAndIsRevokedFalse(credentialIdBytes)
                .orElseThrow(CredentialNotFoundException::new);

        if (!stored.getUser().getId().equals(userId)) {
            throw new CredentialNotFoundException();
        }

        String userHandle = request.getResponse().getUserHandle();
        if (userHandle != null && !userHandle.isBlank()) {
            String decodedHandle = new String(Base64.getUrlDecoder().decode(userHandle), StandardCharsets.UTF_8);
            if (!decodedHandle.equals(userId.toString())) {
                throw new CredentialNotFoundException();
            }
        }

        byte[] clientDataJSON = Base64.getUrlDecoder().decode(request.getResponse().getClientDataJSON());
        byte[] authenticatorData = Base64.getUrlDecoder().decode(request.getResponse().getAuthenticatorData());
        byte[] signature = Base64.getUrlDecoder().decode(request.getResponse().getSignature());

        ServerProperty serverProperty = new ServerProperty(
                new Origin(rpResolver.getAllowedOrigins().iterator().next()),
                rpResolver.getRpId(),
                new DefaultChallenge(challengeBytes),
                null
        );

        AuthenticationRequest authenticationRequest = new AuthenticationRequest(
                credentialIdBytes,
                authenticatorData,
                clientDataJSON,
                signature
        );

        COSEKey coseKey;
        try {
            coseKey = objectConverter.getCborConverter().readValue(
                    Base64.getDecoder().decode(stored.getPublicKey()),
                    COSEKey.class
            );
        } catch (Exception e) {
            throw new Fido2VerificationException("Failed to deserialize public key for credentialId=" + stored.getId(), e);
        }

        Authenticator authenticator = new AuthenticatorImpl(
                new AttestedCredentialData(
                        new AAGUID(stored.getAaguid() != null ? stored.getAaguid() : "00000000-0000-0000-0000-000000000000"),
                        stored.getCredentialId(),
                        coseKey
                ),
                null,
                stored.getSignCount()
        );

        AuthenticationParameters authenticationParameters = new AuthenticationParameters(
                serverProperty,
                authenticator,
                List.of(stored.getCredentialId()),
                false,
                false
        );

        AuthenticationData authenticationData;
        try {
            authenticationData = webAuthnManager.parse(authenticationRequest);
            webAuthnManager.validate(authenticationData, authenticationParameters);
        } catch (com.webauthn4j.validator.exception.ValidationException e) {
            persistLoginHistory(user, ipAddress, deviceFingerprint, false, 0, null, geo);
            userService.recordFailedAttempt(userId, ipAddress);
            eventPublisher.publishLoginFailure(userId, e.getMessage(), ipAddress);
            throw new Fido2VerificationException("Assertion verification failed: " + e.getMessage());
        }

        try {
            long responseSignCount = authenticationData.getAuthenticatorData().getSignCount();
            if (responseSignCount > 0 && stored.getSignCount() > 0) {
                if (responseSignCount <= stored.getSignCount()) {
                    throw new SignCounterViolationException("Sign counter not incremented — possible credential clone");
                }
            }
            stored.setSignCount(responseSignCount);
            stored.setLastUsedAt(OffsetDateTime.now());
            fido2CredentialRepository.save(stored);
        } catch (SignCounterViolationException e) {
            persistLoginHistory(user, ipAddress, deviceFingerprint, false, 0, null, geo);
            userService.recordFailedAttempt(userId, ipAddress);
            throw e;
        }

        userService.resetFailedAttempts(userId);

        LoginHistory history = persistLoginHistory(user, ipAddress, deviceFingerprint, true, 0, null, geo);

        RiskResult riskResult = riskEngine.evaluate(userId, ipAddress, deviceFingerprint, geo);
        
        history.setRiskScore(riskResult.score());
        history.setRiskLevel(riskResult.level() != null ? riskResult.level().name() : null);
        loginHistoryRepository.save(history);

        String tenantId = TenantContextHolder.getTenantIdOrNull();
        PolicyResult policyResult = policyEngine.evaluate("LOGIN", riskResult.level(), riskResult.factors(), tenantId);
        PolicyDecision decision = policyResult.decision();

        MDC.put("userId", userId.toString());
        MDC.put("riskLevel", riskResult.level() != null ? riskResult.level().name() : "UNKNOWN");
        MDC.put("policyDecision", decision.name());

        try {
            if (decision == PolicyDecision.ALLOW) {
                TokenResponse tokens = authService.issueTokens(userId);
                eventPublisher.publishLoginSuccess(userId, riskResult.score(), riskResult.level().name(), ipAddress);
                return LoginVerifyResponse.builder()
                        .action("ALLOW")
                        .accessToken(tokens.getAccessToken())
                        .refreshToken(tokens.getRefreshToken())
                        .expiresIn(tokens.getExpiresIn())
                        .tokenType(tokens.getTokenType())
                        .userId(userId)
                        .riskLevel(riskResult.level().name())
                        .build();
            } else if (decision == PolicyDecision.STEP_UP) {
                String mfaToken = totpService.generateChallenge(userId);
                eventPublisher.publishMfaTriggered(userId, riskResult.score(), riskResult.level().name());
                return LoginVerifyResponse.builder()
                        .action("STEP_UP")
                        .mfaToken(mfaToken)
                        .riskLevel(riskResult.level().name())
                        .message("MFA verification required")
                        .build();
            } else {
                throw new PolicyBlockException(riskResult.factors());
            }
        } catch (PolicyBlockException e) {
            history.setSuccess(false);
            loginHistoryRepository.save(history);
            eventPublisher.publishPolicyBlock(userId, riskResult.score(), riskResult.level().name(), riskResult.factors());
            throw e;
        } finally {
            MDC.remove("userId");
            MDC.remove("riskLevel");
            MDC.remove("policyDecision");
        }
    }

    private LoginHistory persistLoginHistory(User user, String ipAddress, String deviceFingerprint,
            boolean success, int riskScore, RiskLevel riskLevel,
            GeoLookupService.GeoLocation geo) {
        LoginHistory history = new LoginHistory();
        history.setUserId(user.getId());
        history.setIpAddress(ipAddress);
        history.setDeviceFingerprint(deviceFingerprint);
        history.setSuccess(success);
        history.setRiskScore(riskScore);
        history.setRiskLevel(riskLevel != null ? riskLevel.name() : null);
        if (geo != null) {
            history.setCountryCode(geo.countryCode());
            history.setCity(geo.city());
            history.setLatitude(geo.latitude());
            history.setLongitude(geo.longitude());
        }
        return loginHistoryRepository.save(history);
    }
}
