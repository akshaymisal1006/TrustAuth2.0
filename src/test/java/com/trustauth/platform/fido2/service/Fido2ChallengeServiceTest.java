package com.trustauth.platform.fido2.service;

import com.trustauth.platform.common.resilience.InMemoryChallengeStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class Fido2ChallengeServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private InMemoryChallengeStore inMemoryStore;

    @InjectMocks
    private Fido2ChallengeService challengeService;

    private static final String KEY = "challenge:123";
    private static final String VALUE = "base64-challenge";
    private static final Duration TTL = Duration.ofMinutes(5);

    @Test
    @DisplayName("storeChallenge delegates to Redis")
    void storeChallenge() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        challengeService.storeChallenge(KEY, VALUE, TTL);

        verify(valueOperations).set(KEY, VALUE, TTL);
    }

    @Test
    @DisplayName("storeChallengeFallback uses InMemoryStore")
    void storeChallengeFallback() {
        challengeService.storeChallengeFallback(KEY, VALUE, TTL, new RuntimeException("Redis down"));

        verify(inMemoryStore).put(KEY, VALUE, TTL);
    }

    @Test
    @DisplayName("getAndDeleteChallenge gets from Redis and removes from InMemoryStore")
    void getAndDeleteChallenge() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.getAndDelete(KEY)).thenReturn(VALUE);

        String result = challengeService.getAndDeleteChallenge(KEY);

        assertThat(result).isEqualTo(VALUE);
        verify(inMemoryStore).remove(KEY);
    }

    @Test
    @DisplayName("getAndDeleteChallengeFallback gets from InMemoryStore and removes")
    void getAndDeleteChallengeFallback() {
        when(inMemoryStore.get(KEY)).thenReturn(VALUE);

        String result = challengeService.getAndDeleteChallengeFallback(KEY, new RuntimeException("Redis down"));

        assertThat(result).isEqualTo(VALUE);
        verify(inMemoryStore).remove(KEY);
    }

    @Test
    @DisplayName("deleteChallenge delegates to Redis and InMemoryStore")
    void deleteChallenge() {
        challengeService.deleteChallenge(KEY);

        verify(redisTemplate).delete(KEY);
        verify(inMemoryStore).remove(KEY);
    }

    @Test
    @DisplayName("deleteChallengeFallback removes from InMemoryStore")
    void deleteChallengeFallback() {
        challengeService.deleteChallengeFallback(KEY, new RuntimeException("Redis down"));

        verify(inMemoryStore).remove(KEY);
    }
}
