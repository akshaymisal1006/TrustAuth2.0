package com.trustauth.platform.fido2.service;

import com.trustauth.platform.common.tenant.TenantKeyPrefix;
import com.trustauth.platform.fido2.config.Fido2Properties;
import com.trustauth.platform.fido2.config.TenantRelyingPartyResolver;
import com.trustauth.platform.fido2.dto.RegisterOptionsRequest;
import com.trustauth.platform.fido2.dto.RegisterOptionsResponse;
import com.trustauth.platform.fido2.dto.RegisterVerifyRequest;
import com.trustauth.platform.fido2.dto.RegisterVerifyResponse;
import com.trustauth.platform.fido2.entity.Fido2Credential;
import com.trustauth.platform.fido2.exception.Fido2ChallengeExpiredException;
import com.trustauth.platform.fido2.exception.Fido2VerificationException;
import com.trustauth.platform.fido2.repository.Fido2CredentialRepository;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.exception.UserNotFoundException;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.user.service.UserService;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.AuthenticatorTransport;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.Challenge;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Service
@RequiredArgsConstructor
@Slf4j
public class Fido2RegisterService {

    private final UserService userService;
    private final Fido2CredentialRepository fido2CredentialRepository;
    private final Fido2ChallengeService fido2ChallengeService;
    private final Fido2Properties fido2Properties;
    private final TenantRelyingPartyResolver rpResolver;
    private final WebAuthnManager webAuthnManager;
    private final AuthEventPublisher eventPublisher;
    private final ObjectConverter objectConverter = new ObjectConverter();

    @Value("${trustauth.demo.auto-create-users:false}")
    private boolean autoCreateUsers;

    @Transactional
    public RegisterOptionsResponse generateOptions(RegisterOptionsRequest request) {
        User user;
        try {
            user = userService.getByUsername(request.getUsername());
        } catch (UserNotFoundException e) {
            if (autoCreateUsers) {
                user = userService.createUser(request.getUsername(), request.getUsername() + "@example.com");
            } else {
                throw e;
            }
        }

        byte[] challengeBytes = new byte[32];
        new SecureRandom().nextBytes(challengeBytes);
        Challenge challenge = new DefaultChallenge(challengeBytes);

        String challengeId = UUID.randomUUID().toString();
        fido2ChallengeService.storeChallenge(
                TenantKeyPrefix.key("fido2", "challenge", challengeId),
                user.getId().toString() + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(challengeBytes),
                Duration.ofMinutes(fido2Properties.getChallengeTtlMinutes())
        );

        boolean isPasskeyMode = !"security-key".equals(request.getMode());

        Map<String, Object> authenticatorSelection;
        if (isPasskeyMode) {
            authenticatorSelection = Map.of(
                    "userVerification", "required",
                    "residentKey", "required",
                    "authenticatorAttachment", "platform"
            );
        } else {
            authenticatorSelection = Map.of(
                    "userVerification", "preferred",
                    "residentKey", "discouraged",
                    "authenticatorAttachment", "cross-platform"
            );
        }

        return RegisterOptionsResponse.builder()
                .challengeId(challengeId)
                .rpId(rpResolver.getRpId())
                .rpName(rpResolver.getRpName())
                .userId(Base64.getUrlEncoder().withoutPadding().encodeToString(user.getId().toString().getBytes()))
                .username(user.getUsername())
                .challenge(Base64.getUrlEncoder().withoutPadding().encodeToString(challengeBytes))
                .timeout(60000)
                .attestation("none")
                .authenticatorSelection(authenticatorSelection)
                .extensions(Map.of("credProps", true))
                .build();
    }

    @Transactional
    public RegisterVerifyResponse verifyAttestation(RegisterVerifyRequest request) {
        String redisVal = fido2ChallengeService.getAndDeleteChallenge(TenantKeyPrefix.key("fido2", "challenge", request.getChallengeId()));
        if (redisVal == null) {
            throw new Fido2ChallengeExpiredException();
        }

        String[] parts = redisVal.split(":");
        UUID userId = UUID.fromString(parts[0]);
        byte[] challengeBytes = Base64.getUrlDecoder().decode(parts[1]);

        User user = userService.getById(userId);

        byte[] clientDataJSON = Base64.getUrlDecoder().decode(request.getResponse().getClientDataJSON());
        byte[] attestationObject = Base64.getUrlDecoder().decode(request.getResponse().getAttestationObject());

        Origin origin = new Origin(rpResolver.getAllowedOrigins().iterator().next());
        String rpId = rpResolver.getRpId();

        ServerProperty serverProperty = new ServerProperty(
                origin,
                rpId,
                new DefaultChallenge(challengeBytes),
                null
        );

        RegistrationRequest registrationRequest = new RegistrationRequest(
                attestationObject,
                clientDataJSON
        );

        RegistrationParameters registrationParameters = new RegistrationParameters(
                serverProperty,
                null,
                false,
                false
        );

        RegistrationData registrationData;
        try {
            registrationData = webAuthnManager.parse(registrationRequest);
            webAuthnManager.validate(registrationData, registrationParameters);
        } catch (com.webauthn4j.validator.exception.ValidationException e) {
            throw new Fido2VerificationException("Attestation verification failed: " + e.getMessage());
        }

        AttestationObject attestation = registrationData.getAttestationObject();
        AttestedCredentialData credData = attestation.getAuthenticatorData().getAttestedCredentialData();

        if (fido2CredentialRepository.existsByCredentialId(credData.getCredentialId())) {
            throw new Fido2VerificationException("Credential ID already registered");
        }

        Fido2Credential credential = new Fido2Credential();
        credential.setUser(user);
        credential.setCredentialId(credData.getCredentialId());
        try {
            credential.setPublicKey(Base64.getEncoder().encodeToString(
                    objectConverter.getCborConverter().writeValueAsBytes(credData.getCOSEKey())
            ));
        } catch (Exception e) {
            throw new Fido2VerificationException("Failed to serialize public key for credential registration: " + e.getMessage());
        }
        credential.setSignCount(attestation.getAuthenticatorData().getSignCount());
        credential.setAaguid(credData.getAaguid().toString());

        List<String> transports = extractTransports(registrationData);
        credential.setTransports(transports != null ? transports.toString() : null);

        boolean isPasskey = isDiscoverableCredential(registrationData);
        credential.setPasskey(isPasskey);

        credential.setDeviceName(request.getDeviceName() != null
                ? request.getDeviceName() : "Security Key");

        credential.setRevoked(false);

        fido2CredentialRepository.save(credential);

        eventPublisher.publishFido2CredentialRegistered(
                userId.toString(),
                Base64.getUrlEncoder().withoutPadding().encodeToString(credential.getCredentialId()));

        return RegisterVerifyResponse.builder()
                .userId(userId)
                .credentialId(Base64.getUrlEncoder().withoutPadding().encodeToString(credential.getCredentialId()))
                .message("Credential registered successfully")
                .build();
    }

    private List<String> extractTransports(RegistrationData data) {
        try {
            Set<AuthenticatorTransport> transports = data.getTransports();
            if (transports != null) {
                return transports.stream().map(AuthenticatorTransport::getValue).collect(Collectors.toList());
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isDiscoverableCredential(RegistrationData data) {
        try {
            var extensions = data.getClientExtensions();
            if (extensions != null && extensions.getCredProps() != null) {
                return Boolean.TRUE.equals(extensions.getCredProps().getRk());
            }
        } catch (Exception ignored) {}
        return false;
    }

}
