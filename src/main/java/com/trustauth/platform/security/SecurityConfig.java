package com.trustauth.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.common.dto.ProblemDetail;
import com.trustauth.platform.common.filter.RateLimitFilter;
import com.trustauth.platform.sso.service.DynamicClientRegistrationRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

// TrustAuth | Module: security | Day: 1 + Phase 2 + Phase 3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_03_SECURITY.md + TECH_SPEC_13_SECURITY_HARDENING.md + Phase 3
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final TenantFilter tenantFilter;
    private final CorrelationIdFilter correlationIdFilter;
    private final RateLimitFilter rateLimitFilter;
    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;
    private final DynamicClientRegistrationRepository dynamicClientRegistrationRepository;

    public SecurityConfig(TenantFilter tenantFilter,
                          CorrelationIdFilter correlationIdFilter,
                          RateLimitFilter rateLimitFilter,
                          JwtAuthFilter jwtAuthFilter,
                          ObjectMapper objectMapper,
                          DynamicClientRegistrationRepository dynamicClientRegistrationRepository) {
        this.tenantFilter = tenantFilter;
        this.correlationIdFilter = correlationIdFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.jwtAuthFilter = jwtAuthFilter;
        this.objectMapper = objectMapper;
        this.dynamicClientRegistrationRepository = dynamicClientRegistrationRepository;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        SecurityHeadersConfig.applySecurityHeaders(http);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .httpBasic(AbstractHttpConfigurer::disable)
                .oauth2Login(oauth2 -> oauth2
                        .clientRegistrationRepository(dynamicClientRegistrationRepository)
                        .defaultSuccessUrl("/api/v1/sso/callback", true)
                )
                .addFilterBefore(correlationIdFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(tenantFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/v1/auth/login",
                                "/api/v1/users/register",
                                "/api/v1/fido2/register/options",
                                "/api/v1/fido2/register/verify",
                                "/api/v1/fido2/login/options",
                                "/api/v1/fido2/login/verify",
                                "/api/v1/mfa/totp/verify",
                                "/api/v1/auth/magic-link",
                                "/api/v1/auth/magic-link/verify",
                                "/api/v1/sso/login/**",
                                "/oauth2/**",
                                "/login/oauth2/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/actuator/health",
                                "/actuator/info",
                                "/api/v1/.well-known/jwks.json"
                        ).permitAll()
                        .requestMatchers("/api/v1/tenants/**").hasRole("SUPER_ADMIN")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                    .authenticationEntryPoint((request, response, authException) -> {
                        response.setContentType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE);
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        // write RFC 7807 body
                        ProblemDetail problem = ProblemDetail.of(
                            "https://trustauth.dev/errors/auth/token-missing",
                            "Unauthorized",
                            401,
                            "Authentication required. Please provide a valid Bearer token.",
                            MDC.get("correlationId")
                        );
                        objectMapper.writeValue(response.getWriter(), problem);
                    })
                );
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
