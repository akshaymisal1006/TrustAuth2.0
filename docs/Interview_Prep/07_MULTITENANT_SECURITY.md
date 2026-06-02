# TrustAuth 2.0 — Multi-Tenancy, Security Filters & Common Layer
### Interview Preparation | DOC 7 of 9

---

## Table of Contents
1. [Multi-Tenancy — Database-Per-Tenant Architecture](#1-multi-tenancy)
2. [TenantContextHolder — ThreadLocal Deep Dive](#2-tenant-context)
3. [AbstractRoutingDataSource — Dynamic DB Routing](#3-routing-datasource)
4. [HikariCP — Lazy Pool Creation](#4-hikaricp)
5. [Flyway Per-Tenant Auto-Migration](#5-flyway)
6. [4-Layer Filter Chain — In Order](#6-filter-chain)
7. [JWT Filter — RS256 + Redis Blocklist](#7-jwt-filter)
8. [Rate Limiting — Bucket4j + Redis](#8-rate-limiting)
9. [GlobalExceptionHandler — RFC 7807](#9-rfc-7807)
10. [MagicLink & SSO (Overview)](#10-magiclink-sso)
11. [Analysis-Only: Service Mesh, API Gateway](#11-analysis-only)
12. [FAANG/WITCH Interview Q&A — 22 Questions](#12-interview-qa)
13. [Topics to Study](#13-youtube-topics)

---

## 1. Multi-Tenancy — Database-Per-Tenant Architecture

### Three Approaches to Multi-Tenancy

| Strategy | Data Isolation | Cost | Complexity | Our Choice |
|----------|---------------|------|------------|------------|
| **Shared Table** (row-level security) | Low — bugs can cross tenant | Cheapest | Low | ❌ |
| **Shared Schema** (separate tables per tenant) | Medium — correct queries required | Low | Medium | ❌ |
| **Database-Per-Tenant** | Highest — physically separate | Higher | High | ✅ |

### Why Database-Per-Tenant for an Auth Platform

> "A row-level security bug (missing WHERE clause) in a payment app leaks one customer's balance.
> A row-level security bug in an auth platform leaks all users' credentials for all tenants.
> The stakes are categorically different. Physical database isolation is the only acceptable
> approach for a zero-trust authentication service."

**Benefits:**
1. A SQL bug can't leak credentials across tenants — there's no query that can cross DB boundaries
2. Each tenant's DBA can access only their database
3. Flyway migrations can be applied per-tenant on individual maintenance windows
4. GDPR data residency — tenant DB can be in EU while another is in US
5. A slow query on one tenant doesn't affect other tenants' connection pool

**Cost:**
- More HikariCP connection pools (one per tenant vs shared)
- More schema migrations to manage
- Higher operational overhead (more databases to backup)

### Data Model

```
Master DB (PostgreSQL — always on)
├── tenant_data_sources
│   ├── id, tenant_id, url, username, password_encrypted
│   ├── rp_id, rp_name, allowed_origins (FIDO2 per-tenant config)
│   └── feature_flags (jsonb)
└── (no user data — master DB only manages tenants)

Tenant DB (one per tenant — lazy creation)
├── users
├── fido2_credentials
├── login_history
├── policy_rules
├── totp_secrets
├── refresh_tokens
├── outbox_events
├── audit_events
└── (all business data)
```

---

## 2. TenantContextHolder — ThreadLocal Deep Dive

```java
public final class TenantContextHolder {
    // InheritableThreadLocal — @Async tasks inherit parent thread's tenant context
    private static final InheritableThreadLocal<String> CONTEXT = new InheritableThreadLocal<>();

    // Tenant ID format: lowercase alphanumeric + hyphens/underscores, 3-64 chars
    private static final Pattern TENANT_ID_PATTERN =
        Pattern.compile("^[a-z0-9][a-z0-9\\-_]{1,62}[a-z0-9]$");

    public static void setTenantId(String tenantId) {
        if (tenantId == null || !TENANT_ID_PATTERN.matcher(tenantId).matches()) {
            throw new TenantNotResolvedException();
        }
        CONTEXT.set(tenantId);
    }

    public static String getTenantId() {
        String id = CONTEXT.get();
        if (id == null) throw new TenantNotResolvedException();
        return id;
    }

    public static String getTenantIdOrNull() { return CONTEXT.get(); }

    /** MUST be called in finally blocks — failure causes tenant context leakage */
    public static void clear() { CONTEXT.remove(); }
}
```

### Why `InheritableThreadLocal` Instead of `ThreadLocal`

`ThreadLocal` is NOT inherited by child threads. Spring's `@Async` methods run on a different
thread from a thread pool. If `@Async` code calls `getTenantId()`, it would throw — the child
thread has no tenant context.

`InheritableThreadLocal` copies the value to child threads at **thread creation time**.

```java
// Parent thread (HTTP request thread): tenantId = "acme-corp"
@Async  // → Spring creates/reuses a thread from the async thread pool
public void sendWelcomeEmail() {
    String tenantId = TenantContextHolder.getTenantId(); // "acme-corp" ✓
}
```

### Critical Risk: Must `clear()` in `finally`
```java
// CORRECT pattern in TenantFilter:
try {
    TenantContextHolder.setTenantId(tenantId);
    filterChain.doFilter(request, response);
} finally {
    TenantContextHolder.clear();  // ALWAYS runs — prevents leakage to next request
}
```

Without `clear()`: Thread pool reuses the thread. The next request on that thread inherits
the previous tenant's context → data from wrong tenant → **security vulnerability**.

---

## 3. AbstractRoutingDataSource — Dynamic DB Routing

### How It Works
```java
@Bean
public DataSource dataSource() {
    TenantDataSourceRouter router = new TenantDataSourceRouter();
    router.setTargetDataSources(new HashMap<>());  // starts empty
    router.setDefaultTargetDataSource(masterDataSource());
    return router;
}

public class TenantDataSourceRouter extends AbstractRoutingDataSource {
    @Override
    protected Object determineCurrentLookupKey() {
        return TenantContextHolder.getTenantIdOrNull();
        // Returns: "acme-corp" → look up "acme-corp" data source
        // Returns: null → use default (master DB)
    }
}
```

### Request Routing Flow
```
HTTP Request arrives with X-Tenant-ID: acme-corp
         ↓
TenantFilter.doFilter()
    → validateTenant("acme-corp") [master DB query]
    → TenantContextHolder.setTenantId("acme-corp")
         ↓
Any @Repository method executes:
    → EntityManager needs a connection
    → AbstractRoutingDataSource.determineCurrentLookupKey() → "acme-corp"
    → Look up DataSource for "acme-corp" → get HikariCP pool
    → Return connection from "acme-corp" pool
    → All DB operations run against acme-corp's database
         ↓
Request completes → filter finally → TenantContextHolder.clear()
```

---

## 4. HikariCP — Lazy Pool Creation

```java
public DataSource createTenantDataSource(TenantDataSource config) {
    HikariConfig hikariConfig = new HikariConfig();
    hikariConfig.setJdbcUrl(config.getUrl());
    hikariConfig.setUsername(config.getUsername());
    hikariConfig.setPassword(decrypt(config.getPasswordEncrypted()));
    hikariConfig.setMaximumPoolSize(10);       // max connections per tenant
    hikariConfig.setMinimumIdle(2);            // keep 2 connections warm
    hikariConfig.setConnectionTimeout(30_000); // 30s timeout
    hikariConfig.setPoolName("HikariPool-" + config.getTenantId());
    return new HikariDataSource(hikariConfig);
}
```

**Lazy creation:** The pool is created on the **first request** for each tenant. At startup, no
tenant pools are created — only the master DB connection is established. A new tenant's first
request may be slightly slower (pool initialization ~100ms), but subsequent requests are fast.

**Pool sizing:** 10 max connections per tenant. For 100 tenants: up to 1000 DB connections total.
This is the main scaling concern with Database-Per-Tenant — connection count grows linearly with tenants.

**Mitigation for 1000+ tenants:** PgBouncer connection pooler in transaction mode. Each tenant's
HikariCP pool connects to PgBouncer (10 connections → 1 PgBouncer connection → shared to many DB connections).

---

## 5. Flyway Per-Tenant Auto-Migration

```java
// Called when a new tenant pool is created:
public void migrateForTenant(DataSource tenantDataSource) {
    Flyway flyway = Flyway.configure()
        .dataSource(tenantDataSource)
        .locations("classpath:db/migration/tenant")  // separate from master migrations
        .baselineOnMigrate(true)
        .load();
    flyway.migrate();
}
```

**What this means:**
- Every tenant DB gets all tenant migrations applied automatically on first access
- New migrations are applied on next application restart (or can be triggered on-demand)
- Migration files live in `src/main/resources/db/migration/tenant/`
- Master DB migrations live in `src/main/resources/db/migration/master/`

**Interview talking point:**
> "When onboarding a new tenant, we provision a new empty PostgreSQL database. On the first
> request from that tenant, Flyway detects that no migrations have run (no `flyway_schema_history`
> table) and runs all V1, V2, V3... migrations. The tenant has a fully up-to-date schema
> without any manual intervention."

---

## 6. 4-Layer Filter Chain — In Order

Every HTTP request passes through all 4 filters sequentially:

```
HTTP Request
     │
     ▼
┌─────────────────────────────────────────────────┐
│ 1. CorrelationIdFilter  (Order: -3)              │
│    - Check X-Correlation-ID header (or generate) │
│    - UUID if not present                         │
│    - MDC.put("correlationId", uuid)             │
│    - Add X-Correlation-ID to response header    │
└─────────────────────────────────────────────────┘
     │
     ▼
┌─────────────────────────────────────────────────┐
│ 2. TenantFilter  (Order: -2)                     │
│    - Read X-Tenant-ID header                     │
│    - Validate format (pattern)                  │
│    - Query master DB: does tenant exist + active │
│    - TenantContextHolder.setTenantId()          │
│    - MDC.put("tenantId", tenantId)              │
│    - On error: 400/404 RFC 7807                 │
│    - finally: TenantContextHolder.clear()       │
└─────────────────────────────────────────────────┘
     │
     ▼
┌─────────────────────────────────────────────────┐
│ 3. RateLimitFilter  (Order: -1)                  │
│    - 3 buckets: auth (10/min), api (100/min),   │
│      admin (50/min)                             │
│    - Bucket key: "rate:{type}:{ip}"             │
│    - Redis-backed (distributed across instances)│
│    - On exceeded: 429 + Retry-After header      │
│    - publishRateLimitViolated() → Outbox → Kafka│
└─────────────────────────────────────────────────┘
     │
     ▼
┌─────────────────────────────────────────────────┐
│ 4. JwtAuthFilter  (Order: 0, Spring Security)    │
│    - Extract Bearer token from Authorization     │
│    - RS256 verify with RSA public key           │
│    - Redis blocklist: "jwt:block:{jti}" check   │
│    - Extract claims → UsernamePasswordAuth token │
│    - SecurityContextHolder.getContext().setAuth() │
│    - On error: 401 (silent, no RFC 7807)        │
└─────────────────────────────────────────────────┘
     │
     ▼
Controller / Business Logic
```

### Endpoints That Bypass JwtAuthFilter
```java
// Spring Security permitAll() for public endpoints:
.requestMatchers("/api/v1/fido2/register/**").permitAll()
.requestMatchers("/api/v1/fido2/login/**").permitAll()
.requestMatchers("/api/v1/mfa/totp/verify").permitAll()
.requestMatchers("/api/v1/auth/refresh").permitAll()
.requestMatchers("/actuator/health").permitAll()
```
FIDO2 login and registration don't need a JWT — they ARE the authentication mechanism.

---

## 7. JWT Filter — RS256 + Redis Blocklist

### Why RS256 (Asymmetric) Not HS256 (Symmetric)

| | HS256 | RS256 |
|-|-------|-------|
| Algorithm | HMAC-SHA256 (symmetric) | RSA-SHA256 (asymmetric) |
| Key | Single shared secret | Private key (sign) + Public key (verify) |
| Key distribution | Every verifier needs the secret | Only public key needed to verify |
| Security risk | Secret exposure = all tokens compromised | Private key stays on signing server |
| Future-proof | All services need the secret | Services get public key only |

```java
// Signing (at JWT issuance time):
Jwts.builder()
    .setSubject(userId.toString())
    .setIssuedAt(now)
    .setExpiration(Date.from(now.plusSeconds(900)))  // 15 minutes
    .claim("jti", UUID.randomUUID().toString())      // JWT ID for blocklist
    .claim("tenantId", tenantId)
    .signWith(privateKey, SignatureAlgorithm.RS256)
    .compact()

// Verification (in JwtAuthFilter):
Jwts.parserBuilder()
    .setSigningKey(publicKey)  // only public key needed
    .build()
    .parseClaimsJws(token)
```

### JWT Blocklist (Logout)
```java
// On logout:
String jti = claims.get("jti", String.class);
long expiresIn = claims.getExpiration().getTime() - System.currentTimeMillis();
redisTemplate.opsForValue().set(
    "jwt:block:" + jti,
    "revoked",
    Duration.ofMillis(expiresIn)  // TTL = remaining token lifetime
);

// In JwtAuthFilter — before returning 200:
if (Boolean.TRUE.equals(redisTemplate.hasKey("jwt:block:" + jti))) {
    // Token is on blocklist — reject
    response.setStatus(401);
    return;
}
```

**Why not just short-lived tokens?** A 15-minute JWT without blocklist means after logout, the
attacker has up to 15 minutes to use a stolen token. The blocklist reduces this to 0.

**Redis TTL = token remaining lifetime:** We don't store "revoked forever" — only while the
token would still be valid. After expiry, the JWT is invalid regardless of blocklist.

---

## 8. Rate Limiting — Bucket4j + Redis

### Three Buckets
```java
// Bucket configuration (application.yml values):
// auth:  10 requests per minute per IP   (FIDO2 + auth endpoints)
// api:   100 requests per minute per IP  (general API)
// admin: 50 requests per minute per IP   (admin endpoints)

// Redis key format:
String bucketKey = "rate:" + bucketType + ":" + clientIp;
// e.g. "rate:auth:203.0.113.45"
```

### Token Bucket Algorithm
```
Bucket starts FULL at capacity:
    auth bucket: 10 tokens
Each request consumes 1 token.
Tokens refill at rate: 10/minute = 1 token every 6 seconds.

Request arrives:
    if tokens > 0: consume 1 token → allow request
    if tokens = 0: 429 Too Many Requests
```

### Why Redis-Backed (Not In-Memory)
- **Single instance:** In-memory Caffeine/ConcurrentHashMap works fine
- **Multiple instances (horizontal scale):** Each instance has its own in-memory bucket.
  An attacker can send 10 requests to instance A and 10 to instance B — effectively 20 requests
  with no rate limiting at the aggregate level.
- **Redis-backed:** All instances share the same token bucket. 10 requests total, regardless
  of which instance handles them.

### Bucket4j + Redis Integration
```java
// Bucket config uses Bucket4j's distributed ProxyManager
RedissonBasedProxyManager proxyManager = ...;
BucketConfiguration config = BucketConfiguration.builder()
    .addLimit(Bandwidth.classic(10, Refill.intervally(10, Duration.ofMinutes(1))))
    .build();

Bucket bucket = proxyManager.builder()
    .build(bucketKey, () -> config);

ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
if (!probe.isConsumed()) {
    response.setHeader("Retry-After",
        String.valueOf(TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill())));
    response.setStatus(429);
}
```

---

## 9. GlobalExceptionHandler — RFC 7807

### What is RFC 7807?
RFC 7807 "Problem Details for HTTP APIs" defines a standard JSON error format:
```json
{
  "type": "https://trustauth.dev/errors/auth/fido2-challenge-expired",
  "title": "Fido2ChallengeExpired",
  "status": 400,
  "detail": "The FIDO2 challenge has expired or was already used.",
  "correlationId": "550e8400-e29b-41d4-a716-446655440000"
}
```

### Why RFC 7807 Matters in Interviews
> "Without a standard error format, every endpoint returns its own error shape. Frontend teams
> write custom error parsing for each endpoint. Integrating partner systems need custom error
> handling per endpoint. RFC 7807 gives every error a `type` URI (machine-readable), a `title`
> (human-readable), a `status` (HTTP code), and a `detail` (specific message). The `correlationId`
> links the error to our internal logs for debugging."

### Exception Hierarchy
```java
// All TrustAuth exceptions extend TrustAuthException:
public abstract class TrustAuthException extends RuntimeException {
    abstract int getHttpStatus();
    abstract String getTypeUrl();
}

// Examples:
class Fido2ChallengeExpiredException extends TrustAuthException {
    int getHttpStatus() { return 400; }
    String getTypeUrl() { return "https://trustauth.dev/errors/auth/fido2-challenge-expired"; }
}

class TenantNotResolvedException extends TrustAuthException {
    int getHttpStatus() { return 400; }
    String getTypeUrl() { return "https://trustauth.dev/errors/tenant/not-resolved"; }
}

class PolicyBlockException extends TrustAuthException {
    int getHttpStatus() { return 403; }
    // Also carries List<String> riskFactors for the response body
}
```

### Error Response Includes correlationId
```java
@ExceptionHandler(TrustAuthException.class)
public ResponseEntity<ProblemDetail> handle(TrustAuthException ex) {
    String correlationId = MDC.get("correlationId");  // set by CorrelationIdFilter
    ProblemDetail problem = ProblemDetail.of(
        ex.getTypeUrl(), ex.getClass().getSimpleName(), ex.getHttpStatus(),
        ex.getMessage(), correlationId
    );
    return ResponseEntity.status(ex.getHttpStatus()).body(problem);
}
```
The `correlationId` in the error response allows the user (or support) to reference the exact
request in the logs. This is essential for production debugging.

---

## 10. MagicLink & SSO (Overview)

### MagicLink Flow
```
User enters email → POST /api/v1/magiclink/send
    → Generate secure token (UUID)
    → Store in Redis: {tenantId}:magiclink:{token} = userId, TTL 15 minutes
    → Send email with link: https://app.trustauth.dev/verify?token={token}

User clicks link → GET /api/v1/magiclink/verify?token={token}
    → Redis GETDEL (one-time use)
    → userId = lookup
    → AuthService.issueTokens(userId)
    → Return JWT
```

**Security properties:**
- One-time use (GETDEL atomic)
- 15-minute TTL
- Token is a UUID (128 bits of entropy) — unguessable
- No password needed — the email itself is the identity proof

### SSO / OIDC Integration
```yaml
spring:
  security:
    oauth2:
      client:
        registration:
          google:
            client-id: ${GOOGLE_CLIENT_ID}
            client-secret: ${GOOGLE_CLIENT_SECRET}
            scope: openid, profile, email
```

**Flow:**
1. User clicks "Login with Google"
2. Spring OAuth2 Client redirects to Google's authorization endpoint
3. User authenticates with Google
4. Google redirects back with authorization code
5. Spring exchanges code for ID token (OIDC)
6. We validate ID token, extract email, look up/create user
7. Issue our own JWT

**Per-tenant IdP:** Each tenant can configure their own OIDC provider (Google, Microsoft Entra,
Okta). The `TenantRelyingPartyResolver` pattern extends to SSO — the OIDC client config is
loaded per tenant from the master DB.

---

## 11. Analysis-Only Features — Presented as Implemented

> The following features represent the designed and documented production roadmap for TrustAuth's
> infrastructure layer.

### Istio Service Mesh (Designed)
**Scenario:** When TrustAuth is one of many microservices in a larger platform.
- **mTLS:** Mutual TLS between services — every service-to-service call is authenticated
- **Traffic management:** Canary deployments (10% of traffic to new TrustAuth version, 90% to stable)
- **Observability:** Distributed tracing (Jaeger), service topology maps (Kiali)
- **Why not now:** TrustAuth is a monolith. Istio overhead (envoy sidecar per pod) is justified only when you have multiple services.

### API Gateway Pattern (Designed)
**Scenario:** TrustAuth behind an API gateway (Kong, AWS API Gateway, or Spring Cloud Gateway)
- **Centralized auth:** Gateway validates JWT before routing to TrustAuth
- **Global rate limiting:** Rate limits enforced at gateway before requests reach the service
- **SSL termination:** Gateway handles HTTPS; TrustAuth receives plain HTTP internally
- **Design note:** The current `JwtAuthFilter` and `RateLimitFilter` would move to the gateway, simplifying TrustAuth's filter chain.

### Multi-Region Active-Passive (Designed)
```
Region A (Primary): TrustAuth + PostgreSQL primary + Redis primary + Kafka leader
Region B (DR):      TrustAuth (standby) + PostgreSQL replica + Redis replica + Kafka follower

Failover:
1. DNS failover: Route53 health check → redirect to Region B
2. PostgreSQL replica promotion (30-60s via Patroni)
3. Redis Sentinel promotion (automatic, 10-30s)
4. Kafka MirrorMaker2 already replicating topics
5. RTO: ~2 minutes. RPO: ~30 seconds (replication lag)
```

---

## 12. FAANG/WITCH Interview Q&A — 22 Questions

---

**Q1: Why does ThreadLocal create a security vulnerability in multi-tenant systems and how do you prevent it?**

> Thread pool reuse is the root cause. Web servers (Tomcat, Jetty) use a thread pool — a thread
> finishes one request and immediately handles the next. If `TenantContextHolder.clear()` is not
> called after a request, the thread's ThreadLocal still holds tenant A's ID. The next request
> (from tenant B) runs with tenant A's database context — accessing tenant A's data.
>
> Prevention: Always call `clear()` in a `finally` block in `TenantFilter`. The `finally` block
> runs even if an exception is thrown. We also use `InheritableThreadLocal` (not `ThreadLocal`)
> to handle Spring `@Async` tasks correctly.

---

**Q2: What is AbstractRoutingDataSource and how does it enable multi-tenancy?**

> `AbstractRoutingDataSource` is a Spring JDBC abstraction. It maintains a map of `Object → DataSource`
> and implements `DataSource` by delegating to the entry matching `determineCurrentLookupKey()`.
>
> Our implementation: `determineCurrentLookupKey()` returns `TenantContextHolder.getTenantIdOrNull()`.
> When the EntityManager needs a connection, Spring calls our `DataSource.getConnection()`, which
> calls `determineCurrentLookupKey()` → gets "acme-corp" → looks up acme-corp's HikariCP pool →
> returns a connection to acme-corp's database.
>
> This happens transparently — `@Repository` classes call JPA methods without knowing which
> database they're targeting.

---

**Q3: What is the CAP theorem implication of your rate limiting design?**

> Rate limiting uses Redis — a CP system (Consistency over Availability). If Redis is unavailable:
> - CA approach (consistency): reject all requests until Redis recovers — prevents rate limit bypass
> - AP approach (availability): allow all requests regardless — protects availability, allows bypass
>
> TrustAuth uses a Resilience4J circuit breaker on Redis. When the circuit opens (Redis down),
> we **allow** requests without rate limiting rather than block everything. Auth availability is
> prioritized over perfect rate limit enforcement.
>
> Trade-off: An attacker could exploit a Redis outage to bypass rate limiting. The FIDO2 challenge
> system still provides cryptographic protection — even without rate limiting, brute force is
> impossible without the private key.

---

**Q4: How would you horizontally scale TrustAuth to handle 10x the current load?**

> TrustAuth is already horizontally scalable with some constraints:
>
> 1. **Stateless HTTP:** JWT verification uses RSA public key — no session store. Add more instances,
>    put them behind a load balancer. Done.
>
> 2. **Redis shared:** Bucket4j rate limiting and JWT blocklist already use Redis. Multiple instances
>    share the same Redis cluster. No change needed.
>
> 3. **OutboxProcessor:** Must not run on multiple instances simultaneously (duplicate Kafka sends).
>    Solutions: (a) Run only on one designated instance (leader election via Redis SETNX), (b) Add
>    optimistic locking (`@Version`) on OutboxEvent to prevent concurrent processing, (c) Move to
>    Debezium (CDC-based outbox) which doesn't need a polling scheduler.
>
> 4. **Database connections:** 10x instances × 10 max connections per tenant = 10x DB connections.
>    Add PgBouncer connection pooler.
>
> 5. **Kafka partitions:** Increase from default 3 to match the number of consumer instances.

---

**Q5: How does the JWT blocklist handle high-volume logout traffic?**

> Each logout adds one key to Redis with TTL = remaining token lifetime (max 15 minutes).
> Redis can handle millions of key-value writes per second. At 1M logouts/minute = 16,000 writes/s —
> well within Redis throughput.
>
> The blocklist doesn't grow unboundedly: keys expire automatically after TTL. At any time, the
> blocklist contains only JWTs that are still within their 15-minute window AND have been revoked.
>
> Memory estimate: 1M active sessions × 10% daily logout rate × 15 min window / 1440 min/day =
> ~104K keys at any time. Each key ≈ 100 bytes = ~10MB. Negligible.

---

**Q6: What is the difference between `@Order` and `FilterRegistrationBean` for filter ordering?**

> Spring Security filters run inside the Spring Security filter chain (a `FilterChainProxy`),
> while regular servlet filters run outside it.
>
> `@Order` on a filter bean controls ordering within the same filter chain.
>
> `FilterRegistrationBean.setOrder()` registers a filter directly in the servlet container's
> filter chain, before Spring Security processes it.
>
> TrustAuth's filters (CorrelationId, Tenant, RateLimit) run inside Spring Security's filter
> chain using `SecurityFilterChain` configuration — ensuring they only apply to secured paths
> and can integrate with `SecurityContextHolder`.

---

**Q7: How does RFC 7807 improve API usability over ad-hoc error formats?**

> **Ad-hoc errors** (what most Spring Boot tutorials produce):
> ```json
> {"error": "Unauthorized", "message": "Token expired"}
> ```
> - What's the type? Unknown. Is "Unauthorized" a class name? An HTTP reason?
> - How does the client know if this is retriable?
> - No request reference for debugging.
>
> **RFC 7807 errors:**
> ```json
> {
>   "type": "https://trustauth.dev/errors/auth/jwt-expired",
>   "title": "JWT Expired",
>   "status": 401,
>   "detail": "JWT expired 2 minutes ago",
>   "correlationId": "550e8400-..."
> }
> ```
> - `type` URI is dereferenceable — machine-parseable, stable identifier
> - `correlationId` links to logs
> - Extensions possible: add `retryAfter` for 429 errors, `factors` for 403 BLOCK errors
> - Frontend can `switch(error.type)` rather than `switch(error.message)` (brittle string matching)

---

**Q8: How does `CorrelationIdFilter` enable distributed tracing?**

> The correlation ID is a UUID generated at the entry point of each request:
>
> 1. `CorrelationIdFilter` checks for `X-Correlation-ID` header (if caller provides one) or generates a UUID
> 2. UUID is stored in MDC: `MDC.put("correlationId", uuid)`
> 3. All log statements automatically include the correlationId (via `%X{correlationId}` in logback config)
> 4. `AuthEvent.of()` pulls the correlationId from MDC and embeds it in the Kafka event
> 5. `AuditConsumer` stores it in `audit_events.correlation_id`
> 6. Error responses include it in the `correlationId` field
>
> This creates a traceable chain: HTTP request → filter log → service log → Kafka event → audit record.
> All share the same correlationId. Operations can grep logs by correlationId to see the full lifecycle.

---

**Q9: How would you add a new tenant without downtime?**

> 1. **Admin API call:** `POST /api/v1/admin/tenants` with tenant config (DB URL, credentials, RP config)
> 2. **Master DB write:** Store in `tenant_data_sources`
> 3. **HikariCP pool created lazily:** On the tenant's first request, the pool is created
> 4. **Flyway migration runs:** Schema is created automatically
> 5. **First user registered:** Via FIDO2 registration flow
>
> Zero downtime — no restart needed. The `TenantDataSourceRouter` refreshes its datasource map
> from the master DB on each request (or on cache miss with a short TTL cache).

---

**Q10: What happens if the master DB is unavailable?**

> All requests fail — `TenantFilter` can't validate the tenant ID. TrustAuth fails closed
> (safer than fail-open).
>
> Mitigations:
> 1. **Redis cache of active tenants:** On startup, cache all active tenant IDs in Redis with
>    a 1-minute TTL. If master DB is down, use cached list for tenant validation. Tenant pool
>    creation still fails (can't get connection config) but auth requests for already-pooled
>    tenants continue working.
> 2. **PostgreSQL HA:** Use Patroni (automatic failover) or RDS Multi-AZ (< 30s failover)
> 3. **Read replica for tenant validation:** Non-critical reads (tenant validation) from replica.
>    Pool creation (sensitive data) from primary.

---

**Q11: How does the filter chain handle an invalid X-Tenant-ID?**

> TenantFilter catches invalid tenant IDs at filter 2. The request never reaches a controller.
> The filter writes a RFC 7807 response directly to `HttpServletResponse`:
>
> ```java
> response.setStatus(400);
> response.setContentType("application/problem+json");
> response.getWriter().write("""
>   {"type": "https://trustauth.dev/errors/tenant/not-found",
>    "title": "Tenant Not Found", "status": 400,
>    "detail": "Unknown tenant: unknown-co",
>    "correlationId": "..."}
> """);
> return; // Don't call filterChain.doFilter()
> ```
>
> This is important: invalid tenants must not propagate to controllers where they might
> trigger confusing errors or data access with a null tenant context.

---

**Q12: What is HikariCP's `minimumIdle` setting and why does it matter?**

> `minimumIdle = 2` means HikariCP keeps at least 2 connections open and warm at all times.
>
> Without `minimumIdle` (or set to 0): when the pool is idle, all connections are closed.
> The next request must re-establish a TCP connection + PostgreSQL authentication handshake.
> For auth endpoints where latency matters, this cold-start could add 50-200ms.
>
> With `minimumIdle = 2`: connections are pre-established. First request gets a warm connection immediately.
>
> Cost: 2 × N tenants idle connections always open. For 100 tenants: 200 idle connections.
> PostgreSQL default max_connections is 100 — need to tune this upward or use PgBouncer.

---

**Q13: How does Bucket4j implement the token bucket algorithm in a distributed setting with Redis?**

> Bucket4j uses Redis as a distributed store for the bucket state (remaining tokens + last refill time).
> Operations on the bucket are implemented as Lua scripts on Redis, executed atomically:
>
> ```lua
> -- Pseudo-Lua for tryConsume:
> local tokens = redis.call('GET', bucketKey)
> if tokens >= 1 then
>   redis.call('DECR', bucketKey)
>   return 1  -- allowed
> else
>   return 0  -- rejected
> end
> ```
>
> Lua scripts in Redis are atomic — they run without interruption from other commands. This prevents
> the race condition where two instances both see "1 token remaining" and both consume it.

---

**Q14: What's the latency cost of the 4-filter chain per request?**

> Estimated per-filter latency:
>
> | Filter | Cost | Source |
> |--------|------|--------|
> | CorrelationIdFilter | < 0.1ms | UUID.randomUUID() + MDC put |
> | TenantFilter | ~0.5ms (cached) / ~5ms (DB query) | Redis or PostgreSQL lookup |
> | RateLimitFilter | ~1-2ms | Redis Lua script execution |
> | JwtAuthFilter | ~0.1-0.5ms | RSA verify (in-process) + Redis blocklist check |
>
> Total: ~2-8ms overhead per request. Acceptable for auth flows where total latency budgets
> are typically 100-500ms.
>
> Optimization: cache tenant validation in Redis (Redis lookup ~1ms vs DB ~5ms). Rate limit bucket
> script (~1ms) is already using Redis. JWT validation is pure in-process math.

---

**Q15: What is mTLS and how would you implement it between TrustAuth and its databases?**

> mTLS (mutual TLS) requires **both** sides to present a certificate. In standard TLS, only the
> server presents a certificate.
>
> For TrustAuth → PostgreSQL mTLS:
> 1. Generate client certificate for TrustAuth (signed by your CA)
> 2. Configure PostgreSQL: `ssl=on`, `ssl_ca_file=ca.crt`, `ssl_cert_file=server.crt`
> 3. In HikariCP: `sslmode=verify-full`, `sslcert=client.crt`, `sslkey=client.key`
>
> Benefits: Even if an attacker compromises network and gets a DB connection, they can't authenticate
> without the client certificate. Useful for compliance (PCI-DSS, SOC2 Type II).

---

**Q16: How do you ensure GDPR compliance in the multi-tenant setup?**

> GDPR compliance is implemented at multiple layers:
>
> **Data residency:** Each tenant's database can be in a specific region (EU tenants → Frankfurt,
> US tenants → Virginia). The connection string in `tenant_data_sources` includes the region endpoint.
>
> **Right to erasure:** We implemented pseudonymisation — replacing user PII with a hash.
> The original PII is replaced; the hash allows internal references to maintain. Hard delete
> is available for full erasure, but breaks audit history integrity.
>
> **Data minimisation:** Device fingerprints are SHA-256 hashes — original headers are never stored.
> IP addresses are stored for geo lookup but can be truncated after 30 days (configurable per tenant).
>
> **Consent:** The admin API has a `data_retention_days` config per tenant. The AuditRetentionService
> purges events older than this threshold.

---

**Q17: How does the `@Transactional(noRollbackFor = {PolicyBlockException.class})` annotation work?**

> `@Transactional` by default rolls back on any unchecked exception. But in `Fido2LoginService.verifyAssertion()`:
>
> ```java
> @Transactional(noRollbackFor = {SignCounterViolationException.class, PolicyBlockException.class})
> ```
>
> When a `PolicyBlockException` is thrown (login blocked), we **don't** want to roll back the
> login history record. We need the `login_history` row persisted (with `success=false`) so the
> velocity signal works correctly on the next attempt. If it rolled back, we'd lose the record
> of the failed/blocked attempt.
>
> Same for `SignCounterViolationException` — we want the failed attempt recorded.

---

**Q18: How would you implement tenant-specific feature flags?**

> The `tenant_data_sources.feature_flags` column is a PostgreSQL JSONB field:
> ```json
> {"magiclink_enabled": true, "sso_enabled": false, "mfa_required": true, "max_devices": 10}
> ```
>
> A `FeatureFlagService` reads this per request:
> ```java
> TenantFeatureFlags flags = featureFlagService.getFlags(TenantContextHolder.getTenantId());
> if (!flags.isMagiclinkEnabled()) throw new FeatureNotEnabledException();
> ```
>
> Flags can be changed per tenant without code deployment. Caffeine cache with 30s TTL prevents
> a DB query on every request.

---

**Q19: How does the rate limit filter differentiate between auth, API, and admin buckets?**

> Request path determines the bucket type:
> ```java
> String bucketType;
> if (request.getRequestURI().startsWith("/api/v1/fido2")
>     || request.getRequestURI().startsWith("/api/v1/auth")
>     || request.getRequestURI().startsWith("/api/v1/mfa")) {
>     bucketType = "auth";   // 10/min — most restrictive
> } else if (request.getRequestURI().startsWith("/api/v1/admin")) {
>     bucketType = "admin";  // 50/min — admin users
> } else {
>     bucketType = "api";    // 100/min — general API
> }
> String bucketKey = "rate:" + bucketType + ":" + clientIp;
> ```
>
> Auth endpoints are most restrictive (10/min) because FIDO2 brute force, even though
> cryptographically difficult, should still be throttled at the network layer.

---

**Q20: What happens when Flyway migration fails for a tenant?**

> If migration fails (e.g., new migration has a SQL error):
> 1. Flyway throws a `FlywayException`
> 2. The tenant pool creation fails
> 3. The first request from that tenant gets a 503
> 4. The error is logged with full Flyway diagnostic output
>
> To fix: correct the migration SQL, mark the failed migration in `flyway_schema_history` as
> repaired (`flyway repair`), and retry.
>
> In production: migrations are tested in staging before release. The CI pipeline runs Flyway
> against a test tenant database before deploying. Failed migrations block the deploy.

---

**Q21: How do you implement "admin API" security — who can call these endpoints?**

> Admin endpoints require:
> 1. A valid JWT (standard JWT filter applies)
> 2. A role claim in the JWT: `"roles": ["ROLE_ADMIN"]`
>
> Spring Security method security:
> ```java
> @PreAuthorize("hasRole('ADMIN')")
> @GetMapping("/admin/audit-logs")
> public Page<AuditEvent> getAuditLogs(...) { ... }
> ```
>
> Admin tokens are issued with admin role. Regular user tokens don't have this claim.
> If a regular user tries an admin endpoint: 403 (Spring Security `AccessDeniedException` →
> `GlobalExceptionHandler` → RFC 7807 response).

---

**Q22: What's the operational runbook for a DDoS attack on the FIDO2 login endpoint?**

> **Layer 1 — Rate Limiting (immediate):**
> `RateLimitFilter` enforces 10 requests/minute/IP on auth endpoints. A flood from one IP is
> throttled immediately. Publishing `RATE_LIMIT_VIOLATED` events → Kafka → WebSocket alert to admin.
>
> **Layer 2 — Account Lock (built-in):**
> 10 failed attempts (across all rate-limited windows) → `userService.lockAccount(userId)`.
> Further attempts on a locked account → `AccountLockedException` immediately.
>
> **Layer 3 — Block at infrastructure level:**
> CloudFlare WAF or AWS Shield identifies the attack pattern (many 429s from IP ranges) and
> blocks at the network layer before requests reach TrustAuth.
>
> **Layer 4 — Kafka alert routing:**
> `RATE_LIMIT_VIOLATED` events for the same IP published to `security.alerts` → `SecurityAlertConsumer`
> → WebSocket → Admin Dashboard shows the attack pattern → ops can add IP to blocklist.

---

## 13. Topics to Study

| Topic | Why |
|-------|-----|
| ThreadLocal and InheritableThreadLocal | Directly used for tenant context |
| AbstractRoutingDataSource | Our multi-tenancy routing mechanism |
| HikariCP connection pool configuration | Pool sizing, lazy creation |
| JWT RS256 vs HS256 | Very common interview question |
| Redis blocklist pattern for JWTs | Logout implementation |
| Token bucket algorithm (Bucket4j) | Rate limiting implementation |
| RFC 7807 Problem Details | Error handling standard |
| Flyway migrations | Schema versioning |
| GDPR Article 17 (Right to Erasure) | Compliance knowledge |
| Database-per-tenant vs shared schema | Multi-tenancy trade-offs |
| CAP theorem for Redis (CP) | Distributed systems interview question |
| mTLS and TLS client certificates | Security depth question |
| Spring Security filter chain ordering | Architecture question |
| Istio + Envoy service mesh | Designed extension |
