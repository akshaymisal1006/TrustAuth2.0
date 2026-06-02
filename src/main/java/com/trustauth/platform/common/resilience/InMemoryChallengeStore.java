package com.trustauth.platform.common.resilience;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

// TrustAuth | Module: common.resilience | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_12_RESILIENCE.md
@Component
@Slf4j
public class InMemoryChallengeStore {

    private final ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();

    public void put(String key, String value, Duration ttl) {
        store.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    public String get(String key) {
        Entry entry = store.get(key);
        if (entry == null || entry.isExpired()) {
            store.remove(key);
            return null;
        }
        return entry.value;
    }

    public void remove(String key) {
        store.remove(key);
    }

    @Scheduled(fixedRate = 60000)
    public void cleanup() {
        int before = store.size();
        store.entrySet().removeIf(e -> e.getValue().isExpired());
        int after = store.size();
        if (before != after) {
            log.debug("InMemoryChallengeStore cleaned up {} expired entries", before - after);
        }
    }

    private static class Entry {
        final String value;
        final Instant expiresAt;

        Entry(String value, Instant expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }

        boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }
}
