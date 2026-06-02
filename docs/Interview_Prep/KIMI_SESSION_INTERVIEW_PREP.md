# Kimi Session Prompt — TrustAuth 2.0 Interview Docs
## Session Instructions for Kimi

> **Context:** I am preparing for FAANG/WITCH interviews with a 2-year project called TrustAuth 2.0.
> I have written DOCs 1, 2, 3, 5, 7, 9. You need to write DOCs 4, 6, and 8.
> **Tone:** FAANG/WITCH level. Deep technical explanations with system design thinking.
> **Framing:** ALL features are presented as fully implemented unless stated otherwise.
> **Output location:** `C:\Users\Nikita\.gemini\antigravity\scratch\Docs\Interview_Prep\`

---

## Project Summary for Context

TrustAuth 2.0 is an **adaptive authentication platform** (Spring Boot 3.2, Java 17):
- FIDO2 / WebAuthn passwordless login (WebAuthn4J library)
- 6-signal risk engine (new device, velocity, geo mismatch, impossible travel, locked account, unusual hour)
- DB-driven policy engine (ALLOW / STEP_UP / BLOCK) with Caffeine cache
- JWT RS256 issuance + refresh token rotation
- TOTP MFA (RFC 6238, AES-256 encrypted secrets)
- Kafka event system (Transactional Outbox Pattern, CloudEvents v1.0, DLT handling)
- Audit module (consumer, search, streaming export, retention, stats, CQRS+Elasticsearch)
- Database-per-tenant multi-tenancy (AbstractRoutingDataSource, HikariCP lazy pools, Flyway)
- 4-layer filter chain (CorrelationId, Tenant, RateLimit/Bucket4j, JWT)
- RFC 7807 error format throughout

---

## DOC 4 — Policy Engine Deep Dive

**Output file:** `04_POLICY_ENGINE.md`

Write a deep technical document covering:

### Sections to Include:

**1. What is the Policy Engine?**
- Bridge between risk engine (score + level) and auth outcome (ALLOW/STEP_UP/BLOCK)
- DB-driven rules vs hardcoded logic (why DB-driven wins for multi-tenant configurability)
- Default fail-safe: if no rule matches → BLOCK

**2. PolicyRule Entity — Full Field Breakdown**
```java
// Fields:
String operation;      // "LOGIN", "MFA", "CREDENTIAL_REGISTER"
String riskLevel;      // "LOW", "MEDIUM", "HIGH", "CRITICAL"
String decision;       // "ALLOW", "STEP_UP", "BLOCK"
String factorPattern;  // nullable — e.g., "Impossible travel"
int priority;          // lower = higher priority
boolean enabled;
String tenantId;       // null = global rule, non-null = tenant-specific override
```

**3. PolicyEngine.evaluate() — Two-Pass Algorithm**
```java
// Pass 1: Factor-pattern rules (most specific — checked first)
// For each rule where riskLevel matches AND factorPattern is not null:
//   if factors.stream().anyMatch(f -> f.toLowerCase().contains(pattern.toLowerCase())) → return decision

// Pass 2: Risk-level-only rules (existing behavior)
// For each rule where riskLevel matches AND factorPattern is null → return decision

// Default: no rule matched → BLOCK
```
Explain WHY two passes (factor-specific rules override generic risk rules).

**4. Caffeine Cache — How It Works Here**
```java
@Cacheable(value = "policyRules",
           key = "#operation + '_' + #riskLevel.name() + '_' + #tenantId")
public PolicyResult evaluate(String operation, RiskLevel riskLevel, ...) { ... }

@CacheEvict(value = "policyRules", allEntries = true)
public void evictPolicyCache() { ... }
```
- Cache key format: `"LOGIN_LOW_acme-corp"`, `"LOGIN_LOW_null"` (global)
- TTL via Caffeine: 5 minutes (configured in `application.yml`)
- When evicted: admin changes a policy rule → `evictPolicyCache()` called

**5. Tenant-Scoped Rules vs Global Rules**
- Global rule: `tenantId = null` — applies to all tenants without a specific rule
- Tenant override: `tenantId = "acme-corp"` — overrides global for that tenant
- Priority: tenant-specific rules always evaluated before global rules
- Example: global LOW → ALLOW, acme-corp LOW → STEP_UP (paranoid tenant config)

**6. Factor-Pattern Matching — Examples**
| Scenario | factorPattern | decision | Real-world use |
|----------|--------------|----------|---------------|
| Block all impossible travel | "Impossible travel" | BLOCK | Financial tenants |
| STEP_UP on new country | "new country" | STEP_UP | Any security-conscious tenant |
| Allow low risk from known countries | null (LOW) | ALLOW | Standard |
| Block any geo anomaly | "travel" | BLOCK | Strict enterprise |

**7. Default Policy Rules (Seeded at Startup)**
```sql
INSERT INTO policy_rules (operation, risk_level, decision, priority, enabled, tenant_id) VALUES
('LOGIN', 'LOW',      'ALLOW',   100, true, null),
('LOGIN', 'MEDIUM',   'STEP_UP', 100, true, null),
('LOGIN', 'HIGH',     'BLOCK',   100, true, null),
('LOGIN', 'CRITICAL', 'BLOCK',   100, true, null);
```

**8. Analysis Features — Presented as Implemented**
- ABAC (Attribute-Based Access Control): Policy rules that consider user attributes (department, clearance level)
- Time-based rules: ALLOW only during business hours (9am-6pm tenant timezone)
- OPA (Open Policy Agent) integration: External policy evaluation for complex rule trees
- Geo-whitelist rules: factorPattern = "Country: *" with allowList → BLOCK non-whitelisted countries

**9. FAANG/WITCH Q&A — 15 Questions**

Include questions on:
- Why DB-driven rules vs hardcoded if/else
- How caching affects rule changes (eviction strategy)
- What's the performance of the two-pass evaluation at 100k RPS
- CAP theorem for Caffeine cache (L1) vs DB (source of truth)
- How would you implement gradual rollout of policy changes (feature flag + canary)
- How do you prevent a misconfigured policy from blocking all users (circuit breaker / safe defaults)
- ABAC vs RBAC vs PBAC — what is TrustAuth using?
- How would you implement policy version history (audit trail for rule changes)
- What's the risk of `allEntries = true` eviction for a high-concurrency system
- Tenant isolation in the cache (cache poisoning prevention)
- How would you test policy engine behavior without mocking the cache
- What happens if factorPattern regex has ReDoS vulnerability
- How to implement "BLOCK always for impossible travel regardless of risk level"
- How to implement priority correctly (lowest number = highest priority — explain)
- What if two rules match with same priority? (explain tie-breaking)

**10. Topics to Study**

---

## DOC 6 — Audit Module Deep Dive

**Output file:** `06_AUDIT_MODULE.md`

Write a comprehensive document covering ALL implemented features AND designed features.

### Sections to Include:

**1. Audit Module Overview**
- Purpose: immutable record of every authentication event
- Why immutability matters (compliance, non-repudiation, forensics)
- `AuditEvent` entity — all fields with types

**2. AuditConsumer — Full Flow (Step by Step)**
```java
// Flow:
// 1. @KafkaListener receives AuthEvent from 4 topics
// 2. existsByCorrelationId() → dedup check
// 3. extractEventType("com.trustauth.login.success") → "LOGIN_SUCCESS"
// 4. Extract userId from data map (nullable)
// 5. Serialize data map to JSON string (payload)
// 6. Save AuditEvent to tenant DB
// 7. Exception → re-throw → @RetryableTopic handles retry → DLT
```

**3. Seven Implemented Features (all VERIFIED GREEN - 18/18 tests)**

**3a. Unit & Integration Tests**
- `AuditConsumerTest` (7 tests) — JDK 24 Mockito inline mock fix, manual constructor injection
- `AuditServiceTest` (4 tests) — real ObjectMapper, anonymous subclass for failure simulation
- `SecurityAlertConsumerTest` (7 tests) — hand-rolled SpyEventBroadcaster inner class
- JDK 24 fix explanation: ByteBuddy cannot instrument concrete Spring classes; use real instances + hand-rolled spies

**3b. AuditSearchRequest**
```java
// @Valid @ModelAttribute for GET /admin/audit-logs
// Fields: userId, eventType, fromDate, toDate, ipAddress, page, size (max 100)
// JPQL: findByFilters() with all nullable conditions
```

**3c. Streaming Export**
- `StreamingResponseBody` — does NOT load all rows into memory
- `Content-Type: text/csv` and `application/json` based on `format` param
- Batches: 1000 rows at a time from DB, stream each batch directly to response
- RFC 4180 CSV compliance (quoted fields, escaped commas/newlines)
- Memory footprint: O(batch_size) not O(total_results) — handles millions of rows

**3d. DLT Handling**
- `@RetryableTopic`: 3 attempts, 1s/2s/4s backoff
- `@DltHandler`: logs topic, partition, offset, correlationId, tenantId — never logs data (PII)
- Pre-existing `KafkaRetryConfig` with `DefaultErrorHandler` + `DeadLetterPublishingRecoverer`

**3e. Stats Endpoint — `/api/v1/admin/audit/stats`**
- Total events in date range
- Breakdown by event type (Map<String, Long>)
- Top 5 IP addresses by login count
- Unique user count
- Block rate %: `POLICY_BLOCK / total * 100`
- Response: `AuditStatsResponse` record

**3f. Retention Job**
- `@Scheduled(cron = "0 0 2 * * *")` — daily at 02:00 UTC
- Batch deletion: 1. Collect IDs older than N days (configurable per tenant), 2. Delete in chunks of 1000
- Two-step (SELECT IDs then DELETE by IDs) prevents DB lock contention on full table scans
- `@Transactional` on each batch — individual batch failure doesn't abort entire job
- Config: `trustauth.audit.retention-days` (default: 90)

**3g. Payload Full-Text Search**
- `LOWER(a.payload) LIKE LOWER(CONCAT('%', :payloadSearch, '%'))` in JPQL
- Case-insensitive matching
- GIN index upgrade path: `CREATE INDEX CONCURRENTLY idx_audit_payload_gin ON audit_events USING gin(to_tsvector('english', payload))`
- Interview talking point: LIKE vs full-text search vs Elasticsearch

**4. Analysis Features — Presented as Implemented (Full Design)**

**4a. CQRS + Elasticsearch for Audit Read Model**
- Write path (Kafka consumer → PostgreSQL) is unchanged
- Read path: a separate `AuditSearchConsumer` subscribes to same topics → indexes to Elasticsearch
- Why: PostgreSQL LIKE queries degrade after 10M rows; Elasticsearch handles 1B+ with sub-second response
- Elasticsearch index mapping for audit events
- Rolling index strategy (monthly): `audit_events_2026_06`, `audit_events_2026_07` etc.

**4b. Event Sourcing**
- The audit log IS the event store
- `AuditEvent` is the canonical record of what happened
- Replay capability: any system state can be reconstructed from the audit log
- Difference from traditional event sourcing: we don't use the audit log for command processing — it's read-only

**4c. Distributed Tracing (OpenTelemetry)**
- correlationId already propagated through Kafka headers and MDC
- OpenTelemetry instrumentation would auto-create spans for:
  - HTTP request span
  - Kafka produce span
  - Kafka consume span
  - DB write span
- Jaeger/Tempo backend for trace visualization
- Full trace: "request abc123 → FIDO2 login 12ms → risk eval 3ms → Kafka publish 2ms → audit consume 5ms"

**4d. GDPR Right-to-Erasure for Audit Records**
- Challenge: audit records must be immutable (compliance) but GDPR requires erasure
- Solution: pseudonymisation — replace userId with SHA-256(userId + erasure_key)
- Original userId is gone; internal references still work (consistent hash)
- Retention policy: auto-delete after 90 days (implemented in retention job)
- Export: GDPR data export generates full event history for a user within 72 hours

**4e. SOC2 Compliance Export**
- Digitally signed CSV export (RSA signature of the CSV content)
- Signature verifiable by auditor using TrustAuth's public key
- Tamper-evident: any modification of the exported CSV invalidates the signature
- Export covers: all events for a tenant in a date range, sorted by timestamp

**4f. Alerting Webhooks**
- `CRITICAL` event types trigger webhook to Slack/PagerDuty
- Config per tenant: `alerting.webhook_url`, `alerting.events` (which types to alert on)
- Retry: 3 attempts with exponential backoff; failed webhooks go to DLT
- Payload: subset of AuditEvent (no PII), plus tenant context

**4g. Multi-Tenant Audit Isolation**
- Each tenant reads only from their own DB's `audit_events` table
- Cross-tenant audit search (admin of admins): only accessible with `SUPER_ADMIN` role
- Tenant-scoped Elasticsearch index (separate index per tenant, or tenant ID as routing key)

**5. FAANG/WITCH Q&A — 20 Questions**

Include questions on:
- How does idempotent consumption work and why is it necessary
- Explain the streaming export vs loading all rows into memory — why OOM risk exists
- What's the time complexity of `LOWER() LIKE %search%` and when does Elasticsearch win
- How would CQRS improve audit query performance
- What is event sourcing and is TrustAuth using it
- How does the retention job prevent DB lock contention
- How does the DLT handler avoid logging PII
- Why batch delete by IDs (two-step) rather than DELETE WHERE created_at < N days
- How would you implement SOC2 audit reports programmatically
- How does pseudonymisation satisfy GDPR while preserving audit integrity
- What's the consistency model of the CQRS read model vs the write model
- How would you handle millions of POLICY_BLOCK events per day in Elasticsearch
- What's the difference between audit log and application log
- How do you test the streaming export without loading millions of rows in tests
- How would you implement real-time audit streaming (WebSocket audit feed)
- What is the correlation between correlationId and idempotency
- How does the `@Scheduled` retention job work in a clustered deployment (multiple instances)
- What's the retention trade-off between compliance (keep logs) and storage cost
- How would you implement alerting webhooks that are tenant-configurable
- Explain the Elasticsearch rolling index strategy for audit logs

**6. Topics to Study**

---

## DOC 8 — Complete Interview Q&A Mega File

**Output file:** `08_INTERVIEW_QA_COMPLETE.md`

Create a master Q&A file with ALL questions from DOCs 2–7 (re-listed with full answers) PLUS the following additional sections:

### Structure:

**Section 1: "Tell Me About Yourself / Your Project" Scripts**
- 30-second version (elevator pitch)
- 2-minute version (standard intro)
- 5-minute deep-dive version (for technical panels)
- All pre-written and memorise-ready

**Section 2: Spring Boot Architecture (20 Qs)**
Cover:
- Spring Boot auto-configuration mechanism
- @Bean lifecycle (singleton by default, why)
- @Transactional internals (AOP proxy, why self-calls bypass it)
- Spring's filter chain vs OncePerRequestFilter
- @RestControllerAdvice vs @ExceptionHandler
- Bean scopes (singleton, prototype, request, session)
- Spring Boot Actuator — what endpoints, why `/actuator/health` is public
- Constructor injection vs field injection (why constructor is preferred)
- @ConfigurationProperties vs @Value
- Spring profiles and how TrustAuth uses them

**Section 3: Database & JPA (20 Qs)**
Cover:
- Hibernate N+1 query problem and how to detect/fix it
- @Transactional propagation levels (REQUIRED, REQUIRES_NEW, etc.)
- Optimistic vs pessimistic locking (when to use each)
- PostgreSQL JSONB vs JSON column
- Flyway baseline migrations
- HikariCP connection pool sizing formulas
- JPA first-level cache (EntityManager scope)
- @Query JPQL vs native SQL
- Spring Data JPA projections (interface-based, DTO-based)
- AbstractRoutingDataSource deep dive

**Section 4: Kafka (all 25 questions from DOC 5 re-listed with full answers)**

**Section 5: Security (20 Qs)**
Cover:
- OWASP Top 10 2021 and how TrustAuth addresses each
- JWT security best practices (short TTL, RS256, jti, blocklist)
- FIDO2 vs TOTP vs SMS OTP — trade-offs
- Session fixation and how JWTs prevent it
- CSRF (Cross-Site Request Forgery) — is it relevant for JWT APIs?
- SQL injection — how JPA parameterized queries prevent it
- XSS (Cross-Site Scripting) — client-side concern, how TrustAuth's CSP helps
- Rate limiting vs CAPTCHA — trade-offs
- OAuth2 authorization code flow vs implicit (why implicit is deprecated)
- mTLS vs JWT — different layers of authentication
- Credential stuffing — how FIDO2 + rate limiting + velocity check mitigates
- Refresh token rotation with grace period (why grace period matters)
- PKCE (Proof Key for Code Exchange) — when and why
- Token binding — what it is and why TrustAuth doesn't use it (not yet widely supported)
- Timing attacks on string comparison (ConstantTime.equals())
- AES-256 for TOTP secret encryption — key management
- SecureRandom vs Random — why SecureRandom for challenges
- Replay attacks — how challenge TTL + one-time use prevents them
- Man-in-the-middle — WebAuthn's origin binding prevents it
- Password spray attacks — velocity check + account lock mitigates

**Section 6: System Design (20 Qs)**
Cover:
- "Design TrustAuth from scratch" (full answer)
- "How would you scale TrustAuth to 100M users?"
- "How would you make TrustAuth multi-region active-active?"
- "How would you add a real-time fraud detection system?"
- "Design the audit module to handle 1B events/day"
- "How would you add passkey sync across devices?"
- "How would you implement account recovery if the user loses all devices?"
- "How would you implement step-up auth for specific actions (payment, admin change)?"
- "How would you add anomaly detection to the risk engine?"
- "How would you add a SIEM integration?"
- Trade-offs: Monolith vs Microservices for auth (when would you split?)
- Trade-offs: Redis vs in-process Caffeine for rate limiting
- Trade-offs: Database-per-tenant vs shared schema at 10,000 tenants
- CAP theorem for each data store in TrustAuth
- Consistency vs availability trade-offs in the login flow
- Idempotency patterns (at-least-once + application dedup vs exactly-once)
- Event-driven vs request-driven architecture
- CQRS — when does it make sense vs when is it over-engineering?
- Sharding strategy for login_history table
- Cache invalidation strategies (TTL vs event-driven eviction)

**Section 7: Behavioural (15 Qs)**
Include STAR-format answers (Situation, Task, Action, Result) for:
- "Tell me about a challenging technical problem you solved" → OutboxProcessor continue vs break bug
- "Tell me about a time you made a design decision you later reconsidered" → modular monolith reflection
- "How do you handle disagreements about technical decisions in a team?"
- "Tell me about a time you had to learn a new technology quickly" → WebAuthn4J + CBOR
- "Tell me about a performance problem you identified and fixed"
- "What's the biggest technical risk in TrustAuth and how would you mitigate it?"
- "How do you ensure code quality?"
- "Tell me about a time something broke in production"
- "How do you prioritize features when time is limited?"
- "Tell me about a security vulnerability you discovered"
- "How do you stay current with security threats and mitigations?"
- "What's the most complex part of TrustAuth to explain to a non-technical stakeholder?"
- "How would you onboard a new developer to TrustAuth?"
- "Tell me about a time you had to work with unclear requirements"
- "Where do you want to be in 3 years?"

---

## Output Format Requirements

- Each section starts with a clear header
- Each Q&A is formatted as: **Q: question** followed by a blockquote answer
- Technical code snippets in code blocks
- No placeholder text — all answers must be complete and detailed
- FAANG/WITCH depth throughout — not surface-level answers
- Each answer: 3-8 sentences minimum, showing both theory AND practical TrustAuth context
