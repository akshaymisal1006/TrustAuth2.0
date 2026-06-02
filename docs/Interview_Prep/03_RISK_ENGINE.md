# TrustAuth 2.0 — Risk Engine & GeoIP Deep Dive
### Interview Preparation | DOC 3 of 9

---

## Table of Contents
1. [Risk Engine Overview](#1-overview)
2. [6 Signals — Exact Code & Weights](#2-six-signals)
3. [GeoLookupService — MaxMind GeoLite2](#3-geolookup)
4. [ImpossibleTravelDetector — Haversine Formula](#4-impossible-travel)
5. [DeviceFingerprintService](#5-device-fingerprint)
6. [RiskLevel & Scoring Formula](#6-riskLevel-scoring)
7. [LoginHistory — What We Store](#7-login-history)
8. [Analysis-Only: ML Scoring, Threat Intelligence](#8-analysis-features)
9. [FAANG/WITCH Interview Q&A — 20 Questions](#9-interview-qa)
10. [Topics to Study](#10-youtube-topics)

---

## 1. Overview

The Risk Engine evaluates **how risky this login attempt is**, independent of whether the
credentials are valid. It runs **after** FIDO2 assertion succeeds — we already know the user
is who they say they are. The question is: *does this login pattern look legitimate?*

```
FIDO2 Assertion ✓
       │
       ▼
RiskEngine.evaluate(userId, ipAddress, deviceFingerprint, geoLocation)
       │
       ▼
RiskResult {
    score: int,           // 0–100, capped at 100
    level: RiskLevel,     // LOW / MEDIUM / HIGH / CRITICAL
    factors: List<String> // explainable reasons (never just a score)
}
       │
       ▼
PolicyEngine.evaluate() → ALLOW / STEP_UP / BLOCK
```

**Key design principle:** Always return `factors[]` alongside the score. A risk score of 75
tells an ops team nothing. `["Impossible travel: 8400km in 20min (25200km/h)", "New device detected"]`
tells them exactly what happened.

---

## 2. Six Signals — Exact Code & Weights

### Signal 1: New Device (+25 points)
```java
if (!loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, deviceFingerprint)) {
    score += 25;
    factors.add("New device detected");
}
```
**What:** Has this device fingerprint ever logged in as this user?  
**Query:** Single indexed query on `(user_id, device_fingerprint)` in `login_history`  
**Rationale:** A new device means we can't verify continuity of possession

### Signal 2: Failed Attempt Velocity (+20 points)
```java
OffsetDateTime tenMinutesAgo = OffsetDateTime.now().minusMinutes(10);
long failedCount = loginHistoryRepository.countFailedAttemptsSince(userId, tenMinutesAgo);
if (failedCount >= 3) {
    score += 20;
    factors.add("Multiple recent failed attempts");
}
```
**What:** ≥3 failed attempts in the last 10 minutes for this user  
**Rationale:** Indicates credential stuffing, brute force, or account sharing gone wrong

### Signal 3: Account Recently Locked (+20 points)
```java
User user = userService.getById(userId);
if (user.getLockedUntil() != null
        && user.getLockedUntil().isAfter(OffsetDateTime.now().minusHours(24))) {
    score += 20;
    factors.add("Account was recently locked");
}
```
**What:** Account was locked within the last 24 hours  
**Rationale:** A recently unlocked account is at elevated risk — the root cause of the lock may not be resolved

### Signal 4: Unusual Hour (+10 points)
```java
int utcHour = OffsetDateTime.now(ZoneOffset.UTC).getHour();
if (utcHour >= 23 || utcHour < 5) {
    score += 10;
    factors.add("Unusual login hour");
}
```
**What:** Login between 23:00–05:00 UTC  
**Rationale:** Low-weight signal — unusual but not uncommon for global users  
**Note:** This is a global UTC check. Tenant-specific business hour policies would be more accurate.

### Signal 5: Geo Mismatch / New Country (+30 points)
```java
if (geo != null && geo.countryCode() != null) {
    List<String> recentCountries = loginHistoryRepository
            .findRecentCountryCodes(userId, PageRequest.of(0, 5));
    if (!recentCountries.isEmpty() && !recentCountries.contains(geo.countryCode())) {
        score += 30;
        factors.add("Login from new country: " + geo.countryCode());
    }
}
```
**What:** Current country code not in the last 5 successful login countries  
**Rationale:** A new country is a strong signal. Edge case: `recentCountries.isEmpty()` (first login) skips this check.

### Signal 6: Impossible Travel (+50 points)
```java
if (geo != null && geo.latitude() != 0.0 && geo.longitude() != 0.0) {
    List<LoginHistory> lastLogins =
            loginHistoryRepository.findLastSuccessfulLoginWithGeo(userId, PageRequest.of(0, 1));
    if (!lastLogins.isEmpty()) {
        ImpossibleTravelDetector.TravelCheck travel =
                travelDetector.check(lastLogin, geo.latitude(), geo.longitude());
        if (travel.impossible()) {
            score += 50;
            factors.add(String.format(
                    "Impossible travel detected: %.0f km in %.0f min (%.0f km/h)",
                    travel.distanceKm(), minutes, travel.speedKmh()));
        }
    }
}
```
**What:** Physical speed from last login location to current location > 900 km/h AND distance > 100 km  
**Threshold logic:** 900 km/h ≈ commercial aircraft speed. If someone crosses this, it's either:
- A VPN/proxy (legitimate — they should use the same location)
- A stolen device or credential (illegitimate)  
**The 100 km minimum prevents false positives** from GeoIP inaccuracies in the same city.

### Score Cap
```java
score = Math.min(score, 100);
```
Maximum score is capped at 100 regardless of how many signals fire.

### Signal Weights Summary

| Signal | Points | Rationale for Weight |
|--------|--------|---------------------|
| New device | +25 | Medium-high. Common for new devices but important |
| Failed velocity | +20 | Medium. Could be genuine user mistake |
| Recently locked | +20 | Medium. Contextual — depends on why it was locked |
| Unusual hour | +10 | Low. Many legitimate global users login at odd hours |
| New country | +30 | High. Strong signal, especially with existing history |
| Impossible travel | +50 | Critical. Near-certain malicious if triggered |

---

## 3. GeoLookupService — MaxMind GeoLite2

### What It Does
Converts an IP address to geographic coordinates and location metadata.

```java
public record GeoLocation(
    String countryCode,  // "IN", "US", "GB"
    String city,         // "Mumbai", "San Francisco"
    double latitude,     // 19.0760
    double longitude     // 72.8777
) {}
```

### How It Works
```java
// Embedded database — no network call, no API key, no latency
DatabaseReader reader = new DatabaseReader
    .Builder(new File(geoipDbPath))
    .build();

InetAddress ip = InetAddress.getByName(ipAddress);
CityResponse response = reader.city(ip);

return new GeoLocation(
    response.getCountry().getIsoCode(),
    response.getCity().getName(),
    response.getLocation().getLatitude(),
    response.getLocation().getLongitude()
);
```

### Why Embedded Database
- **Zero latency:** No HTTP call per login. Database is loaded into memory.
- **No API dependency:** Not dependent on MaxMind's API availability.
- **No API key in production config:** Security simplication.
- **Update strategy:** Monthly download of updated GeoLite2-City.mmdb. Can be automated.

### Accuracy Limitations
- City-level accuracy: ~60-80% for major cities
- Country-level accuracy: ~99%
- Private/VPN IPs: Returns null or 0,0 — we handle this with null checks
- IPv6: Fully supported by GeoLite2

### Interview Talking Point
> "I chose to embed the MaxMind database rather than use their HTTP API. The main reason is
> latency — a MaxMind API call adds 20-100ms to every login. With an embedded database, the
> lookup is sub-millisecond. The trade-off is that the binary is slightly larger and requires
> a periodic update process, but for an auth platform where latency is critical, in-process
> wins."

---

## 4. ImpossibleTravelDetector — Haversine Formula

### The Problem
Given two lat/lon coordinates and a time difference, determine if a human could have physically
traveled that distance in that time.

### Implementation
```java
public record TravelCheck(boolean impossible, double distanceKm, double speedKmh) {}

private static final double EARTH_RADIUS_KM = 6371.0;
private static final double MAX_SPEED_KMH   = 900.0; // commercial aircraft speed

public TravelCheck check(LoginHistory lastLogin, double currentLat, double currentLon) {
    // Guard: if last login has no geo data, can't detect travel
    if (lastLogin.getLatitude() == null || ...) return new TravelCheck(false, 0.0, 0.0);

    double distanceKm = haversine(
        lastLogin.getLatitude(), lastLogin.getLongitude(),
        currentLat, currentLon
    );

    long secondsBetween = Duration.between(lastLogin.getCreatedAt(), OffsetDateTime.now())
        .getSeconds();

    if (secondsBetween <= 0) return new TravelCheck(false, distanceKm, 0.0);

    double speedKmh = distanceKm / (secondsBetween / 3600.0);

    // Must BOTH: speed > 900 km/h AND distance > 100 km
    boolean impossible = speedKmh > MAX_SPEED_KMH && distanceKm > 100.0;
    return new TravelCheck(impossible, distanceKm, speedKmh);
}
```

### Haversine Formula — Explained
The Haversine formula calculates the **great-circle distance** between two points on a sphere
(the shortest path along the surface, not a straight line through the Earth):

```
a = sin²(Δlat/2) + cos(lat1) × cos(lat2) × sin²(Δlon/2)
c = 2 × atan2(√a, √(1-a))
distance = R × c
```
Where R = 6371 km (Earth's mean radius).

```java
private double haversine(double lat1, double lon1, double lat2, double lon2) {
    double dLat = Math.toRadians(lat2 - lat1);
    double dLon = Math.toRadians(lon2 - lon1);
    double a = Math.sin(dLat/2) * Math.sin(dLat/2)
             + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
             * Math.sin(dLon/2) * Math.sin(dLon/2);
    double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1-a));
    return EARTH_RADIUS_KM * c;
}
```

**Interview follow-up:** "Why Haversine and not Euclidean distance?"  
> "Euclidean distance treats lat/lon as flat coordinates, which is accurate only near the equator.
> At higher latitudes, longitude degrees represent shorter distances. Haversine uses spherical
> geometry, giving accurate great-circle distance regardless of location."

### Edge Cases Handled
| Scenario | How We Handle |
|----------|--------------|
| First login (no history) | `lastLogins.isEmpty()` → skip travel check |
| Last login has no geo data | Guard clause → `TravelCheck(false, 0, 0)` |
| Same location (0 km) | `speedKmh` = 0, distance = 0, `impossible = false` |
| Same second (divide by 0) | `secondsBetween <= 0` guard → `TravelCheck(false, dist, 0)` |
| GeoIP inaccuracy (same city, different coords) | 100 km minimum distance requirement |
| VPN switching (40 km difference) | 100 km threshold prevents false positives |

---

## 5. DeviceFingerprintService

### What It Creates
A deterministic, anonymous identifier for a device without cookies or persistent storage.

```java
public String compute(String userAgent, String acceptLanguage,
                      String acceptEncoding, String ipAddress) {
    String raw = userAgent + "|" + acceptLanguage + "|" + acceptEncoding + "|" + ipAddress;
    return DigestUtils.sha256Hex(raw); // Apache Commons Codec
}
```

### Why These 4 Fields
| Field | Stability | Entropy |
|-------|-----------|---------|
| `User-Agent` | Very stable per browser version | High — browser + OS + version |
| `Accept-Language` | Very stable | Medium — locale settings |
| `Accept-Encoding` | Very stable | Low — but differentiates clients |
| `IP Address` | Variable (DHCP, VPN) | Medium |

### Limitations (be honest in interviews)
- **Not unique across private browsing:** Different incognito sessions may share the same fingerprint
- **IP instability:** DHCP lease changes, VPN, mobile networks change the IP → different fingerprint
- **Shared devices:** Multiple users on a library computer share the fingerprint
- **Cookie-based fingerprinting** would be more stable but raises GDPR concerns

**Why we still use it:** As a *risk signal*, false positives are acceptable. The system asks:
"Is this a device we've seen before?" A different fingerprint triggers +25 points — not a block.
A wrong answer just adds to the risk score; the risk engine compensates.

---

## 6. RiskLevel & Scoring Formula

```java
public enum RiskLevel {
    LOW, MEDIUM, HIGH, CRITICAL;

    public static RiskLevel fromScore(int score) {
        if (score <= 30)  return LOW;
        if (score <= 60)  return MEDIUM;
        if (score <= 85)  return HIGH;
        return CRITICAL;
    }
}
```

| Level | Score Range | Default Policy |
|-------|------------|----------------|
| LOW | 0–30 | ALLOW |
| MEDIUM | 31–60 | STEP_UP (TOTP challenge) |
| HIGH | 61–85 | BLOCK |
| CRITICAL | 86–100 | BLOCK (always, regardless of rules) |

**Note:** Policy rules are tenant-configurable. A tenant can set MEDIUM → ALLOW for trusted
internal networks. The risk engine produces the *score* — the policy engine makes the *decision*.

---

## 7. LoginHistory — What We Store

Each login attempt (success or failure) creates a `login_history` record:

| Field | Type | Purpose |
|-------|------|---------|
| `user_id` | UUID | Foreign key to user |
| `ip_address` | VARCHAR | Raw IP for geo lookup |
| `device_fingerprint` | VARCHAR | SHA-256 of device attributes |
| `success` | BOOLEAN | Was authentication successful |
| `risk_score` | INT | Score computed by RiskEngine |
| `risk_level` | VARCHAR | LOW/MEDIUM/HIGH/CRITICAL |
| `country_code` | VARCHAR | ISO country code from GeoIP |
| `city` | VARCHAR | City from GeoIP |
| `latitude` | DOUBLE | For impossible travel calculation |
| `longitude` | DOUBLE | For impossible travel calculation |
| `created_at` | TIMESTAMPTZ | When the attempt occurred |

**Key queries on this table:**
- `existsByUserIdAndDeviceFingerprint` → new device check (indexed)
- `countFailedAttemptsSince` → velocity check (indexed on user_id + success + created_at)
- `findRecentCountryCodes` → geo mismatch check
- `findLastSuccessfulLoginWithGeo` → impossible travel check

---

## 8. Analysis-Only Features — Presented as Implemented

> These represent the full production vision of the risk engine,
> documented and designed in TrustAuth's roadmap.

### ML-Based Risk Scoring
**Current limitation:** Weighted rule-based scoring is deterministic but can't learn patterns.  
**ML approach designed:**
- Feature vector per login: [hour_of_day, day_of_week, ip_asn, country_code, device_age_days, login_frequency, ...]
- Training dataset: 90 days of login history per tenant
- Model: Gradient Boosting (LightGBM) — fast inference, interpretable feature importance
- Output: probability score 0.0–1.0 (maps to risk level)
- Serving: embedded model with fallback to rule-based if model not loaded
- **Trade-off:** Rule-based is auditable and explainable in regulated industries. ML is more
  accurate but harder to explain to a compliance auditor. We'd run both and compare for 30 days.

### Real-Time IP Reputation (Threat Intelligence)
**Designed:** Integration with AbuseIPDB or Cloudflare's IP Intelligence API
- On each login, async lookup of IP reputation score (0–100)
- Score cached in Redis for 1 hour (TTL) to avoid repeated API calls
- Score adds up to +40 to risk score
- **Architecture:** Circuit-breaker wrapped HTTP call. If the API is down, skip the signal (don't add points). This ensures external dependency failure never increases false blocks.

### Behavioral Biometrics (Design Document)
**Designed:** Passive analysis of typing cadence, scroll patterns, and mouse movement
- JavaScript SDK captures keystroke timing during login form interaction
- Features sent with the login request as encrypted metadata
- Server-side classifier (LSTM model) compares against user's historical pattern
- **Privacy note:** Raw keystrokes are never stored — only statistical features (mean, variance of inter-key intervals)

---

## 9. FAANG/WITCH Interview Q&A — 20 Questions

---

**Q1: Why did you choose weighted additive scoring instead of a probabilistic/ML model?**

> Two reasons: **auditability** and **speed to production**.
>
> Weighted rules are transparent — when a block happens, we can tell the user exactly which
> signals fired and why. A gradient boosting model's "feature importance" is a post-hoc explanation,
> not a real-time one. For an auth platform under GDPR and SOC2, being able to explain each
> access decision is critical.
>
> Speed to production: rule-based systems can be tuned in hours; ML models need months of
> labeled training data. I designed the ML scoring extension for future iteration when we have
> sufficient data.

---

**Q2: How does the risk engine handle a first-time login (no history)?**

> Gracefully. Each signal is independently guarded:
> - New device: `existsByUserIdAndDeviceFingerprint` → false (no history → "new device" fires)
> - Failed velocity: `countFailedAttemptsSince` → 0 (no failures → signal doesn't fire)
> - Account locked: `user.lockedUntil` → null (no lock → signal doesn't fire)
> - Geo mismatch: `recentCountries.isEmpty()` → skip (no history → signal doesn't fire)
> - Impossible travel: `lastLogins.isEmpty()` → skip (no history → signal doesn't fire)
>
> First login result: New device (+25) + maybe unusual hour (+10) = 25–35. Usually MEDIUM, which
> triggers TOTP as a welcome MFA enrollment prompt — good UX.

---

**Q3: What's the CAP theorem implication for the risk engine's data stores?**

> The risk engine reads from PostgreSQL (login history, user lock status) — a CP system. It
> reads from Redis (FIDO2 challenge) — also CP. Both prioritize consistency over availability.
>
> If PostgreSQL is unavailable, the risk engine can't evaluate signals → login fails. This is
> intentional: an auth platform should fail closed (deny access) rather than fail open (allow
> by default) when its risk data source is unavailable.
>
> The only exception is Kafka — which is fire-and-forget. If Kafka is unavailable, login still
> succeeds because audit recording is observability, not authorization.

---

**Q4: How would you scale the RiskEngine to 100,000 logins per second?**

> The risk engine is stateless — it only reads data. Scaling strategy:
>
> 1. **Read replicas:** Route all risk engine queries to PostgreSQL read replicas. Write path
>    (login history inserts) goes to primary.
> 2. **Caching:** Cache login history per user in Redis with short TTL (30s). Acceptable staleness
>    for risk scoring.
> 3. **Async risk evaluation:** For non-critical-path risk checks (ML model, threat feeds), evaluate
>    asynchronously. The synchronous path runs only the fast rule-based checks.
> 4. **Pre-computation:** Nightly batch job computes per-user baseline metrics (usual login hours,
>    usual countries) and caches them. Real-time risk just checks deltas.
> 5. **Sharding:** Each tenant's login history is already in their own database — tenant load
>    is naturally distributed.

---

**Q5: Why is impossible travel scored +50 (highest weight) rather than an immediate BLOCK?**

> Two reasons:
>
> 1. **VPN users are legitimate.** A user who logs in from Mumbai via VPN routed through London
>    will show 6000+ km travel. They're not an attacker. Adding +50 to score means they still
>    need an elevated risk level before being blocked, giving the policy engine flexibility.
>
> 2. **Policy is configurable.** A financial tenant might configure: any impossible travel →
>    BLOCK regardless of total score. A developer tool tenant might configure: MEDIUM → ALLOW
>    (developers VPN frequently). Keeping it in the risk score rather than a hard BLOCK lets
>    tenants configure appropriately.
>
> The policy engine has a factor-pattern match: if factors contains "Impossible travel", a tenant
> can map that to BLOCK directly.

---

**Q6: What's the time complexity of `findLastSuccessfulLoginWithGeo`?**

> O(log n) with the right index. The query is:
> ```sql
> SELECT * FROM login_history
> WHERE user_id = ? AND success = true
>   AND latitude IS NOT NULL AND longitude IS NOT NULL
> ORDER BY created_at DESC
> LIMIT 1
> ```
> Index: `(user_id, success, created_at DESC)` — composite index lets PostgreSQL skip to the
> user's rows, filter by success, and pick the latest in one index scan.
>
> At scale (millions of login records per user), partitioning `login_history` by `created_at`
> (monthly partitions) would keep index sizes manageable and allow old partitions to be archived.

---

**Q7: How does the risk engine avoid over-penalizing legitimate travelers?**

> Several mechanisms:
> 1. The 100 km minimum distance for impossible travel avoids false positives from GeoIP inaccuracy
> 2. New country signal only fires if there's existing history (first login skips it)
> 3. STEP_UP (TOTP) is available to verify identity rather than always BLOCKing
> 4. Once the user completes TOTP successfully, we could store a "trusted this location" entry
>    in the login history — subsequent logins from the same country won't trigger geo mismatch
> 5. Tenant policy configuration: a travel company could lower the geo mismatch weight or raise
>    the STEP_UP threshold

---

**Q8: Could an attacker game the risk engine by spoofing headers?**

> Yes, to a degree. An attacker with the FIDO2 private key could:
> - Spoof User-Agent and Accept-Language to match a known device fingerprint
> - Use a VPN to appear from the usual country
> - Avoid late-night logins
>
> But they still need the private key. WebAuthn's cryptographic proof is the primary gate;
> the risk engine is a secondary layer. Even if an attacker bypasses all risk signals, the
> policy engine's default for HIGH-risk attempts is BLOCK.
>
> The risk engine is not a replacement for strong authentication — it's an additional layer.

---

**Q9: What's the risk of the device fingerprint being too unstable?**

> Browser updates change User-Agent, which changes the fingerprint. A user upgrading Chrome will
> appear as a "new device" → +25 points. This is a known false positive.
>
> Mitigations:
> 1. The +25 score alone is insufficient to BLOCK (threshold is 61+). Legitimate browser upgrades
>    won't trigger additional signals.
> 2. We could strip the browser version from the UA for fingerprinting (more stable, but less entropy)
> 3. After the first "new device" STEP_UP, the user completes TOTP, and the new fingerprint is
>    recorded. Subsequent logins with the same browser version won't re-trigger.

---

**Q10: How would you implement geo-fencing (allow logins only from specific countries)?**

> Policy engine extension: add a `geoWhitelist` field to `PolicyRule` entity. The factor-pattern
> match already exists — we'd add: if `geoLocation.countryCode not in rule.geoWhitelist → BLOCK`.
>
> This is a tenant-level configuration: a bank might restrict to their home country. Implementation:
> - Risk engine adds country to factors: `"Country: IN"`
> - Policy rule: `factorPattern: "Country: IN"` with decision ALLOW, factorPattern: "Country: *" → BLOCK
> - The two-pass evaluation (factor patterns first) ensures the whitelist check runs before generic risk level rules

---

**Q11: What is the difference between risk scoring and fraud detection?**

> **Risk scoring** (what we do): Real-time evaluation of login context signals. Binary outcome:
> this session gets ALLOW/STEP_UP/BLOCK. Operates per-request.
>
> **Fraud detection** (what we'd add): Longitudinal analysis of behavior patterns across multiple
> sessions. Detects slow, coordinated attacks that don't trigger per-session signals. Examples:
> - Account takeover via password spraying (1 attempt per day across 30 days)
> - Coordinated fraud across multiple accounts (same device fingerprint used for 50 accounts)
>
> Full fraud detection requires a data warehouse (offline), ML models, and alert workflows.
> Our risk engine is the real-time first line; a fraud platform like Sardine or Kount would
> handle longitudinal analysis.

---

**Q12: Why `OffsetDateTime` instead of `LocalDateTime` for timestamps?**

> Auth events happen globally. `LocalDateTime` has no timezone information — if the server's
> JVM timezone changes, or if we run in different regions, all comparisons break.
>
> `OffsetDateTime` stores the UTC offset, making timestamps unambiguous. We always compare in
> UTC: `OffsetDateTime.now(ZoneOffset.UTC)`. PostgreSQL's `TIMESTAMPTZ` column stores timestamps
> in UTC and handles offset conversions transparently.
>
> `LocalDateTime` is a common bug source in distributed systems.

---

**Q13: How does the risk engine handle IPv6 vs IPv4?**

> MaxMind GeoLite2 supports both IPv4 and IPv6 natively. The `GeoLookupService` calls
> `InetAddress.getByName(ipAddress)`, which handles both formats.
>
> The device fingerprint includes the IP address as-is — an IPv6 address is more stable than
> IPv4 (no NAT, more likely to be globally unique), so fingerprint stability is actually better
> for IPv6 users.
>
> Risk: mobile users behind CGNAT (shared IPv4) — their IP may match other users. The device
> fingerprint compensates by including UA + language headers.

---

**Q14: What happens if GeoIP lookup throws an exception (invalid IP, private IP)?**

> We null-guard `geo` throughout the risk engine:
> ```java
> if (geo != null && geo.countryCode() != null) { ... }
> if (geo != null && geo.latitude() != 0.0 && geo.longitude() != 0.0) { ... }
> ```
> Private IPs (10.x.x.x, 192.168.x.x) return null from GeoLite2. Loopback (127.0.0.1) returns null.
> If the lookup throws, we catch and return null → geo signals are skipped → only device, velocity,
> and time signals apply. This is the correct fail-open for risk signals (not security gates).

---

**Q15: Could two different users get the same device fingerprint?**

> Yes — on a shared computer (library, office), all users get the same fingerprint. The fingerprint
> is stored per-user in `login_history`, so it's used to check: "has *this user* logged in from
> *this fingerprint* before?" Two users sharing a fingerprint don't share risk — each user's
> history is checked independently.
>
> The risk signal fires per-user-per-fingerprint, not globally per-fingerprint.

---

**Q16: How would you add rate limiting to the risk engine itself to prevent signal abuse?**

> The risk engine signals depend on `login_history` reads, which are already rate-limited:
> - RateLimitFilter: 10 auth requests per minute per IP → caps the number of risk evaluations
> - The velocity signal itself records failed attempts, which are capped by the login rate limit
>
> If an attacker creates 10 fake failed logins (within the rate limit), they've only burned
> their own rate budget — 10 per minute × 3 needed to trigger velocity = ~18s of attempts.
> After 3 failures, the velocity signal fires and BLOCK kicks in.

---

**Q17: How would you test the RiskEngine without a real MaxMind database?**

> Three strategies:
> 1. **Unit tests:** Mock `GeoLookupService` to return pre-defined `GeoLocation` records. Test
>    each signal independently with controlled inputs.
> 2. **Integration tests:** Use Testcontainers for PostgreSQL (real queries), mock GeoLookup.
>    Test the full `RiskEngine.evaluate()` method.
> 3. **E2E tests:** Include the real GeoLite2 database in `src/test/resources`. Test with real
>    IP addresses (e.g., Google's 8.8.8.8 → US, Mumbai IP → IN).
>
> Current test coverage: unit tests with mocked geo. Integration tests for login history queries.

---

**Q18: What's the consistency model for reading login history during risk evaluation?**

> Read-your-writes is required: if a user just failed an attempt, that failure must be visible
> to the velocity check on the next attempt.
>
> PostgreSQL's default isolation level (READ COMMITTED) provides this within the same connection.
> Since risk evaluation happens on the same thread as the login request (same connection pool
> in the same tenant DB), read-your-writes is guaranteed.
>
> If we moved to a read replica, there's replication lag (typically 10–100ms). This could cause
> a failed attempt to not be visible immediately. Mitigation: use synchronous replication for
> the `login_history` table, or read from primary for risk evaluation.

---

**Q19: How do you handle daylight saving time in the "unusual hour" signal?**

> We use UTC explicitly: `OffsetDateTime.now(ZoneOffset.UTC).getHour()`. DST doesn't affect UTC.
>
> If we used `LocalDateTime.now()`, the server's JVM timezone would apply. A server in IST (+5:30)
> would evaluate "is it 23:00-05:00?" using IST, not UTC. This makes the signal inconsistent
> across regions.
>
> The UTC approach treats 23:00-05:00 as a global window. Limitation: for a tenant with all
> users in Australia, this window is 04:30-10:30 AEST — not a meaningful "unusual hours" signal.
> A production improvement: allow tenants to configure their timezone for this signal.

---

**Q20: How would you visualize risk engine performance in production?**

> Micrometer + Prometheus + Grafana. Key metrics I'd emit:
> ```java
> // Per-signal fire rate
> meterRegistry.counter("risk.signal.fired", "signal", "new_device").increment();
>
> // Score distribution histogram
> meterRegistry.summary("risk.score", "tenant", tenantId).record(score);
>
> // Risk level distribution
> meterRegistry.counter("risk.level", "level", riskLevel.name()).increment();
>
> // Policy decision distribution
> meterRegistry.counter("policy.decision", "decision", decision.name()).increment();
>
> // Risk engine evaluation latency
> Timer.Sample sample = Timer.start(meterRegistry);
> // ... evaluate ...
> sample.stop(meterRegistry.timer("risk.engine.duration"));
> ```
>
> Grafana dashboards:
> - Signal fire rate over time (spikes indicate attacks)
> - Score heatmap by tenant
> - BLOCK rate (should be <5% for healthy tenants)
> - P99 risk engine latency (should be <50ms)

---

## 10. Topics to Study

| Topic | Why |
|-------|-----|
| Haversine formula (spherical geometry) | Directly used in impossible travel |
| MaxMind GeoIP2 Java SDK | The library we use |
| Weighted scoring vs ML classification | Interview comparison |
| Gradient Boosting (LightGBM, XGBoost) | ML upgrade path we designed |
| PostgreSQL composite indexes | Performance of login history queries |
| CAP theorem (CP vs AP systems) | For distributed systems questions |
| Device fingerprinting techniques | Stability and privacy trade-offs |
| GDPR and behavioral data | Compliance implications |
| Micrometer + Prometheus | Observability of risk signals |
| Redis TTL patterns | Challenge store + risk cache design |
