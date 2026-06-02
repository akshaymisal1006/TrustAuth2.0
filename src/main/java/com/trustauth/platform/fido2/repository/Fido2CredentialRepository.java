package com.trustauth.platform.fido2.repository;

import com.trustauth.platform.fido2.entity.Fido2Credential;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Repository
public interface Fido2CredentialRepository extends JpaRepository<Fido2Credential, UUID> {

    // Find all non-revoked credentials for a user
    // Used by: Fido2LoginService to build allowCredentials list
    List<Fido2Credential> findByUserIdAndIsRevokedFalse(UUID userId);

    // Find credential by raw credentialId bytes
    // Used by: Fido2LoginService to load credential for assertion verification
    Optional<Fido2Credential> findByCredentialId(byte[] credentialId);

    // Find non-revoked credential by raw credentialId bytes
    // Used by: Fido2LoginService to prevent use of revoked credentials
    Optional<Fido2Credential> findByCredentialIdAndIsRevokedFalse(byte[] credentialId);

    // Check if user already has a credential (MVP: one per user)
    boolean existsByUserId(UUID userId);

    // Check if user has at least one non-revoked credential
    // Used by: TotpService.setup() to enforce FIDO2 prerequisite (ADR-013)
    boolean existsByUserIdAndIsRevokedFalse(UUID userId);

    // Check if a credential ID already exists
    // Used by: Fido2RegisterService to prevent duplicate credential registration
    boolean existsByCredentialId(byte[] credentialId);

    // Check if user already has a credential with this device name
    // Used by: credential management UI to prevent duplicate labels
    boolean existsByUserIdAndDeviceName(UUID userId, String deviceName);
}
