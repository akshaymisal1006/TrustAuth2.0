package com.trustauth.platform.integration;

import com.trustauth.platform.common.config.RateLimitConfig;
import com.trustauth.platform.common.filter.RateLimitFilter;
import com.trustauth.platform.event.service.AuthEventPublisher;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * TrustAuth | Module: integration | Phase 7
 * Tool: Kimi K2.6 | Spec: TECH_SPEC_30_RATE_LIMITING.md
 *
 * Component integration test for Bucket4j Redis-backed rate limiting.
 * Uses the real Redis container started by docker-compose (localhost:6379)
 * but instantiates the filter manually to avoid full Spring context issues.
 */
class RateLimitFilterRedisIT {

    private static RedisClient redisClient;
    private static ProxyManager<byte[]> proxyManager;

    @Mock
    private AuthEventPublisher eventPublisher;

    @Mock
    private FilterChain filterChain;

    private RateLimitFilter rateLimitFilter;
    private RateLimitConfig rateLimitConfig;
    private AutoCloseable mocks;

    @BeforeAll
    static void startRedis() {
        RedisURI uri = RedisURI.builder()
                .withHost("localhost")
                .withPort(6379)
                .withPassword("trustauth-redis".toCharArray())
                .build();
        redisClient = RedisClient.create(uri);
        proxyManager = io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager
                .builderFor(redisClient)
                .build();
    }

    @AfterAll
    static void stopRedis() {
        if (redisClient != null) {
            redisClient.shutdown();
        }
    }

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);

        rateLimitConfig = new RateLimitConfig();
        rateLimitConfig.setAuth(new RateLimitConfig.BucketConfig(10, 10, 60));
        rateLimitConfig.setApi(new RateLimitConfig.BucketConfig(100, 100, 60));
        rateLimitConfig.setAdmin(new RateLimitConfig.BucketConfig(50, 50, 60));

        rateLimitFilter = new RateLimitFilter(proxyManager, rateLimitConfig, eventPublisher);
    }

    @Test
    @DisplayName("Auth endpoint: 10 requests OK, 11th returns 429 with Retry-After")
    void authEndpoint_10requestsOk_11thReturns429() throws ServletException, IOException {
        String path = "/api/v1/fido2/login/options";
        String ip = "192.168.1.100";

        // 1st-10th should pass
        for (int i = 1; i <= 10; i++) {
            MockHttpServletRequest request = createRequest(path, ip);
            MockHttpServletResponse response = new MockHttpServletResponse();
            rateLimitFilter.doFilter(request, response, filterChain);
            assertThat(response.getStatus())
                    .as("Request %d should pass rate limit", i)
                    .isEqualTo(200); // filterChain.doFilter sets 200 by default in mock
            verify(filterChain, times(i)).doFilter(any(), any());
        }

        // 11th should be rate limited
        MockHttpServletRequest blockedReq = createRequest(path, ip);
        MockHttpServletResponse blockedResp = new MockHttpServletResponse();
        rateLimitFilter.doFilter(blockedReq, blockedResp, filterChain);

        assertThat(blockedResp.getStatus()).isEqualTo(429);
        assertThat(blockedResp.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedResp.getContentAsString()).contains("rate_limit_exceeded");
        verify(eventPublisher).publishRateLimitViolated(ip, null, path);
    }

    @Test
    @DisplayName("Two different IPs have independent buckets")
    void differentIps_independentBuckets() throws ServletException, IOException {
        String path = "/api/v1/auth/refresh";

        // Exhaust bucket for IP-A
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest req = createRequest(path, "10.0.0.1");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            rateLimitFilter.doFilter(req, resp, filterChain);
        }

        // IP-A blocked
        MockHttpServletRequest reqA = createRequest(path, "10.0.0.1");
        MockHttpServletResponse respA = new MockHttpServletResponse();
        rateLimitFilter.doFilter(reqA, respA, filterChain);
        assertThat(respA.getStatus()).isEqualTo(429);

        // IP-B should still work
        MockHttpServletRequest reqB = createRequest(path, "10.0.0.2");
        MockHttpServletResponse respB = new MockHttpServletResponse();
        rateLimitFilter.doFilter(reqB, respB, filterChain);
        assertThat(respB.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Different endpoint groups have independent limits")
    void endpointGroups_independentLimits() throws ServletException, IOException {
        String authPath = "/api/v1/auth/refresh";
        String apiPath = "/api/v1/users/register";
        String ip = "192.168.1.200";

        // Exhaust auth bucket (10 tokens)
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest req = createRequest(authPath, ip);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            rateLimitFilter.doFilter(req, resp, filterChain);
            assertThat(resp.getStatus()).isEqualTo(200);
        }

        // Auth blocked
        MockHttpServletRequest authReq = createRequest(authPath, ip);
        MockHttpServletResponse authResp = new MockHttpServletResponse();
        rateLimitFilter.doFilter(authReq, authResp, filterChain);
        assertThat(authResp.getStatus()).isEqualTo(429);

        // API endpoint (different group, 100 capacity) should still work
        MockHttpServletRequest apiReq = createRequest(apiPath, ip);
        MockHttpServletResponse apiResp = new MockHttpServletResponse();
        rateLimitFilter.doFilter(apiReq, apiResp, filterChain);
        assertThat(apiResp.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Actuator paths are excluded from rate limiting")
    void actuatorPaths_excluded() throws ServletException, IOException {
        MockHttpServletRequest req = createRequest("/actuator/health", "192.168.1.1");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        rateLimitFilter.doFilter(req, resp, filterChain);
        assertThat(resp.getStatus()).isEqualTo(200);
        verifyNoMoreInteractions(eventPublisher);
    }

    private MockHttpServletRequest createRequest(String path, String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        request.setRemoteAddr(remoteAddr);
        return request;
    }
}
