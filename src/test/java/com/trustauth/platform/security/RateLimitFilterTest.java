package com.trustauth.platform.security;

import com.trustauth.platform.common.config.RateLimitConfig;
import com.trustauth.platform.common.filter.RateLimitFilter;
import com.trustauth.platform.event.service.AuthEventPublisher;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    @Mock
    private ProxyManager<byte[]> bucketProxyManager;

    @Mock
    private AuthEventPublisher eventPublisher;

    @Mock
    @SuppressWarnings("unchecked")
    private RemoteBucketBuilder<byte[]> remoteBucketBuilder;

    @Mock
    private BucketProxy bucket;

    @Mock
    private FilterChain filterChain;

    private RateLimitFilter rateLimitFilter;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        RateLimitConfig rateLimitConfig = new RateLimitConfig();
        rateLimitConfig.setApi(new RateLimitConfig.BucketConfig(100, 100, 60));
        rateLimitConfig.setAuth(new RateLimitConfig.BucketConfig(10, 10, 60));
        rateLimitConfig.setAdmin(new RateLimitConfig.BucketConfig(50, 50, 60));

        rateLimitFilter = new RateLimitFilter(bucketProxyManager, rateLimitConfig, eventPublisher);
    }

    private void stubBucketBuilder() {
        when(bucketProxyManager.builder()).thenReturn(remoteBucketBuilder);
        when(remoteBucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucket);
    }

    @Test
    @DisplayName("Under limit - continues filter chain")
    void underLimit_continuesChain() throws Exception {
        request.setRequestURI("/api/v1/users/register");
        request.setRemoteAddr("192.168.1.1");

        stubBucketBuilder();
        when(bucket.tryConsume(1)).thenReturn(true);

        rateLimitFilter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Over limit - returns 429 and breaks chain")
    void overLimit_returns429() throws Exception {
        request.setRequestURI("/api/v1/fido2/login/verify");
        request.setRemoteAddr("192.168.1.2");

        stubBucketBuilder();
        when(bucket.tryConsume(1)).thenReturn(false);

        rateLimitFilter.doFilter(request, response, filterChain);

        verify(filterChain, never()).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        verify(eventPublisher).publishRateLimitViolated("192.168.1.2", null, "/api/v1/fido2/login/verify");
    }

    @Test
    @DisplayName("X-Forwarded-For header is parsed correctly")
    void usesXForwardedForHeader() throws Exception {
        request.setRequestURI("/api/v1/auth/refresh");
        request.addHeader("X-Forwarded-For", "10.0.0.1, 10.0.0.2");
        request.setRemoteAddr("192.168.1.1");

        stubBucketBuilder();
        when(bucket.tryConsume(1)).thenReturn(true);

        rateLimitFilter.doFilter(request, response, filterChain);

        verify(remoteBucketBuilder).build(eq("10.0.0.1:auth".getBytes(java.nio.charset.StandardCharsets.UTF_8)), any(Supplier.class));
    }

    @Test
    @DisplayName("Actuator paths are excluded from rate limiting")
    void actuatorPaths_excluded() throws Exception {
        request.setRequestURI("/actuator/health");
        request.setRemoteAddr("192.168.1.1");

        rateLimitFilter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(bucketProxyManager);
    }
}
