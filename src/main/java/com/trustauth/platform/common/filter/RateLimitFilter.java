package com.trustauth.platform.common.filter;

import com.trustauth.platform.common.config.RateLimitConfig;
import com.trustauth.platform.event.service.AuthEventPublisher;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;

@Component
@Slf4j
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private final ProxyManager<byte[]> bucketProxyManager;
    private final RateLimitConfig rateLimitConfig;
    private final AuthEventPublisher eventPublisher;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        String ip = getClientIp(request);
        String path = request.getRequestURI();
        byte[] bucketKey = (ip + ":" + bucketGroup(path)).getBytes(StandardCharsets.UTF_8);

        RateLimitConfig.BucketConfig config = resolveConfig(path);
        Supplier<BucketConfiguration> configSupplier = () -> BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(config.getCapacity())
                        .refillGreedy(config.getRefillTokens(),
                                Duration.ofSeconds(config.getRefillPeriodSeconds()))
                        .build())
                .build();

        Bucket bucket = bucketProxyManager.builder().build(bucketKey, configSupplier);

        if (bucket.tryConsume(1)) {
            chain.doFilter(request, response);
        } else {
            long waitSeconds = config.getRefillPeriodSeconds();
            log.warn("Rate limit exceeded: ip={} path={}", ip, path);

            String tenantId = request.getHeader("X-Tenant-ID");
            eventPublisher.publishRateLimitViolated(ip, tenantId, path);

            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(waitSeconds));
            response.setContentType("application/json");
            response.getWriter().write(String.format(
                    "{\"error\":\"rate_limit_exceeded\",\"retryAfterSeconds\":%d}", waitSeconds));
        }
    }

    /** Skip rate limiting for actuator and static resources */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator") || path.startsWith("/static");
    }

    private String bucketGroup(String path) {
        if (path.startsWith("/api/v1/fido2") || path.startsWith("/api/v1/mfa")
                || path.startsWith("/api/v1/auth")) return "auth";
        if (path.startsWith("/api/v1/admin") || path.startsWith("/admin")) return "admin";
        return "api";
    }

    private RateLimitConfig.BucketConfig resolveConfig(String path) {
        String group = bucketGroup(path);
        return switch (group) {
            case "auth"  -> rateLimitConfig.getAuth();
            case "admin" -> rateLimitConfig.getAdmin();
            default      -> rateLimitConfig.getApi();
        };
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
