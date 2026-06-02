package com.trustauth.platform.magiclink.service;

import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for MagicLinkService — validates token generation,
 * Redis storage, verification, expiration handling, and email dispatch.
 */
@ExtendWith(MockitoExtension.class)
class MagicLinkServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private EmailService emailService;

    @Mock
    private AuthService authService;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private MagicLinkService magicLinkService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        user.setEmail("test@example.com");
        user.setUsername("testuser");

        // MagicLinkService uses opsForValue() directly
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    @DisplayName("Generate link stores token in Redis with 15-min TTL")
    void sendMagicLink_storesTokenWithTtl() {
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));

        magicLinkService.sendMagicLink("test@example.com");

        verify(valueOperations).set(
                argThat(key -> key.startsWith("magic:link:")),
                eq(user.getId() + ":test@example.com:system"),
                eq(Duration.ofMinutes(15))
        );
        verify(emailService).sendMagicLink(eq("test@example.com"), eq("testuser"), anyString(), eq(15L));
    }

    @Test
    @DisplayName("Valid token returns user ID and invalidates token (one-use only)")
    void verifyToken_validToken_returnsUserIdAndDeletes() {
        String token = "valid-token-123";
        String redisValue = user.getId() + ":test@example.com:system";
        when(valueOperations.getAndDelete("magic:link:" + token)).thenReturn(redisValue);
        when(authService.issueSetupToken(user.getId())).thenReturn("setup-token-xyz");

        String result = magicLinkService.verifyToken(token);

        assertThat(result).isEqualTo("setup-token-xyz");
        verify(valueOperations).getAndDelete("magic:link:" + token);
    }

    @Test
    @DisplayName("Expired or missing token throws IllegalArgumentException")
    void verifyToken_missingToken_throwsException() {
        String token = "expired-token-456";
        when(valueOperations.getAndDelete("magic:link:" + token)).thenReturn(null);

        assertThatThrownBy(() -> magicLinkService.verifyToken(token))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Magic link is invalid or has expired");
    }

    @Test
    @DisplayName("Email is sent via EmailService when generating link")
    void sendMagicLink_sendsEmail() {
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));

        magicLinkService.sendMagicLink("test@example.com");

        verify(emailService).sendMagicLink(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("Unknown email does not send email or store token")
    void sendMagicLink_unknownEmail_noOp() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        magicLinkService.sendMagicLink("unknown@example.com");

        verifyNoInteractions(emailService);
        verify(valueOperations, never()).set(anyString(), anyString(), any(Duration.class));
    }
}
