package com.trustauth.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.auth.service.JwtService;
import com.trustauth.platform.auth.service.JwtBlocklistService;
import com.trustauth.platform.common.dto.ProblemDetail;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.common.tenant.exception.TenantMismatchException;
import io.jsonwebtoken.Claims;
import com.trustauth.platform.auth.exception.TokenExpiredException;
import com.trustauth.platform.auth.exception.TokenInvalidException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

// TrustAuth | Module: security | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_03_SECURITY.md
@Component
@Order(2)
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ERROR_BASE_URL = "https://trustauth.dev/errors/";

    private final JwtService jwtService;
    private final JwtBlocklistService jwtBlocklistService;
    private final ObjectMapper objectMapper;

    public JwtAuthFilter(JwtService jwtService,
                         JwtBlocklistService jwtBlocklistService,
                         ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.jwtBlocklistService = jwtBlocklistService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/v1/auth/login") || path.equals("/api/v1/auth/login/") || path.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String authHeader = request.getHeader(AUTHORIZATION_HEADER);
            if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
                filterChain.doFilter(request, response);
                return;
            }

            String token = authHeader.substring(BEARER_PREFIX.length());
            try {
                Claims claims = jwtService.verify(token);
                
                String tokenTenantId = claims.get("tenant_id", String.class);
                boolean tempTenantSet = false;
                if (TenantContextHolder.getTenantIdOrNull() == null && tokenTenantId != null && !tokenTenantId.isBlank()) {
                    TenantContextHolder.setTenantId(tokenTenantId);
                    tempTenantSet = true;
                }

                try {
                    String jwtId = claims.getId();
                    if (jwtId != null && jwtBlocklistService.isBlocked(jwtId)) {
                        writeUnauthorizedResponse(response, "auth/token-blocked",
                                "The access token has been revoked.");
                        return;
                    }
                } finally {
                    if (tempTenantSet) {
                        TenantContextHolder.clear();
                    }
                }

                if (tokenTenantId == null || tokenTenantId.isBlank()) {
                    writeUnauthorizedResponse(response, "tenant/not-resolved",
                            "Missing tenant_id claim in token.");
                    return;
                }

                String contextTenantId = TenantContextHolder.getTenantIdOrNull();
                if (contextTenantId != null && !contextTenantId.equals(tokenTenantId)) {
                    writeUnauthorizedResponse(response, "tenant/mismatch",
                            "JWT tenant_id does not match X-Tenant-ID header.");
                    return;
                }

                UUID userId = UUID.fromString(claims.get("userId", String.class));
                String username = claims.getSubject();
                String role = claims.get("role", String.class);
                String scope = claims.get("scope", String.class);

                List<GrantedAuthority> authorities = role != null
                        ? List.of(new SimpleGrantedAuthority("ROLE_" + role))
                        : Collections.emptyList();

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userId, null, authorities);
                authentication.setDetails(username);
                SecurityContextHolder.getContext().setAuthentication(authentication);

                if ("SETUP_ONLY".equals(scope)) {
                    String uri = request.getRequestURI();
                    if (!uri.startsWith("/api/v1/fido2/register/")) {
                        writeForbiddenResponse(response, "auth/setup-only-scope",
                                "SETUP_ONLY tokens are restricted to FIDO2 registration endpoints.");
                        return;
                    }
                }
            } catch (TokenExpiredException ex) {
                writeUnauthorizedResponse(response, "auth/token-expired",
                        "The access token has expired. Please refresh your token.");
                return;
            } catch (TokenInvalidException ex) {
                writeUnauthorizedResponse(response, "auth/token-invalid",
                        "The access token is malformed or has an invalid signature.");
                return;
            }

            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void writeUnauthorizedResponse(HttpServletResponse response,
                                           String typeSlug,
                                           String detail)
            throws IOException {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + typeSlug,
                typeSlug.contains("expired") ? "Token Expired" : "Invalid Token",
                401,
                detail,
                correlationId
        );
        response.setStatus(401);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    private void writeForbiddenResponse(HttpServletResponse response,
                                        String typeSlug,
                                        String detail)
            throws IOException {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + typeSlug,
                "Forbidden",
                403,
                detail,
                correlationId
        );
        response.setStatus(403);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
