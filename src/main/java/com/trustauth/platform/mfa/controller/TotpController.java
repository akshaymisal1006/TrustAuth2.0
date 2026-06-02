package com.trustauth.platform.mfa.controller;

import com.trustauth.platform.auth.dto.TokenResponse;
import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.mfa.dto.TotpSetupResponse;
import com.trustauth.platform.mfa.dto.TotpStatusResponse;
import com.trustauth.platform.mfa.dto.TotpVerifyRequest;
import com.trustauth.platform.mfa.dto.TotpVerifySetupRequest;
import com.trustauth.platform.mfa.entity.TotpSecret;
import com.trustauth.platform.mfa.exception.TotpVerificationException;
import com.trustauth.platform.mfa.repository.TotpSecretRepository;
import com.trustauth.platform.mfa.service.TotpService;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@RestController
@RequestMapping("/api/v1/mfa/totp")
@RequiredArgsConstructor
public class TotpController {

    private final TotpService totpService;
    private final AuthService authService;
    private final AuthEventPublisher eventPublisher;
    private final TotpSecretRepository totpSecretRepository;
    private final UserService userService;

    @PostMapping("/setup")
    public ResponseEntity<TotpSetupResponse> setup(@AuthenticationPrincipal UUID userId) {
        User user = userService.getById(userId);
        return ResponseEntity.ok(totpService.setup(userId, user.getUsername()));
    }

    @PostMapping("/verify-setup")
    public ResponseEntity<Void> verifySetup(
            @AuthenticationPrincipal UUID userId,
            @RequestBody @Valid TotpVerifySetupRequest request) {
        totpService.verifySetup(userId, request.getCode());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/verify")
    public ResponseEntity<TokenResponse> verify(@RequestBody @Valid TotpVerifyRequest request) {
        TotpService.TotpVerifyResult result = totpService.verify(request.getMfaToken(), request.getCode());
        if (result.success()) {
            TokenResponse tokens = authService.issueTokens(result.userId());
            eventPublisher.publishMfaSuccess(result.userId());
            return ResponseEntity.ok(tokens);
        } else {
            eventPublisher.publishMfaFailure(result.userId(), result.attempts());
            throw new TotpVerificationException();
        }
    }

    @DeleteMapping
    public ResponseEntity<Void> unenroll(@AuthenticationPrincipal UUID userId) {
        totpService.unenroll(userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/status")
    public ResponseEntity<TotpStatusResponse> status(@AuthenticationPrincipal UUID userId) {
        Optional<TotpSecret> secret = totpSecretRepository.findByUserId(userId);
        if (secret.isPresent()) {
            return ResponseEntity.ok(TotpStatusResponse.builder()
                    .enabled(secret.get().isEnabled())
                    .verifiedAt(secret.get().getVerifiedAt())
                    .build());
        } else {
            return ResponseEntity.ok(TotpStatusResponse.builder()
                    .enabled(false)
                    .build());
        }
    }
}
