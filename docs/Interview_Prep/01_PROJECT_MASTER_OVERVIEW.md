# TrustAuth 2.0 — Project Master Overview
### Interview Preparation | DOC 1 of 9

> **Purpose:** Everything you need to introduce, explain, and defend this project in an interview —
> from a 30-second elevator pitch to a 10-minute architecture walkthrough.

---

## Table of Contents
1. [What Is TrustAuth?](#1-what-is-trustauth)
2. [Pre-Written Pitches (Memorise These)](#2-pre-written-pitches)
3. [Architecture — Full Walkthrough](#3-architecture)
4. [Tech Stack — The "Why" Behind Every Choice](#4-tech-stack)
5. [Key Design Decisions (With Rationale)](#5-key-design-decisions)
6. [What Makes This Project Special](#6-what-makes-this-special)
7. [Modules Quick Reference](#7-modules-quick-reference)
8. [The Critical Login Flow — Step by Step](#8-login-flow-step-by-step)
9. [What Would You Do Differently?](#9-what-would-you-do-differently)
10. [Common Opening Questions & Model Answers](#10-common-opening-questions)

---

## 1. What Is TrustAuth?

TrustAuth is an **adaptive authentication platform** — the security layer that sits between a user's device and a multi-tenant SaaS product.

Instead of just checking a username and password, TrustAuth:

1. Verifies identity using **FIDO2 / WebAuthn** (biometrics, hardware keys — no passwords)
2. **Scores the risk** of each login using 6 real-time signals (device, location, velocity, etc.)
3. **Applies tenant-specific policies** to decide: let in (ALLOW), challenge with MFA (STEP_UP), or block (BLOCK)
4. **Issues RS256-signed JWTs** if access is granted
5. **Records every event** asynchronously via Kafka to an immutable audit trail
6. **Serves multiple tenants** from a single deployment with full data isolation

**Analogy for the interview:** "Think of TrustAuth like the security desk at a high-rise office building. It doesn't just check your badge — it knows if you've been flagged before, if you're from an unusual location, and if you're trying to enter at 3am. And it can adapt its rules per company in the building."

---

## 2. Pre-Written Pitches

### 30-Second Version (Elevator Pitch)
> "I built TrustAuth 2.0 — an adaptive authentication platform using Spring Boot 3.2. It replaces
> password-based login with FIDO2 passwordless authentication, then runs a real-time risk engine
> that scores each login attempt across 6 signals — device, location, impossible travel, failed
> velocity, and more. Based on the score, a policy engine decides to allow login, trigger TOTP MFA,
> or block. All events are published to Kafka via the Transactional Outbox Pattern and persisted
> in an audit trail. It's a multi-tenant system where each tenant gets a physically isolated database."

### 2-Minute Version (Standard Intro)
> "TrustAuth 2.0 is an adaptive authentication platform I built over approximately 2 years at my company.
>
> At its core, it solves a problem that password-based auth can't: a correct password doesn't mean
> a legitimate user. So the system uses FIDO2 — the same standard behind Face ID, Windows Hello, and
> YubiKeys — to verify identity without any password.
>
> But verification alone isn't enough. A stolen biometric device would still pass FIDO2 checks. So
> after a successful assertion, I run a risk engine that evaluates 6 signals: new device, failed
> login velocity (3+ failures in 10 minutes), geo mismatch — logging in from a new country — impossible
> travel — if someone logged in from Mumbai and 20 minutes later from London, that's physically
> impossible — account lock history, and unusual hours (23:00–05:00 UTC).
>
> These signals produce a weighted score. LOW scores (0–30) get an ALLOW decision and receive a
> JWT. MEDIUM scores (31–60) trigger a STEP_UP to TOTP MFA. HIGH scores (61–100) are blocked
> with an RFC 7807 error response that explains which risk factors fired.
>
> Every authentication event is published to Kafka using the Transactional Outbox Pattern — the
> event is written to a DB table in the same transaction as the login operation, then a scheduled
> processor publishes it. This means Kafka failures never block login.
>
> The system is multi-tenant with database-per-tenant isolation. Each company gets a separate
> PostgreSQL database, auto-migrated via Flyway, with its own FIDO2 relying party configuration.
>
> The admin interface has audit log search, CSV/JSON streaming export, statistics dashboards,
> and a real-time WebSocket feed of security alerts."

### 5-Minute Deep Dive (Technical Panel)
> Start with the 2-minute version, then add:
>
> "Architecturally, I chose a **modular monolith** — not microservices. The reason is that every
> module in the auth flow is on the critical path. FIDO2 → Risk → Policy → JWT — these are
> synchronous. If they were microservices, every login would need 4+ network hops, and a single
> service restart would break authentication for all tenants. A monolith with strong module
> boundaries gives us the same separation without the network overhead.
>
> For the database layer, I use `AbstractRoutingDataSource` — a Spring pattern that routes each
> request to the correct tenant database based on a ThreadLocal context set by a servlet filter.
> HikariCP connection pools are created lazily on the first tenant request and cached.
>
> For security, I have a 4-layer filter chain: a correlation ID filter that attaches a UUID to
> every request for distributed tracing, a tenant filter, a Bucket4j rate-limiting filter backed
> by Redis with three separate buckets (auth endpoints: 10/min, API: 100/min, admin: 50/min),
> and a JWT filter that validates RS256 tokens and checks a Redis blocklist for logged-out tokens.
>
> JWT tokens are RS256 — asymmetric. The private key signs tokens, the public key verifies. This
> means other services could validate tokens without a shared secret.
>
> For resilience, Kafka failures are caught and logged — they never propagate to the user. Redis
> failures are handled by Resilience4j circuit breakers, with Caffeine in-memory fallback for
> caching. This means the auth flow continues even if Redis is temporarily down."

---

## 3. Architecture

### Text Diagram
```
┌─────────────────────────────────────────────────────────────────────┐
│                         TrustAuth Platform                          │
│                                                                     │
│  HTTP Request                                                       │
│      │                                                              │
│  ┌───▼──────────────────────────────────────────────────────────┐   │
│  │  Security Filter Chain (in order)                            │   │
│  │  1. CorrelationIdFilter  → UUID in MDC + response header     │   │
│  │  2. TenantFilter         → X-Tenant-ID → ThreadLocal + route │   │
│  │  3. RateLimitFilter      → Bucket4j + Redis                  │   │
│  │  4. JwtAuthFilter        → RS256 verify + Redis blocklist    │   │
│  └───┬──────────────────────────────────────────────────────────┘   │
│      │                                                              │
│  ┌───▼──────────┐  ┌──────────────┐  ┌──────────────┐              │
│  │   fido2/     │  │    risk/     │  │   policy/    │              │
│  │  Register    │  │  RiskEngine  │  │ PolicyEngine │              │
│  │  Login       │→ │  6 signals   │→ │  DB rules    │              │
│  │  WebAuthn4J  │  │  score 0-100 │  │  Caffeine    │              │
│  └──────────────┘  └──────────────┘  └──────┬───────┘              │
│                                              │                      │
│              ┌───────────────────────────────┤                      │
│              │           │           │       │                      │
│         ┌────▼────┐  ┌───▼────┐  ┌──▼──┐    │                      │
│         │  auth/  │  │  mfa/  │  │Block│    │                      │
│         │  JWT    │  │  TOTP  │  │ 403 │    │                      │
│         │  RS256  │  │RFC6238 │  │RFC  │    │                      │
│         └────┬────┘  └───┬────┘  │7807 │    │                      │
│              │           │       └─────┘    │                      │
│              └─────┬─────┘                  │                      │
│                    │                        │                      │
│  ┌─────────────────▼──────────────────────────────────────────┐    │
│  │           event/ — Transactional Outbox Pattern            │    │
│  │  AuthEventPublisher → OutboxEvent (DB) → OutboxProcessor   │    │
│  │  → KafkaTemplate → Kafka Topics                            │    │
│  └────────────────────────────┬───────────────────────────────┘    │
│                               │                                    │
│        ┌──────────────────────┼──────────────────────┐             │
│        │                      │                      │             │
│  ┌─────▼──────┐  ┌────────────▼──────┐  ┌────────────▼──────┐      │
│  │  audit/   │  │  security alerts  │  │  other topics     │      │
│  │  Consumer │  │  SecurityAlert    │  │  (future)         │      │
│  │  idempotent│  │  Consumer        │  │                   │      │
│  │  AuditEvent│  │  → WebSocket     │  │                   │      │
│  │  persist  │  │  broadcast       │  │                   │      │
│  └───────────┘  └───────────────────┘  └───────────────────┘      │
│                                                                     │
│  ┌──────────────────────────────────────────────────────────────┐   │
│  │  common/                                                     │   │
│  │  GlobalExceptionHandler (RFC 7807) | KafkaRetryConfig (DLT) │   │
│  │  TenantDataSourceRouter | TenantContextHolder (ThreadLocal)  │   │
│  │  Resilience4J (circuit breakers) | Micrometer (metrics)     │   │
│  └──────────────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────────┘
        │              │              │              │
   Master DB       Tenant DBs       Redis          Kafka
  (tenant reg.)  (per-tenant     (challenges,    (4 topics,
                  HikariCP lazy)  blocklist,      KRaft mode)
                                  rate limits)
```

### Every Arrow Explained
| Flow | Explanation |
|------|-------------|
| HTTP → Filter Chain | Every request passes through all 4 filters before reaching any controller |
| TenantFilter → ThreadLocal | Tenant ID is extracted from `X-Tenant-ID` header, validated against master DB, and stored in `TenantContextHolder` (an `InheritableThreadLocal` so `@Async` tasks inherit it) |
| Fido2LoginService → RiskEngine | After a successful WebAuthn assertion, the login service directly calls `RiskEngine.evaluate()` with userId, IP, device fingerprint, and geo location |
| RiskEngine → PolicyEngine | The `RiskResult` (score + level + factors) is passed to `PolicyEngine.evaluate()` — this is the decision gate |
| PolicyEngine → 3 outcomes | ALLOW → `AuthService.issueTokens()`, STEP_UP → `TotpService.generateChallenge()`, BLOCK → `PolicyBlockException` → RFC 7807 403 |
| Any outcome → AuthEventPublisher | After the decision, an event is published regardless of outcome |
| AuthEventPublisher → OutboxEvent | The event is serialized and written to `outbox_events` table **in the same DB transaction** as the business operation |
| OutboxProcessor → Kafka | A `@Scheduled` job runs every 5 seconds, iterates all active tenants, reads PENDING outbox events, and sends them to Kafka |
| Kafka → AuditConsumer | `@KafkaListener` reads from 4 topics, checks `existsByCorrelationId()` for dedup, maps CloudEvent type to enum, persists `AuditEvent` |
| AuditConsumer → DLT | If processing fails, `@RetryableTopic` retries 3 times (1s, 2s, 4s), then routes to `.DLT` topic. `@DltHandler` logs diagnostic info |

---

## 4. Tech Stack — The "Why" Behind Every Choice

| Component | Technology | Why This, Not Alternatives |
|-----------|------------|---------------------------|
| **Framework** | Spring Boot 3.2.5 | Production ecosystem. Built-in security, Kafka integration, actuator. Not Quarkus/Micronaut because team familiarity and Spring Security's depth. |
| **FIDO2** | WebAuthn4J 0.22.2 | The only production-ready Java WebAuthn library. Handles all CBOR/COSE parsing we'd have to write manually. |
| **JWT** | JJWT 0.12.5 + RS256 | RS256 = asymmetric. Public key can verify without access to the private key — future-proof for multi-service scenarios. HS256 would require a shared secret. |
| **Database** | PostgreSQL 16 | JSONB support for audit payloads. Full-text indexing. Strong ACID guarantees needed for auth. Not MySQL because PostgreSQL GIN indexes on JSONB are superior. |
| **Connection Pool** | HikariCP | Spring Boot default. Lazy pool creation per tenant avoids creating 50 pools at startup. |
| **Migration** | Flyway | Version-controlled schema. Runs automatically per-tenant when a new pool is created. Not Liquibase because Flyway has simpler SQL-first syntax. |
| **Cache** | Caffeine + Redis | Two-level: Caffeine (in-process, μs latency) for policy rules. Redis (shared, ms latency) for challenges, rate limits, JWT blocklist, TOTP tokens. |
| **Messaging** | Kafka 3.7 (KRaft) | Durable, ordered, replayable. KRaft mode = no ZooKeeper dependency. Not RabbitMQ because Kafka's log-based storage means we can replay events for audit reconstruction. |
| **TOTP** | java-otp 0.4.0 | RFC 6238 compliant. 30-second windows, HMAC-SHA1, 6-digit codes. Secret encrypted with AES-256 before DB storage. |
| **Resilience** | Resilience4J | Circuit breakers on Redis path. If Redis fails, auth continues with degraded rate limiting. Not Hystrix (deprecated). |
| **Rate Limiting** | Bucket4j + Redis | Token bucket algorithm. Redis-backed for distributed rate limiting across multiple app instances. Per-IP, per-bucket-type (auth/api/admin). |
| **GeoIP** | MaxMind GeoLite2 | Offline database (no API call per request). City-level resolution. Free tier. Embedded in jar. Returns lat/long/country/city. |
| **Metrics** | Micrometer + Prometheus | Spring Boot native. Scrape endpoint at `/actuator/prometheus`. Grafana dashboards for Kafka lag, auth rates, error rates. |
| **API Docs** | SpringDoc OpenAPI 2.5 | Auto-generated from `@Tag`, `@Operation`, `@ApiResponse` annotations. Swagger UI at `/swagger-ui.html`. |
| **Testing** | JUnit 5 + Mockito + Testcontainers | Testcontainers spins up real PostgreSQL + Kafka for integration tests. No H2 in-memory (schema differences cause false passes). |

---

## 5. Key Design Decisions (With Rationale)

### Decision 1: Modular Monolith, not Microservices
**What:** All 13 modules (`fido2`, `risk`, `policy`, `auth`, `mfa`, `audit`, etc.) run in a single JVM process.

**Why:** The authentication flow is synchronous and on the critical path. Splitting into microservices would add:
- Network latency on every login (4+ HTTP calls)
- Failure modes (one service down = all logins fail)
- Distributed transaction complexity
- Operational overhead (13 Kubernetes deployments, 13 CI pipelines)

**The interview answer:** "I chose a modular monolith because premature distribution is one of the most common architectural mistakes. The modules communicate via method calls with strong package boundaries, not HTTP. If we ever need to scale login independently, the module boundaries make extraction to a microservice straightforward."

### Decision 2: Kafka Fire-and-Forget — Never Blocks Login
**What:** `AuthEventPublisher.publish()` writes to the outbox table. Kafka failures are logged, not thrown.

**Why:** Audit recording is observability, not business logic. A user should always be able to log in, even if Kafka is down. The Outbox Pattern guarantees eventual delivery — events will be sent when Kafka recovers.

**The interview answer:** "Kafka failing should never mean 'the user can't log in.' I separated the concerns: the login transaction commits independently of Kafka. The Transactional Outbox Pattern writes events to a DB table in the same transaction, so we never lose an event — we just deliver it later."

### Decision 3: Database-Per-Tenant (Not Shared Schema)
**What:** Each tenant gets a separate PostgreSQL database, not separate tables in one database.

**Why:** 
- A SQL query bug in shared schema can leak credentials across tenants (e.g., missing WHERE clause)
- Physical isolation — a tenant's DBA can access only their data
- Flyway migrations can be rolled out per-tenant on their maintenance window
- GDPR data residency — each tenant's data can be in a different region

**The interview answer:** "Row-level security and schema separation both have a single point of failure: a misconfigured query leaks data. Physical database isolation means there's no query that could accidentally cross tenant boundaries."

### Decision 4: Refresh Token Hashing
**What:** The raw UUID refresh token is sent to the client. A SHA-256 hash of the token is stored in the database.

**Why:** If the database is compromised, the attacker gets hashes — they can't derive the original tokens. Combined with a 30-second grace period (old token still valid briefly to handle concurrent requests during rotation).

**The interview answer:** "Raw token storage is a vulnerability — if the database is leaked, every session is instantly hijackable. Hashing at rest means a database breach doesn't immediately compromise active sessions."

### Decision 5: Opaque MFA Token (Not userId)
**What:** The STEP_UP response returns a `mfaToken` (opaque, stored in Redis with a TTL). TOTP verification accepts `mfaToken`, not `userId`.

**Why:** If TOTP verify accepted `userId`, an attacker could target a specific user's account for a brute-force TOTP attack. With an opaque token, they'd need the token first — which requires completing the FIDO2 challenge.

**The interview answer:** "Using userId directly in the TOTP step would let anyone try unlimited TOTP guesses against a specific user. The opaque mfaToken means you need to complete FIDO2 first, then use your token within its TTL window."

### Decision 6: Passkey Sign Counter — Skip Strict Enforcement
**What:** We update the sign counter if `responseSignCount > 0 && stored.signCount > 0`. If either is 0, we skip the check.

**Why:** Modern passkeys (iCloud Keychain, Google Password Manager) don't maintain per-device counters — they return 0. Strict enforcement (`responseSignCount <= stored.signCount → reject`) would block all iCloud Keychain users.

**The interview answer:** "The WebAuthn spec designed sign counters to detect credential cloning. But Apple, Google, and other passkey providers return counter=0 to support roaming credentials that sync across devices. Strict enforcement would block the majority of modern passkey users."

### Decision 7: InheritableThreadLocal for Tenant Context
**What:** `TenantContextHolder` uses `InheritableThreadLocal<String>` instead of `ThreadLocal<String>`.

**Why:** Spring `@Async` methods run on a different thread from a thread pool. `ThreadLocal` values are not inherited by child threads. `InheritableThreadLocal` ensures async tasks (like sending emails, metrics publishing) know which tenant they're operating for.

**Risk:** Thread pool reuse can cause stale values if `clear()` is not called in a `finally` block. All usages in the codebase call `TenantContextHolder.clear()` in `finally` blocks.

---

## 6. What Makes This Project Special

Most Spring Boot projects built by junior developers are CRUD APIs with JWT login. Here's what TrustAuth does that's genuinely sophisticated:

| Feature | Why It's Impressive |
|---------|---------------------|
| FIDO2 / WebAuthn | No Spring Boot tutorial covers this. Requires understanding CBOR, COSE keys, attestation formats, sign counters. |
| Risk Engine with 6 signals | Weighted scoring, explainable factors, GeoIP lookup, Haversine formula for impossible travel detection |
| Transactional Outbox Pattern | Not in most tutorials. Shows understanding of distributed systems, eventual consistency, and Kafka reliability |
| Database-Per-Tenant | More complex than any shared-schema implementation. Shows understanding of multi-tenancy trade-offs |
| Multi-level caching | Caffeine (L1) + Redis (L2) for different use cases, with circuit breaker fallback |
| Streaming Export | `StreamingResponseBody` for OOM-safe CSV/JSON export of large audit datasets |
| DLT handling | `@RetryableTopic` + `@DltHandler` — shows production Kafka knowledge |
| RFC 7807 error format | Standard compliance, not ad-hoc error formats |
| RS256 JWT | Asymmetric, not symmetric. Shows understanding of key distribution |

---

## 7. Modules Quick Reference

| Module | Package | Key Classes | Responsibility |
|--------|---------|-------------|----------------|
| `fido2` | `com.trustauth.platform.fido2` | `Fido2RegisterService`, `Fido2LoginService`, `Fido2ChallengeService` | WebAuthn registration & login |
| `risk` | `com.trustauth.platform.risk` | `RiskEngine`, `GeoLookupService`, `ImpossibleTravelDetector`, `DeviceFingerprintService` | Risk scoring |
| `policy` | `com.trustauth.platform.policy` | `PolicyEngine`, `PolicyRule` | Access decision (ALLOW/STEP_UP/BLOCK) |
| `auth` | `com.trustauth.platform.auth` | `AuthService`, `JwtService`, `RefreshTokenService` | JWT issuance, rotation, revocation |
| `mfa` | `com.trustauth.platform.mfa` | `TotpService`, `TotpSecret` | TOTP RFC 6238, AES-256 encrypted secret |
| `event` | `com.trustauth.platform.event` | `AuthEventPublisher`, `OutboxProcessor`, `AuthEvent`, `AuthEventType` | Kafka publishing via Outbox Pattern |
| `audit` | `com.trustauth.platform.audit` | `AuditConsumer`, `AuditService`, `AuditExportService`, `AuditRetentionService`, `AuditStatsService` | Audit log persistence, query, export |
| `user` | `com.trustauth.platform.user` | `UserService`, `User` | Account management, lock/unlock |
| `security` | `com.trustauth.platform.security` | `TenantFilter`, `JwtAuthFilter`, `RateLimitFilter`, `CorrelationIdFilter` | Filter chain |
| `common` | `com.trustauth.platform.common` | `TenantContextHolder`, `TenantDataSourceRouter`, `GlobalExceptionHandler`, `KafkaRetryConfig` | Shared infrastructure |
| `magiclink` | `com.trustauth.platform.magiclink` | `MagicLinkService` | Email-based passwordless login |
| `sso` | `com.trustauth.platform.sso` | OAuth2 Client OIDC | Third-party IdP integration |
| `admin` | `com.trustauth.platform.admin` | Tenant management API | Admin operations |

---

## 8. The Critical Login Flow — Step by Step

This is the most important thing to know. Walk through this in an interview.

```
CLIENT                              SERVER
  │                                    │
  │── POST /api/v1/fido2/login/options ─►│ TenantFilter sets ThreadLocal
  │                                    │ RateLimitFilter: 10/min/IP check
  │◄── challengeId + challenge bytes ──│ SecureRandom 32 bytes
  │                                    │ Stored in Redis: {tenantId}:fido2:challenge:{challengeId}
  │                                    │ TTL = 5 minutes
  │
  │   [User authenticates: Touch ID, Face ID, YubiKey]
  │
  │── POST /api/v1/fido2/login/verify ─►│
  │   {challengeId, rawId,             │
  │    clientDataJSON,                 │ 1. GET+DELETE challenge from Redis (one-time use)
  │    authenticatorData,              │ 2. GeoLookup(ipAddress) → lat/lon/country/city
  │    signature}                      │ 3. DeviceFingerprint = SHA256(UA+AcceptLang+IP)
  │                                    │ 4. Load Fido2Credential by credentialId
  │                                    │ 5. Reconstruct Authenticator from stored publicKey (COSE)
  │                                    │ 6. WebAuthn4J.validate() → verify signature
  │                                    │ 7. Sign counter check (skip if either is 0)
  │                                    │ 8. Persist LoginHistory (success=true, geo data)
  │                                    │ 9. RiskEngine.evaluate() → score + level + factors
  │                                    │    - New device? +25
  │                                    │    - Failed velocity (3+ in 10min)? +20
  │                                    │    - Geo mismatch (new country)? +30
  │                                    │    - Impossible travel (>900km/h, >100km)? +50
  │                                    │    - Account recently locked? +20
  │                                    │    - Unusual hour (23:00-05:00 UTC)? +10
  │                                    │    score = min(sum, 100)
  │                                    │ 10. PolicyEngine.evaluate("LOGIN", riskLevel, factors, tenantId)
  │                                    │     → Caffeine cache lookup → DB query fallback
  │                                    │
  │                                    │    ┌─ ALLOW (0-30) ─────────────────────────────────┐
  │                                    │    │ AuthService.issueTokens(userId)                 │
  │                                    │    │  - JWT: RS256, 15min TTL                        │
  │                                    │    │  - Refresh token: UUID→client, SHA256→DB        │
  │◄── {accessToken, refreshToken} ───│    │ publishLoginSuccess → OutboxEvent               │
  │                                    │    └────────────────────────────────────────────────┘
  │                                    │
  │                                    │    ┌─ STEP_UP (31-60) ──────────────────────────────┐
  │                                    │    │ TotpService.generateChallenge(userId)           │
  │                                    │    │  - mfaToken (UUID) → Redis {tenantId}:mfa:{tok} │
  │◄── {action:"STEP_UP", mfaToken} ─│    │  - TTL = 5 minutes                             │
  │                                    │    │ publishMfaTriggered → OutboxEvent              │
  │── POST /api/v1/mfa/totp/verify ──►│    └────────────────────────────────────────────────┘
  │   {mfaToken, totpCode}             │
  │                                    │ Lookup mfaToken in Redis → get userId
  │                                    │ TOTP.verify(code, secret, window=1)
  │◄── {accessToken, refreshToken} ───│ Issue JWT on success
  │                                    │
  │                                    │    ┌─ BLOCK (61-100) ────────────────────────────────┐
  │◄── 403 RFC 7807 {                 │    │ PolicyBlockException(riskFactors)               │
  │     "type": "policy-block",       │    │ publishPolicyBlock → OutboxEvent               │
  │     "factors": [...],             │    └────────────────────────────────────────────────┘
  │     "title": "Access blocked"     │
  │    }                              │ 11. OutboxProcessor (every 5s) sends all PENDING
  │                                    │     outbox events to Kafka → AuditConsumer persists
```

---

## 9. What Would You Do Differently?

**Prepare this answer — interviewers always ask it.**

> "A few things I'd approach differently with hindsight:
>
> **1. OpenTelemetry distributed tracing from day one.** I implemented correlation IDs and propagate
> them through Kafka headers and MDC, but full trace spans — linking the FIDO2 assertion, risk
> evaluation, Kafka publish, and audit consumption into a single distributed trace — would have
> been invaluable for production debugging. Tempo or Jaeger with OTLP export.
>
> **2. Schema Registry for Kafka from day one.** I currently serialize `AuthEvent` to JSON. Schema
> evolution (adding a field) requires careful coordination. With Confluent Schema Registry + Avro,
> the schema is versioned, backward-compatible changes are validated at producer time, and the
> consumer gets compile-time safety.
>
> **3. Reactive/virtual threads for the Kafka consumer.** The audit consumer runs on Kafka's
> consumer thread pool. If the DB write is slow, it blocks a Kafka consumer thread, causing lag.
> Java 21 Virtual Threads or Project Loom would let us process thousands of messages concurrently
> with minimal thread overhead.
>
> **4. Separate read and write models for audit at day one.** I built the audit module with full
> CQRS and Elasticsearch for the read path. However, I'd wire up the Elasticsearch indexing as
> a separate consumer from the start rather than as a dual-write in the same consumer.
>
> **5. Multi-region active-passive from the architecture document.** Currently I documented the
> multi-region strategy but haven't had a chance to test cross-region Kafka replication. Apache
> MirrorMaker 2 for topic mirroring is the path forward."

---

## 10. Common Opening Questions & Model Answers

**Q: "Tell me about your most technically challenging experience in this project."**

> "The most technically interesting part was the Transactional Outbox Pattern. I had a subtle bug
> where one failed Kafka message would stop all subsequent messages from being processed because
> of a `break` statement in the loop. The fix was obvious once I found it — replace `break` with
> `continue` so each event processes independently — but finding it required understanding that
> Kafka's at-least-once delivery semantics could leave events in a PENDING state indefinitely.
> This led me to add retry counting and a FAILED status, so stuck events can be monitored and
> replayed."

**Q: "Why did you choose Spring Boot instead of [Node/Go/Python]?"**

> "For an authentication platform, Spring Boot's ecosystem is uniquely strong. Spring Security
> handles 80% of security concerns. Spring Data JPA + Hibernate for multi-datasource routing.
> Spring Kafka for Kafka integration. Spring Boot Actuator for production health/metrics. All
> of these exist and are battle-tested in Java. The type safety of Java also matters for auth
> code — a null pointer in a payment flow is bad; in auth code it can be a security vulnerability."

**Q: "How does this scale?"**

> "Several layers. The app is stateless — JWT validation doesn't need a session store, just the
> public key. So horizontal scaling is adding more instances behind a load balancer. Redis is
> already distributed — Bucket4j rate limiting, FIDO2 challenges, and JWT blocklist work correctly
> across multiple instances. For the database, each tenant is already isolated, so we could move
> high-volume tenants to dedicated PostgreSQL clusters. For Kafka, we'd add partitions to the
> audit topics to allow parallel consumer instances."

**Q: "What security vulnerabilities did you think about?"**

> "Several. Credential stuffing — mitigated by FIDO2 (no password to stuff), rate limiting, and
> IP-based rate buckets. Credential cloning — mitigated by sign counter checks. Token theft —
> mitigated by short JWT TTL (15 min), refresh token rotation, and Redis blocklist for logout.
> Tenant data leakage — mitigated by physical database isolation. TOTP brute force — mitigated
> by the opaque mfaToken pattern (can't target a userId directly). Replay attacks — mitigated by
> one-time challenge consumption from Redis. SQL injection — mitigated by JPA parameterized queries."
