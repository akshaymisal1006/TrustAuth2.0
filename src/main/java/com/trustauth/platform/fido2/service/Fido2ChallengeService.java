package com.trustauth.platform.fido2.service;

import com.trustauth.platform.common.resilience.InMemoryChallengeStore;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

// TrustAuth | Module: fido2 | Phase 2
// Extracted shared challenge storage logic from Fido2RegisterService and Fido2LoginService
// to eliminate ~70 lines of duplicated code.
@Slf4j
@Service
@RequiredArgsConstructor
public class Fido2ChallengeService {

    private final StringRedisTemplate redisTemplate;
    private final InMemoryChallengeStore inMemoryChallengeStore;

    @CircuitBreaker(name = "redis", fallbackMethod = "storeChallengeFallback")
    public void storeChallenge(String key, String value, Duration ttl) {
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    @SuppressWarnings("unused")
    public void storeChallengeFallback(String key, String value, Duration ttl, Exception ex) {
        inMemoryChallengeStore.put(key, value, ttl);
    }

    @CircuitBreaker(name = "redis", fallbackMethod = "getAndDeleteChallengeFallback")
    public String getAndDeleteChallenge(String key) {
        String val = redisTemplate.opsForValue().getAndDelete(key);
        inMemoryChallengeStore.remove(key);
        return val;
    }

    @SuppressWarnings("unused")
    public String getAndDeleteChallengeFallback(String key, Exception ex) {
        String val = inMemoryChallengeStore.get(key);
        inMemoryChallengeStore.remove(key);
        return val;
    }

    @CircuitBreaker(name = "redis", fallbackMethod = "deleteChallengeFallback")
    public void deleteChallenge(String key) {
        redisTemplate.delete(key);
        inMemoryChallengeStore.remove(key);
    }

    @SuppressWarnings("unused")
    public void deleteChallengeFallback(String key, Exception ex) {
        inMemoryChallengeStore.remove(key);
    }
}
