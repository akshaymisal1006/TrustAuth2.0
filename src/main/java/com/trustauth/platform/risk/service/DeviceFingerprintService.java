package com.trustauth.platform.risk.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_27_RISK_P4_DEVICE_FINGERPRINT.md
@Service
@Slf4j
public class DeviceFingerprintService {

    public String compute(String userAgent, String acceptLanguage,
                          String acceptEncoding, String ipAddress) {
        String ua  = normalize(userAgent);
        String al  = normalize(acceptLanguage);
        String ae  = normalize(acceptEncoding);
        String sub = ipSubnet(ipAddress);

        String raw = ua + "|" + al + "|" + ae + "|" + sub;
        return sha256(raw);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private String ipSubnet(String ip) {
        if (ip == null) return "";
        String[] parts = ip.split("\\.");
        if (parts.length == 4) {
            return parts[0] + "." + parts[1] + "." + parts[2];
        }
        return "";
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
