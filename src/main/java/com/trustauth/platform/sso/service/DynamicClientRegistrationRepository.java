package com.trustauth.platform.sso.service;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.sso.entity.TenantSsoConfig;
import com.trustauth.platform.sso.repository.TenantSsoConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DynamicClientRegistrationRepository implements ClientRegistrationRepository {

    private final TenantSsoConfigRepository ssoConfigRepository;

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        String[] parts = registrationId.split(":", 2);
        if (parts.length < 2) return null;

        String tenantId = parts[0];
        String provider = parts[1];

        return ssoConfigRepository.findByTenantIdAndProviderAndEnabledTrue(tenantId, provider)
                .map(config -> buildRegistration(registrationId, config))
                .orElse(null);
    }

    private ClientRegistration buildRegistration(String registrationId, TenantSsoConfig config) {
        ClientRegistration.Builder builder = switch (config.getProvider()) {
            case "google" -> ClientRegistration.withRegistrationId(registrationId)
                    .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                    .tokenUri("https://oauth2.googleapis.com/token")
                    .userInfoUri("https://openidconnect.googleapis.com/v1/userinfo")
                    .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                    .issuerUri("https://accounts.google.com")
                    .userNameAttributeName(IdTokenClaimNames.SUB);

            case "microsoft" -> ClientRegistration.withRegistrationId(registrationId)
                    .authorizationUri("https://login.microsoftonline.com/common/oauth2/v2.0/authorize")
                    .tokenUri("https://login.microsoftonline.com/common/oauth2/v2.0/token")
                    .jwkSetUri("https://login.microsoftonline.com/common/discovery/v2.0/keys")
                    .userInfoUri("https://graph.microsoft.com/oidc/userinfo")
                    .userNameAttributeName(IdTokenClaimNames.SUB);

            case "github" -> ClientRegistration.withRegistrationId(registrationId)
                    .authorizationUri("https://github.com/login/oauth/authorize")
                    .tokenUri("https://github.com/login/oauth/access_token")
                    .userInfoUri("https://api.github.com/user")
                    .userNameAttributeName("login");

            default -> {
                if (config.getIssuerUri() == null) throw new IllegalStateException(
                        "issuerUri required for provider: " + config.getProvider());
                yield ClientRegistration.withRegistrationId(registrationId)
                        .issuerUri(config.getIssuerUri())
                        .userNameAttributeName(IdTokenClaimNames.SUB);
            }
        };

        return builder
                .clientId(config.getClientId())
                .clientSecret(config.getClientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid", "email", "profile")
                .clientName(config.getProvider())
                .build();
    }
}
