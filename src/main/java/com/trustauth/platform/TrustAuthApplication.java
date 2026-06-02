package com.trustauth.platform;

/**
 * TrustAuth Platform — Main Application Entry Point
 * Modular monolith: FIDO2 + Adaptive Risk + Policy + JWT + TOTP MFA
 */
// TrustAuth | Entry point
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TrustAuthApplication {
    public static void main(String[] args) {
        SpringApplication.run(TrustAuthApplication.class, args);
    }
}
