package com.trustauth.platform.risk.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for DeviceFingerprintService — validates deterministic hashing,
 * header sensitivity, and null-safety.
 */
class DeviceFingerprintServiceTest {

    private final DeviceFingerprintService service = new DeviceFingerprintService();

    @Test
    @DisplayName("Same headers produce the same fingerprint hash")
    void sameHeaders_sameFingerprint() {
        String fp1 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        String fp2 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        assertThat(fp1).isEqualTo(fp2);
    }

    @Test
    @DisplayName("Different User-Agent produces different fingerprint")
    void differentUserAgent_differentFingerprint() {
        String fp1 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        String fp2 = service.compute("Chrome/120.0", "en-US", "gzip", "192.168.1.100");
        assertThat(fp1).isNotEqualTo(fp2);
    }

    @Test
    @DisplayName("Null or missing headers are handled gracefully (no NPE)")
    void nullHeaders_noNpe() {
        String fp = service.compute(null, null, null, null);
        assertThat(fp).isNotNull();
        assertThat(fp).hasSize(64);
    }

    @Test
    @DisplayName("Fingerprint is a valid SHA-256 hex string (64 characters)")
    void fingerprintIsSha256Hex() {
        String fp = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        assertThat(fp).hasSize(64);
        assertThat(fp).matches("^[0-9a-f]+$");
    }

    @Test
    @DisplayName("Different IP in same subnet produces same fingerprint")
    void sameSubnet_sameFingerprint() {
        String fp1 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        String fp2 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.200");
        assertThat(fp1).isEqualTo(fp2);
    }

    @Test
    @DisplayName("Different subnet produces different fingerprint")
    void differentSubnet_differentFingerprint() {
        String fp1 = service.compute("Mozilla/5.0", "en-US", "gzip", "192.168.1.100");
        String fp2 = service.compute("Mozilla/5.0", "en-US", "gzip", "10.0.0.100");
        assertThat(fp1).isNotEqualTo(fp2);
    }
}
