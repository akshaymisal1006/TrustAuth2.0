package com.trustauth.platform.auth.service;

import com.trustauth.platform.auth.dto.LoginRequest;
import com.trustauth.platform.auth.dto.LoginResponse;
import com.trustauth.platform.auth.dto.TokenResponse;
import com.trustauth.platform.user.entity.Role;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.UUID;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Service
@RequiredArgsConstructor
public class AuthService {

    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserService userService;
    private final com.trustauth.platform.auth.config.JwtProperties jwtProperties;

    @Transactional
    public TokenResponse issueTokens(UUID userId) {
        User user = userService.getById(userId);
        String accessToken = jwtService.sign(user.getId(), user.getUsername(), user.getRole().name());
        String refreshToken = refreshTokenService.issue(user.getId());
        return TokenResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtProperties.getAccessTokenTtlMinutes() * 60)
                .tokenType("Bearer")
                .build();
    }

    public TokenResponse issueAccessToken(UUID userId, String refreshToken) {
        User user = userService.getById(userId);
        String accessToken = jwtService.sign(user.getId(), user.getUsername(), user.getRole().name());
        return TokenResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtProperties.getAccessTokenTtlMinutes() * 60)
                .tokenType("Bearer")
                .build();
    }

    /**
     * Issues a short-lived token scoped to FIDO2 registration only.
     * This token: TTL=5min, scope=SETUP_ONLY
     * It is NOT a full access token — it only permits /api/v1/fido2/register/* endpoints.
     */
    public String issueSetupToken(UUID userId) {
        return jwtService.generateToken(userId, Duration.ofMinutes(5), "SETUP_ONLY");
    }

    /**
     * Password-based login for ADMIN / SUPER_ADMIN users.
     * Regular users authenticate via FIDO2; this endpoint is exclusively for the Admin UI.
     */
    @Transactional
    public LoginResponse login(LoginRequest request) {
        // 1. Resolve user — return 401 to avoid username enumeration
        User user = userService.findByUsernameOptional(request.getUsername())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        // 2. Admin-only gate
        if (user.getRole() == Role.USER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin access required");
        }

        // 3. Account lock check
        if (userService.isLocked(user)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account is temporarily locked. Try again later.");
        }

        // 4. Password verification
        if (!userService.checkPassword(user, request.getPassword())) {
            userService.recordFailedAttempt(user.getId(), "unknown");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        // 5. Success — reset failed attempts, issue tokens
        userService.resetFailedAttempts(user.getId());

        String accessToken  = jwtService.sign(user.getId(), user.getUsername(), user.getRole().name());
        String refreshToken = refreshTokenService.issue(user.getId());

        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtProperties.getAccessTokenTtlMinutes() * 60)
                .tokenType("Bearer")
                .username(user.getUsername())
                .tenantId(request.getTenantId())
                .role(user.getRole().name())
                .build();
    }
}
