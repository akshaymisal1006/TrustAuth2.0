package com.trustauth.platform.sso.controller;

import com.trustauth.platform.sso.service.SsoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/sso")
@RequiredArgsConstructor
public class SsoController {

    private final SsoService ssoService;

    @GetMapping("/login/{tenantId}/{provider}")
    public ResponseEntity<Map<String, String>> getSsoLoginUrl(
            @PathVariable String tenantId,
            @PathVariable String provider) {
        String registrationId = tenantId + ":" + provider;
        String loginUrl = "/oauth2/authorization/" + registrationId;
        return ResponseEntity.ok(Map.of("loginUrl", loginUrl));
    }

    @GetMapping("/callback")
    public ResponseEntity<Map<String, Object>> handleCallback(
            @AuthenticationPrincipal OAuth2User oauth2User,
            Authentication authentication) {

        OAuth2AuthenticationToken oauthToken = (OAuth2AuthenticationToken) authentication;
        String registrationId = oauthToken.getAuthorizedClientRegistrationId();
        String[] parts = registrationId.split(":", 2);
        String tenantId = parts[0];
        String provider = parts.length > 1 ? parts[1] : "";

        SsoService.SsoResult result = ssoService.handleCallback(oauth2User, tenantId, provider);

        return ResponseEntity.ok(Map.of(
                "action", result.action(),
                "email", result.email(),
                "username", result.username(),
                "setupToken", result.setupToken() != null ? result.setupToken() : ""
        ));
    }
}
