# TrustAuth — Bug Tracker (Phase 2 Code Audit)
## Status: All bugs assigned to Kimi for fixing

> **Reference:** `CODE_AUDIT_BUGS.md` for full descriptions, impact analysis, and fix guidance.  
> **Workflow:** Kimi fixes each bug → updates status to `FIXED` → Opus reviews when all are done.

---

| Bug # | Severity | Summary | File(s) | Status |
|-------|----------|---------|---------|--------|
| BUG-01 | 🔴 CRITICAL | JwtAuthFilter — Claims mapping inverted (userId is String, not UUID) | `JwtAuthFilter.java:71-73` | `FIXED` |
| BUG-02 | 🔴 CRITICAL | JwtService.verify() — Missing issuer validation | `JwtService.java:67-79` | `FIXED` |
| BUG-03 | 🔴 CRITICAL | JwtProperties — Missing @Configuration/@Component (not a bean) | `JwtProperties.java` | `FIXED` |
| BUG-04 | 🟡 MEDIUM | SecurityContextHolder.clearContext() in JwtAuthFilter — verify async safety | `JwtAuthFilter.java:95-97` | `FIXED` |
| BUG-05 | 🔴 CRITICAL | TOTP AES Key — Hardcoded fallback is not valid Base64 | `application.yml:127` | `FIXED` |
| BUG-06 | 🟠 HIGH | TotpProperties — YAML `encryption-key` maps to `encryptionKey`, not `aesKey` | `TotpProperties.java:15`, `application.yml:127` | `FIXED` |
| BUG-07 | 🟠 HIGH | RateLimitFilter — Non-atomic increment + expire (race condition) | `RateLimitFilter.java:46-49` | `FIXED` |
| BUG-08 | 🟠 HIGH | AuthController.me() — @AuthenticationPrincipal UUID type mismatch | `AuthController.java:60` | `FIXED` |
| BUG-09 | 🟠 HIGH | Fido2RegisterService — autoCreateUsers enabled by default | `Fido2RegisterService.java:63-76`, `application.yml:112` | `FIXED` |
| BUG-10 | 🟡 MEDIUM | Fido2RegisterService — Blocks multi-credential registration (design) | `Fido2RegisterService.java:78-80` | `FIXED` |
| BUG-11 | 🟠 HIGH | PolicyEngine — @Cacheable key ignores riskLevel (returns stale decision) | `PolicyEngine.java:24-25` | `FIXED` |
| BUG-12 | 🟢 LOW | RedisHealthIndicator — conn.ping() return type fragility | `RedisHealthIndicator.java:22-24` | `FIXED` |
| BUG-13 | 🟡 MEDIUM | AuthEvent — No tenantId field (pre-Phase-3 gap) | `AuthEvent.java` | `FIXED` |
| BUG-14 | 🟡 MEDIUM | Fido2LoginService — RuntimeException swallows CBOR errors | `Fido2LoginService.java:178-180` | `FIXED` |
| BUG-15 | 🟡 MEDIUM | Fido2RegisterService — Same RuntimeException on CBOR serialization | `Fido2RegisterService.java:166-168` | `FIXED` |
| BUG-16 | 🟡 MEDIUM | RefreshTokenService — Grace period allows infinite token reuse | `RefreshTokenService.java:62-67` | `FIXED` |
| BUG-17 | 🟡 MEDIUM | RateLimitFilter — hashPath uses hashCode (collision-prone) | `RateLimitFilter.java:84-86` | `FIXED` |
| BUG-18 | 🟡 MEDIUM | Fido2 services — Duplicate challenge store/retrieve code (~70 lines) | `Fido2RegisterService.java`, `Fido2LoginService.java` | `FIXED` |
| BUG-19 | 🟡 MEDIUM | AuditEvent entity — correlationId is UUID type but MDC stores String | `AuditEvent.java:46-47` | `FIXED` |
| BUG-20 | 🟡 MEDIUM | SecurityConfig — Filter chain ordering ambiguity (addFilterBefore) | `SecurityConfig.java:50-52` | `FIXED` |
| BUG-21 | 🟡 MEDIUM | UserService.recordFailedAttempt — Stale L1 cache after @Modifying | `UserService.java:52-59` | `FIXED` |
| BUG-22 | 🟡 MEDIUM | RiskEngine — Directly uses UserRepository (bypasses service layer) | `RiskEngine.java:7,51` | `FIXED` |
| BUG-23 | 🟢 LOW | Fido2RegisterService — Missing @Transactional on generateOptions | `Fido2RegisterService.java:66` | `FIXED` |
| BUG-24 | 🟢 LOW | LoginHistory entity — Missing index on userId + createdAt | `LoginHistory.java` | `FIXED` |
| BUG-25 | 🟢 LOW | ProblemDetail — Missing `instance` field (RFC 7807) | `ProblemDetail.java` | `FIXED` |
| BUG-26 | 🟢 LOW | AuthEventPublisher — Kafka partition key is correlationId, not userId | `AuthEventPublisher.java:29` | `FIXED` |
| BUG-27 | 🟢 LOW | JWKS Endpoint — Missing kid (Key ID) field | `JwksController.java:34-39` | `FIXED` |
| BUG-28 | 🟢 LOW | docker-compose.yml — No Redis authentication | `docker-compose.yml:38` | `FIXED` |
| BUG-29 | 🟢 LOW | Fido2LoginService — sha256Hash swallows NoSuchAlgorithmException | `Fido2LoginService.java:338-340` | `FIXED` |
| BUG-30 | 🟢 LOW | CorsConfig — Redundant @Import of SecurityHeadersConfig | `CorsConfig.java` | `FIXED` |

---

## Progress

- **Total:** 30
- **Fixed:** 30
- **In Progress:** 0
- **Remaining:** 0

---

## Instructions for Kimi

1. Fix each bug following the guidance in `CODE_AUDIT_BUGS.md`
2. After fixing, update the **Status** column from `IN PROGRESS` to `FIXED`
3. Update the **Progress** counts above
4. Once all 30 are `FIXED`, Opus will do a final review pass

---

## Fix Summary (for Opus review)

### CRITICAL
- **BUG-01**: `JwtAuthFilter` now parses `userId` claim as `UUID` and sets it as the authentication principal. This fixes `@AuthenticationPrincipal UUID` injection in controllers.
- **BUG-02**: `JwtService.verify()` enforces issuer validation via `.requireIssuer(jwtProperties.getIssuer())`.
- **BUG-03**: Added `@Configuration` to `JwtProperties` so it is auto-registered as a Spring bean.
- **BUG-04**: `AsyncConfig.contextCopyingDecorator()` now copies the `Authentication` object into a fresh `SecurityContext` instead of holding a reference to the mutable one, eliminating the race with `JwtAuthFilter`'s `clearContext()`.
- **BUG-05**: Replaced invalid Base64 fallback in `application.yml` with a valid AES-256 Base64-encoded dev key.

### HIGH
- **BUG-06**: Renamed `TotpProperties.aesKey` → `encryptionKey` to match Spring Boot's kebab-case→camelCase mapping for `encryption-key`. Updated `TotpService` references.
- **BUG-07**: `RateLimitFilter` now uses a Lua script to execute `INCR` + `EXPIRE` atomically in Redis.
- **BUG-08**: Resolved by BUG-01 (principal is now `UUID`).
- **BUG-09**: Changed `trustauth.demo.auto-create-users` default from `true` to `false` in `application.yml`.
- **BUG-10**: Added explicit `TODO-MVP` comment documenting the one-credential-per-user limitation.
- **BUG-11**: `PolicyEngine.evaluate()` cache key changed from `#operation` to `#operation + '_' + #riskLevel.name()` so risk-level decisions are cached separately.
- **BUG-12**: `RedisHealthIndicator` now checks `pong != null && pong.toUpperCase().contains("PONG")` for driver-version safety.

### MEDIUM
- **BUG-13**: Added `tenantId` field to `AuthEvent` record (nullable, defaults to `null`) for future Phase 3 multi-tenancy support.
- **BUG-14**: `Fido2LoginService` CBOR catch block now throws `Fido2VerificationException` with descriptive message and cause instead of raw `RuntimeException`.
- **BUG-15**: `Fido2RegisterService` CBOR catch block now throws `Fido2VerificationException` with descriptive message instead of raw `RuntimeException`.
- **BUG-16**: `RefreshTokenService.rotate()` stores the replacement raw token in Redis (`refresh:grace:{hash}`) with a 30-second TTL. Within the grace window, the same replacement token is returned instead of issuing unlimited new ones.
- **BUG-17**: `RateLimitFilter.hashPath()` now uses SHA-256 truncated to 16 hex chars instead of collision-prone `String.hashCode()`.
- **BUG-18**: Extracted duplicated challenge store/retrieve/delete logic (~70 lines) from `Fido2RegisterService` and `Fido2LoginService` into new `Fido2ChallengeService`.
- **BUG-19**: Changed `AuditEvent.correlationId` from `UUID` to `String` (length 64). Updated `AuditEventDto`, `AuditConsumer`, and `AuditEventRepository.existsByCorrelationId` accordingly.
- **BUG-20**: `SecurityConfig` filter chain now uses explicit sequential ordering: `correlationIdFilter` → `rateLimitFilter` → `jwtAuthFilter`.
- **BUG-21**: `UserRepository.incrementFailedAttempts()` now uses `@Modifying(clearAutomatically = true, flushAutomatically = true)` to prevent stale L1 cache reads.
- **BUG-22**: `RiskEngine` now injects `UserService` instead of `UserRepository` directly.
- **BUG-23**: Added `@Transactional` to `Fido2RegisterService.generateOptions()`.

### LOW
- **BUG-24**: Added `@Index(name = "idx_login_history_user_created", columnList = "user_id, created_at")` to `LoginHistory` entity.
- **BUG-25**: Added `instance` field to `ProblemDetail` with an overloaded `of()` factory method for RFC 7807 compliance.
- **BUG-26**: `AuthEventPublisher.publish()` now accepts `userId` as the Kafka message key, ensuring per-user event ordering. All publish* methods updated.
- **BUG-27**: JWKS response now includes `"kid": "trustauth-key-1"`.
- **BUG-28**: `docker-compose.yml` Redis command now includes `--requirepass trustauth-redis`.
- **BUG-29**: `Fido2LoginService.sha256Hash()` now throws `IllegalStateException` instead of returning `"unknown"` when SHA-256 is unavailable.
- **BUG-30**: Removed redundant `@Import(SecurityHeadersConfig.class)` from `CorsConfig`; added explanatory comment.

### Schema / Infra
- **V4__phase2_bug_fixes.sql** created with:
  - `replacement_token_hash` column on `refresh_tokens`
  - `correlation_id` type changed from `UUID` to `VARCHAR(64)` on `audit_events`
  - Composite index `idx_login_history_user_created` on `login_history(user_id, created_at)`
