package com.trustauth.platform.sso.service;

import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.sso.entity.TenantSsoConfig;
import com.trustauth.platform.sso.repository.TenantSsoConfigRepository;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.repository.UserRepository;
import com.trustauth.platform.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class SsoService {

    private final UserRepository userRepository;
    private final UserService userService;
    private final AuthService authService;
    private final TenantSsoConfigRepository ssoConfigRepository;

    public record SsoResult(
        String action,
        String setupToken,
        String email,
        String username
    ) {}

    public SsoResult handleCallback(OAuth2User oauth2User, String tenantId, String provider) {
        String email = oauth2User.getAttribute("email");
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("Email not available from SSO provider");
        }
        String name = oauth2User.getAttribute("name");
        if (name == null || name.isBlank()) {
            name = email;
        }

        validateDomain(email, tenantId, provider);

        Optional<User> existingUser = userRepository.findByEmail(email);

        if (existingUser.isEmpty()) {
            String username = sanitizeUsername(name);
            User newUser = userService.createUser(username, email);
            String setupToken = authService.issueSetupToken(newUser.getId());
            log.info("New SSO user created via {} userId={} tenantId={}", provider, newUser.getId(), tenantId);
            return new SsoResult("REGISTRATION_REQUIRED", setupToken, email, username);
        }

        User user = existingUser.get();
        log.info("Existing SSO user via {} userId={} tenantId={}", provider, user.getId(), tenantId);
        return new SsoResult("FIDO2_REQUIRED", null, email, user.getUsername());
    }

    private void validateDomain(String email, String tenantId, String provider) {
        ssoConfigRepository.findByTenantIdAndProviderAndEnabledTrue(tenantId, provider)
                .ifPresent(config -> {
                    if (config.getAllowedDomains() != null) {
                        String domain = email.substring(email.indexOf('@') + 1);
                        boolean allowed = java.util.Arrays.stream(
                                        config.getAllowedDomains().split(","))
                                .map(String::trim)
                                .anyMatch(d -> d.equalsIgnoreCase(domain));
                        if (!allowed) {
                            throw new SecurityException("Email domain not permitted for SSO: " + domain);
                        }
                    }
                });
    }

    private String sanitizeUsername(String name) {
        return name.toLowerCase().replaceAll("[^a-z0-9._-]", ".").replaceAll("\\.+", ".");
    }
}
