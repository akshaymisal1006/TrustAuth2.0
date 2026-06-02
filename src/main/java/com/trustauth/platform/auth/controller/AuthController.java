package com.trustauth.platform.auth.controller;

import com.trustauth.platform.auth.dto.LoginRequest;
import com.trustauth.platform.auth.dto.LoginResponse;
import com.trustauth.platform.auth.dto.RefreshRequest;
import com.trustauth.platform.auth.dto.TokenResponse;
import com.trustauth.platform.auth.dto.UserInfoResponse;
import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.auth.service.RefreshTokenService;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Token management and session endpoints")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;
    private final UserService userService;
    private final com.trustauth.platform.event.service.AuthEventPublisher eventPublisher;

    /** Default tenant used when no tenantId is supplied in the login request. */
    private static final String DEFAULT_TENANT = "client_alpha";

    @PostMapping("/login")
    @Operation(summary = "Admin password-based login")
    @ApiResponse(responseCode = "200", description = "Tokens issued")
    @ApiResponse(responseCode = "401", description = "Invalid credentials or account locked")
    @ApiResponse(responseCode = "403", description = "Non-admin user attempted admin login")
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest request) {
        // TenantFilter is bypassed for this path — set tenant context explicitly so
        // UserRepository routes to the correct datasource.
        String tenantId = (request.getTenantId() != null && !request.getTenantId().isBlank())
                ? request.getTenantId().trim().toLowerCase()
                : DEFAULT_TENANT;
        try {
            TenantContextHolder.setTenantId(tenantId);
            // Propagate resolved tenantId back so it appears in the response
            request.setTenantId(tenantId);
            return ResponseEntity.ok(authService.login(request));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh access token")
    @ApiResponse(responseCode = "200", description = "New token pair issued")
    @ApiResponse(responseCode = "401", description = "Refresh token invalid or expired")
    public ResponseEntity<TokenResponse> refresh(@RequestBody @Valid RefreshRequest request) {
        RefreshTokenService.RotateResult result = refreshTokenService.rotate(request.getRefreshToken());
        TokenResponse response = authService.issueAccessToken(result.userId(), result.rawToken());
        eventPublisher.publishTokenRefreshed(result.userId().toString());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout — revoke refresh token")
    @ApiResponse(responseCode = "200", description = "Logged out successfully")
    @ApiResponse(responseCode = "401", description = "Refresh token not found")
    public ResponseEntity<Void> logout(@RequestBody @Valid RefreshRequest request) {
        UUID userId = refreshTokenService.findUserIdByRawToken(request.getRefreshToken());
        refreshTokenService.revoke(request.getRefreshToken());
        eventPublisher.publishTokenRevoked(userId.toString(), "USER_LOGOUT");
        return ResponseEntity.ok().build();
    }

    @GetMapping("/me")
    @Operation(summary = "Get current user info")
    @ApiResponse(responseCode = "200", description = "Current user info")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    public ResponseEntity<UserInfoResponse> me(@AuthenticationPrincipal UUID userId) {
        User user = userService.getById(userId);
        UserInfoResponse response = UserInfoResponse.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .status(user.getStatus().name())
                .build();
        return ResponseEntity.ok(response);
    }
}
