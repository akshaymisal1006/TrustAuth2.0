# TrustAuth 2.0 — Kafka & Event System Deep Dive
### Interview Preparation | DOC 5 of 9

> Kafka questions are among the **most common at FAANG/WITCH interviews**. Know this module cold.

---

## Table of Contents
1. [System Overview — Why Events?](#1-overview)
2. [CloudEvents v1.0 — AuthEvent Record](#2-cloudevents)
3. [AuthEventType — 19 Event Types & Topic Routing](#3-event-types)
4. [Transactional Outbox Pattern — The Core Design](#4-outbox-pattern)
5. [OutboxProcessor — The Scheduler](#5-outbox-processor)
6. [Kafka Topics — 4 Channels](#6-kafka-topics)
7. [DLT — Dead Letter Topic Handling](#7-dlt)
8. [AuditConsumer — Idempotent Consumption](#8-audit-consumer)
9. [SecurityAlertConsumer — Real-Time Alerts](#9-security-alert-consumer)
10. [Kafka Lag Monitoring](#10-kafka-lag)
11. [Exactly-Once and At-Least-Once Semantics](#11-delivery-semantics)
12. [FAANG/WITCH Interview Q&A — 25 Questions](#12-interview-qa)
13. [Topics to Study](#13-youtube-topics)

---

## 1. System Overview — Why Events?

### The Problem Without Events
Without Kafka, a failed audit write could fail the login:
```
User authenticates → ALLOW → write to audit_events → DB write fails → throw exception → user gets error
```
This is wrong. A failed audit log should never block a successful authentication.

### The Solution: Event-Driven Decoupling
```
User authenticates → ALLOW → write to outbox_events (same transaction) → return JWT ✓
                                        ↓ (async, 5s delay max)
                              OutboxProcessor → Kafka → AuditConsumer → audit_events
```
Key insight: **The login transaction commits independently of Kafka**. If Kafka is down, the
user gets their JWT. The event waits in the outbox table until Kafka recovers.

### Architecture at a Glance
```
AuthEventPublisher
    ↓ (same DB transaction)
OutboxEvent (tenant DB table)
    ↓ @Scheduled every 5s
OutboxProcessor
    ↓ KafkaTemplate.send()
    ├── auth.events      → AuditConsumer
    ├── tenant.lifecycle → AuditConsumer
    ├── credential.events → AuditConsumer
    └── security.alerts  → AuditConsumer + SecurityAlertConsumer
```

---

## 2. CloudEvents v1.0 — AuthEvent Record

TrustAuth follows the CloudEvents v1.0 specification — an industry-standard event envelope.

```java
public record AuthEvent(
    @JsonProperty("specversion") String specversion,     // always "1.0"
    @JsonProperty("type")        String type,            // "com.trustauth.login.success"
    @JsonProperty("source")      String source,          // "/fido2/login"
    @JsonProperty("id")          String id,              // UUID — event ID
    @JsonProperty("time")        OffsetDateTime time,    // ISO-8601 timestamp
    @JsonProperty("correlationId") String correlationId, // from MDC, for tracing
    @JsonProperty("tenantId")    String tenantId,        // current tenant
    @JsonProperty("data")        Map<String,Object> data // event payload
) {}
```

### Factory Method
```java
// Creates a fully-wired AuthEvent from MDC context
AuthEvent event = AuthEvent.of(AuthEventType.LOGIN_SUCCESS, "/fido2/login", Map.of(
    "userId", userId,
    "riskScore", score,
    "riskLevel", level
));
```
`correlationId` is pulled from MDC — set by `CorrelationIdFilter` at request entry. If null,
a new UUID is generated. This propagates the request's trace ID through to the Kafka event
and into the audit record.

### Why CloudEvents?
- **Standardized envelope:** Any consumer knows exactly where to find the event type, time, source
- **Interoperability:** Future consumers (analytics, SIEM, etc.) consume without custom parsing
- **Extensible:** `data` is a freeform Map — each event type puts its own payload here

---

## 3. AuthEventType — 19 Event Types & Topic Routing

```java
public enum AuthEventType {
    LOGIN_SUCCESS, LOGIN_FAILURE,
    MFA_TRIGGERED, MFA_SUCCESS, MFA_FAILURE,
    POLICY_BLOCK,
    RATE_LIMIT_VIOLATED,
    TOKEN_REVOKED, TOKEN_REFRESHED,
    FIDO2_CREDENTIAL_REGISTERED, FIDO2_CREDENTIAL_DELETED,
    TOTP_ENROLLED, TOTP_UNENROLLED,
    ACCOUNT_LOCKED, ACCOUNT_UNLOCKED,
    TENANT_PROVISIONED, TENANT_SUSPENDED, TENANT_DELETED,
    SUSPICIOUS_IP_DETECTED;

    // Converts to CloudEvents type format: LOGIN_SUCCESS → "com.trustauth.login.success"
    public String toCloudEventType() {
        return "com.trustauth." + name().toLowerCase().replace('_', '.');
    }

    // Routes to the appropriate Kafka topic
    public String topic() {
        return switch (this) {
            case TENANT_PROVISIONED, TENANT_SUSPENDED, TENANT_DELETED
                    -> "tenant.lifecycle";
            case FIDO2_CREDENTIAL_REGISTERED, FIDO2_CREDENTIAL_DELETED,
                 TOTP_ENROLLED, TOTP_UNENROLLED
                    -> "credential.events";
            case ACCOUNT_LOCKED, ACCOUNT_UNLOCKED, RATE_LIMIT_VIOLATED,
                 SUSPICIOUS_IP_DETECTED, POLICY_BLOCK
                    -> "security.alerts";
            default -> "auth.events";            // LOGIN_*, MFA_*, TOKEN_*
        };
    }
}
```

### Topic → Event Types Map

| Topic | Event Types | Consumers |
|-------|------------|-----------|
| `auth.events` | LOGIN_SUCCESS, LOGIN_FAILURE, MFA_TRIGGERED, MFA_SUCCESS, MFA_FAILURE, TOKEN_REVOKED, TOKEN_REFRESHED | AuditConsumer |
| `tenant.lifecycle` | TENANT_PROVISIONED, TENANT_SUSPENDED, TENANT_DELETED | AuditConsumer |
| `credential.events` | FIDO2_CREDENTIAL_REGISTERED, FIDO2_CREDENTIAL_DELETED, TOTP_ENROLLED, TOTP_UNENROLLED | AuditConsumer |
| `security.alerts` | ACCOUNT_LOCKED, ACCOUNT_UNLOCKED, RATE_LIMIT_VIOLATED, SUSPICIOUS_IP_DETECTED, POLICY_BLOCK | AuditConsumer + SecurityAlertConsumer |

---

## 4. Transactional Outbox Pattern — The Core Design

### The Problem It Solves
Without the Outbox Pattern:
```java
// This is UNSAFE:
@Transactional
public void login() {
    db.save(loginResult);           // ← DB commits
    kafkaTemplate.send(event);      // ← if this fails, audit event is lost
}
// What if Kafka is down? The login happened but the event is never sent.
// What if the app crashes after DB commit but before Kafka send? Same problem.
```

### The Outbox Solution
```java
// SAFE — both operations are in the SAME transaction:
@Transactional
public void login() {
    db.save(loginResult);           // ← DB write #1
    db.save(OutboxEvent.from(event)); // ← DB write #2 (same transaction)
}
// Both commit together, or both roll back. Kafka is decoupled entirely.
```

### OutboxEvent Entity
```java
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id UUID id;
    String topic;           // "auth.events", "security.alerts", etc.
    String partitionKey;    // usually tenantId — determines Kafka partition
    String payload;         // JSON-serialized AuthEvent
    String status;          // PENDING → PROCESSED | FAILED
    int retryCount;         // incremented on each failed Kafka send
    OffsetDateTime createdAt;
    OffsetDateTime processedAt;
}
```

### Delivery Guarantees
| Scenario | Result |
|----------|--------|
| DB commit OK, Kafka UP | Event sent immediately in next processor run (≤5s) |
| DB commit OK, Kafka DOWN | Event stays PENDING until Kafka recovers |
| DB rollback (any reason) | OutboxEvent also rolled back — no orphaned event |
| App crash after DB commit | On restart, OutboxProcessor finds PENDING events and resends |
| Kafka send fails repeatedly | After MAX_RETRIES (5), status = FAILED — requires operator intervention |

---

## 5. OutboxProcessor — The Scheduler

```java
@Scheduled(fixedDelay = 5000)  // every 5 seconds
public void processOutboxEvents() {
    // Iterate ALL active tenants
    for (Object tenantKey : tenantDataSourceRouter.getActiveTenants().keySet()) {
        String tenantId = (String) tenantKey;
        try {
            TenantContextHolder.setTenantId(tenantId);
            processTenantOutboxEvents(tenantId);
        } catch (Exception e) {
            log.error("Error processing outbox for tenant {}", tenantId, e);
        } finally {
            TenantContextHolder.clear();  // CRITICAL — must clear in finally
        }
    }
}

private static final int MAX_RETRIES = 5;

private void processTenantOutboxEvents(String tenantId) {
    List<OutboxEvent> pendingEvents = outboxEventRepository
        .findByStatusOrderByCreatedAtAsc("PENDING");  // ordered for FIFO delivery

    for (OutboxEvent event : pendingEvents) {
        try {
            AuthEvent payload = objectMapper.readValue(event.getPayload(), AuthEvent.class);
            kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), payload).get();
            // .get() makes it synchronous — we need to know if it succeeded

            event.setStatus("PROCESSED");
            event.setProcessedAt(OffsetDateTime.now());
            outboxEventRepository.save(event);
        } catch (Exception e) {
            int retries = event.getRetryCount() + 1;
            event.setRetryCount(retries);
            if (retries >= MAX_RETRIES) {
                event.setStatus("FAILED");
            }
            outboxEventRepository.save(event);
            // KEY DESIGN: continue — one failed event does NOT stall the queue
        }
    }
}
```

### Critical Bug Fixed: `continue` Not `break`
> **Original bug:** A `break` statement on event failure would stop processing all subsequent
> events. If event #1 failed, events #2–N would never be sent.
>
> **Fix:** `continue` — each event is independent. Event #1 failing doesn't block event #2.
>
> This is a common real-world distributed systems bug. Mention it in interviews!

### Why `.get()` (Synchronous Kafka Send)?
`kafkaTemplate.send(...)` returns a `ListenableFuture<SendResult>`. Without `.get()`:
- The send is asynchronous — the method returns before Kafka confirms receipt
- If the thread moves on, we can't tell if the send succeeded
- We'd mark the event PROCESSED even if Kafka rejected it

With `.get()`:
- We block until Kafka acknowledges (or throws)
- Only then do we mark PROCESSED
- Trade-off: adds latency, but correctness is more important here

---

## 6. Kafka Topics — 4 Channels

### Topic Configuration (application.yml)
```yaml
spring:
  kafka:
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
    consumer:
      group-id: audit-service-group
      auto-offset-reset: earliest
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        spring.json.trusted.packages: com.trustauth.platform.event
        spring.json.value.default.type: com.trustauth.platform.event.dto.AuthEvent
```

### KRaft Mode (No ZooKeeper)
TrustAuth runs Kafka in KRaft mode (Kafka 3.7+). ZooKeeper is removed from the architecture:
- Simpler deployment (1 less service to manage)
- Faster controller failover
- No ZooKeeper-specific operational overhead

### Partition Key = tenantId
`kafkaTemplate.send(topic, partitionKey, payload)` where `partitionKey = tenantId`.

Why: All events for the same tenant go to the same Kafka partition → **ordered delivery within tenant**. Events across tenants are distributed across partitions for parallelism.

---

## 7. DLT — Dead Letter Topic Handling

### Two Layers of Retry in TrustAuth

**Layer 1: Outbox Processor Retry**
- Outbox processor retries failed Kafka sends (up to 5 times, ~25s total)
- If Kafka is persistently down, events accumulate in PENDING status

**Layer 2: `@RetryableTopic` on AuditConsumer**
```java
@RetryableTopic(
    attempts = "3",
    backoff = @Backoff(delay = 1000, multiplier = 2),  // 1s, 2s, 4s
    dltTopicSuffix = ".DLT",
    topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
    autoCreateTopics = "false"
)
@KafkaListener(
    topics = {"auth.events", "tenant.lifecycle", "credential.events", "security.alerts"},
    groupId = "audit-service-group"
)
public void consume(AuthEvent event) { ... }
```

After 3 retry attempts (1s, 2s, 4s = 7s total), the message is routed to `.DLT` topic.

**Layer 3: Global Error Handler (`KafkaRetryConfig`)**
```java
@Bean
public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<?,?> kafkaTemplate) {
    ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(3);
    backOff.setInitialInterval(1000L);
    backOff.setMultiplier(2.0);
    backOff.setMaxInterval(4000L);

    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
    handler.setRetryListeners((record, ex, deliveryAttempt) ->
        log.warn("Retry attempt {} for record topic={} partition={} offset={}: {}",
            deliveryAttempt, record.topic(), record.partition(), record.offset(), ex.getMessage())
    );
    return handler;
}
```

### DLT Handler
```java
@DltHandler
public void handleDlt(
        AuthEvent event,
        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
        @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
        @Header(KafkaHeaders.OFFSET) long offset,
        @Header(KafkaHeaders.EXCEPTION_MESSAGE) String errorMessage) {

    log.error("AUDIT DLT: topic={} partition={} offset={} correlationId={} tenantId={} error={}",
        topic, partition, offset,
        event.correlationId(), event.tenantId(), errorMessage);
    // NOTE: Never log event.data() — may contain PII (userId, ipAddress)
}
```

**DLT structure:**
- Topic name: e.g., `auth.events.DLT` (suffix with index: `auth.events-dlt-0`)
- Headers contain original exception + stack trace
- Operations team can inspect DLT, investigate, and replay messages if needed

### DLT Replay Strategy
For replaying DLT messages:
1. Inspect DLT topic with Kafka UI / akhq
2. Fix the root cause (e.g., schema mismatch, DB unavailable)
3. Use a replay consumer group that reads from DLT and re-produces to the original topic

---

## 8. AuditConsumer — Idempotent Consumption

```java
@KafkaListener(
    topics = {"auth.events", "tenant.lifecycle", "credential.events", "security.alerts"},
    groupId = "audit-service-group"
)
public void consume(AuthEvent event) {
    try {
        // 1. Idempotency check — deduplication
        String correlationId = event.correlationId();
        if (correlationId != null && auditEventRepository.existsByCorrelationId(correlationId)) {
            log.debug("Duplicate event skipped correlationId={}", correlationId);
            return;
        }

        // 2. Extract event type: "com.trustauth.login.success" → "LOGIN_SUCCESS"
        String eventType = extractEventType(event.type());

        // 3. Extract userId from data map
        UUID userId = event.data().get("userId") != null
            ? UUID.fromString(event.data().get("userId").toString()) : null;

        // 4. Persist AuditEvent
        AuditEvent auditEvent = new AuditEvent();
        auditEvent.setEventType(eventType);
        auditEvent.setUserId(userId);
        auditEvent.setCorrelationId(correlationId);
        auditEvent.setTenantId(event.tenantId() != null ? event.tenantId() : "system");
        auditEvent.setPayload(objectMapper.writeValueAsString(event.data()));
        auditEventRepository.save(auditEvent);

    } catch (Exception e) {
        log.error("Failed to process audit event correlationId={}", event.correlationId(), e);
        // Exception is swallowed — re-throw to trigger @RetryableTopic retry mechanism
    }
}
```

### Why Idempotency?
Kafka provides **at-least-once delivery** — the same message may be delivered multiple times:
- Consumer commits offset after processing, but crashes before commit → redelivered
- Network partition causes producer to retry → duplicate message

Without idempotency: the same login event would create two audit records.  
With `existsByCorrelationId()`: the second delivery is detected and skipped.

### CloudEvent Type → Enum Conversion
```java
// "com.trustauth.login.success" → "LOGIN_SUCCESS"
private String extractEventType(String cloudEventType) {
    String[] parts = cloudEventType.split("\\.");
    // Take last 2 parts: ["login", "success"] → "LOGIN_SUCCESS"
    String secondLast = parts[parts.length - 2];
    String last = parts[parts.length - 1];
    return (secondLast + "_" + last).toUpperCase();
}
```

---

## 9. SecurityAlertConsumer — Real-Time Alerts

```java
@KafkaListener(topics = "security.alerts", groupId = "security-alert-group")
public void onAlert(AuthEvent event) {
    try {
        eventBroadcaster.broadcast(event);  // → /topic/security-events (all admins)

        if (HIGH_SEVERITY_TYPES.contains(event.type())) {
            eventBroadcaster.broadcastCritical(event);  // → /topic/critical-alerts (popup)
        }
    } catch (Exception e) {
        log.error("Failed to process security alert correlationId={}", event.correlationId(), e);
    }
}

private static final Set<String> HIGH_SEVERITY_TYPES = Set.of(
    "com.trustauth.account.locked",
    "com.trustauth.policy.block",
    "com.trustauth.rate.limit.violated",
    "com.trustauth.suspicious.ip.detected"
);
```

### WebSocket Broadcast
```java
messagingTemplate.convertAndSend("/topic/security-events", event);    // all security events
messagingTemplate.convertAndSend("/topic/critical-alerts", event);    // high severity only
```
Admin UI connects to these STOMP/WebSocket topics and shows real-time alerts.

### Two Consumer Groups
- `audit-service-group` — reads from all 4 topics → persists to DB
- `security-alert-group` — reads only from `security.alerts` → WebSocket broadcast

Two separate consumer groups means both consumers process **every** message independently.
Kafka tracks offsets per consumer group.

---

## 10. Kafka Lag Monitoring

```java
// Micrometer gauge: emits the consumer group lag to Prometheus
meterRegistry.gauge("kafka.consumer.lag",
    Tags.of("topic", topic, "groupId", groupId),
    lagValue);
```

**Kafka lag** = number of messages produced but not yet consumed.

Lag > threshold triggers a Grafana alert:
- Normal: lag < 100 (near-real-time)
- Warning: lag 100–1000 (processing slowdown)
- Critical: lag > 1000 (consumer is stuck or overwhelmed)

Causes of lag:
1. DB write slowdown (AuditConsumer blocked on save)
2. Kafka partition imbalance (all traffic on one partition)
3. Consumer crash (no active consumer for the group)

---

## 11. Exactly-Once and At-Least-Once Semantics

### What TrustAuth Uses: At-Least-Once
```
Producer: acks=all (default Spring Kafka) — waits for all ISR replicas to acknowledge
Consumer: auto-commit disabled — explicit offset commit after processing
```

**At-least-once:** Every message is delivered to the consumer at least once. Duplicates possible.

**Why not Exactly-Once (EOS)?**
- Requires Kafka transactions on both producer and consumer
- Higher latency (transaction coordination overhead)
- Requires idempotent producers (`enable.idempotence=true`)
- Complex configuration — easy to misconfigure

**Our mitigation for duplicates:** `existsByCorrelationId()` in AuditConsumer. This achieves
*effective* exactly-once at the application level without Kafka EOS complexity.

### Offset Commit Strategy
```yaml
spring.kafka.consumer.enable-auto-commit: false  # explicit commit only
spring.kafka.listener.ack-mode: RECORD          # commit after each record
```
After `consume()` returns (no exception), Spring Kafka commits the offset. If an exception
is thrown, the offset is NOT committed → retry on the same message.

---

## 12. FAANG/WITCH Interview Q&A — 25 Questions

---

**Q1: What is the Transactional Outbox Pattern and why did you implement it?**

> The Transactional Outbox Pattern solves the dual-write problem in distributed systems. Normally,
> if you write to a database AND publish to Kafka in the same request, you can't guarantee atomicity:
> the DB write could succeed but the Kafka publish fail, leaving them out of sync.
>
> The Outbox Pattern writes the event to a `outbox_events` table in the **same database transaction**
> as the business operation. A separate scheduled processor reads PENDING events and sends them to
> Kafka. This guarantees: if the DB transaction commits, the event will eventually reach Kafka.
> If it rolls back, the event also rolls back. Kafka is completely decoupled from the transaction.

---

**Q2: What's the difference between at-least-once and exactly-once delivery in Kafka?**

> **At-least-once:** Every message is delivered to consumers at least once. If a consumer crashes
> after processing but before committing the offset, it will reprocess the same message after restart.
> Duplicates are possible — mitigated by idempotent consumers.
>
> **Exactly-once (EOS):** Kafka Transactions API ensures every message is processed exactly once.
> The producer writes with a transaction ID; the consumer reads committed messages only; the consumer
> commits offset transactionally with the processing result. No duplicates, no losses.
>
> EOS is more complex and has higher latency. TrustAuth uses at-least-once with `existsByCorrelationId()`
> for application-level idempotency — achieving the same outcome with simpler configuration.

---

**Q3: How does your consumer handle duplicate messages from Kafka?**

> Before processing any event, the `AuditConsumer` checks:
> ```java
> if (auditEventRepository.existsByCorrelationId(correlationId)) {
>     return; // already processed
> }
> ```
> The `correlationId` is the request's unique ID, propagated from the HTTP filter through MDC
> into the CloudEvent. It's stored in `audit_events.correlation_id` with a unique constraint.
>
> This is a classic idempotency pattern — using a business key (not a Kafka message ID) for
> deduplication. Kafka message IDs change on retry; correlationId is stable.

---

**Q4: Why does the `OutboxProcessor` use `.get()` (synchronous) on the Kafka send?**

> `kafkaTemplate.send()` returns a Future. Without `.get()`:
> - The method returns immediately, fire-and-forget
> - We can't detect if Kafka rejected the message
> - We'd mark the event PROCESSED even if it failed
>
> With `.get()`, we block until Kafka confirms the message was written. Only then do we mark
> PROCESSED. If Kafka throws (e.g., topic not found, broker unavailable), we catch the exception,
> increment `retryCount`, and let the processor retry on the next 5-second cycle.

---

**Q5: What is Kafka consumer group and why do you have two different groups?**

> A consumer group is a logical unit of one or more consumers that together consume from a set of
> partitions. Kafka assigns each partition to exactly one consumer in the group. All groups receive
> all messages — groups don't compete, they each get their own copy.
>
> TrustAuth has:
> - `audit-service-group` — reads all 4 topics → persists to audit DB
> - `security-alert-group` — reads only `security.alerts` → WebSocket broadcast
>
> Both groups receive every message on `security.alerts`. The two consumers serve different purposes
> (persistence vs real-time broadcast) and we don't want one to block the other.

---

**Q6: What happens if the OutboxProcessor crashes mid-batch?**

> The processor processes events one at a time. For each event:
> - If Kafka send succeeds → `status = PROCESSED`, event saved
> - If Kafka send fails → `retryCount++`, event saved
>
> If the processor crashes (JVM crash, OOM) mid-batch:
> - PROCESSED events are already committed to DB — they won't be re-sent
> - Events not yet reached in the batch remain PENDING — they'll be picked up on restart
> - Events in progress (Kafka sent but status not yet saved): the Kafka message may be delivered,
>   but the OutboxEvent stays PENDING → on restart, it's sent again → AuditConsumer's
>   `existsByCorrelationId` deduplication handles the duplicate

---

**Q7: What is Kafka KRaft mode and why did you choose it?**

> KRaft (Kafka Raft) is Kafka's self-managed metadata mode, replacing ZooKeeper. Introduced in
> Kafka 2.8, production-stable since 3.3.
>
> **Without KRaft:** Need to run ZooKeeper (separate cluster), with its own quorum (3 or 5 nodes),
> separate monitoring, and operational complexity.
>
> **With KRaft:** Kafka manages its own metadata via the Raft consensus protocol. One less service,
> simpler deployment, faster controller failover (seconds vs minutes), and no ZooKeeper-specific bugs.
>
> For TrustAuth's scale (single deployment), KRaft reduces infrastructure from 6+ services to 3
> (Kafka + 2 brokers).

---

**Q8: How does partitioning affect ordering guarantees in your system?**

> Kafka guarantees ordered delivery **within a partition** — not across partitions.
>
> TrustAuth uses `tenantId` as the partition key. All events for a given tenant go to the same
> partition, ensuring FIFO ordering per tenant. This is important for audit — you need to know
> whether ACCOUNT_LOCKED happened before or after LOGIN_FAILURE for the same tenant.
>
> Events across tenants are in different partitions — no cross-tenant ordering guarantee is needed.
>
> **Trade-off:** If one tenant has 100x the event volume, their partition is a hotspot. For
> very high-volume tenants, we'd sub-partition by `tenantId:userId`.

---

**Q9: How would you handle schema evolution in your AuthEvent record?**

> Currently: JSON serialization with Jackson. Adding a new field is backward-compatible (old
> consumers ignore unknown fields with `@JsonIgnoreProperties(ignoreUnknown=true)`).
>
> Removing a field is a breaking change — old consumers expect it. Strategy: deprecate the field
> (keep it, mark it `@Deprecated`), run both versions, then remove in the next major release.
>
> **Better approach (designed):** Confluent Schema Registry + Avro. The schema is registered with
> a version number. Forward and backward compatibility are enforced at schema registration time —
> you can't register a schema that breaks existing consumers. Producers embed the schema ID in
> each message; consumers look it up and deserialize correctly.

---

**Q10: What is `@RetryableTopic` and how does it differ from the global error handler?**

> `@RetryableTopic` is a Spring Kafka annotation that creates retry topics automatically:
> - `auth.events-retry-0`, `auth.events-retry-1`, ... for each retry attempt
> - After max retries, routes to `auth.events.DLT`
>
> It works at the **listener method level** — specific to one consumer's retry behavior.
>
> `DefaultErrorHandler` (global) works at the **container level** — applies to all listeners.
> It uses `ExponentialBackOffWithMaxRetries` before sending to `DeadLetterPublishingRecoverer`.
>
> In TrustAuth, both are configured: `@RetryableTopic` gives per-listener control; the global
> handler is a safety net for any listener that doesn't have explicit retry config.

---

**Q11: What's the risk of having `fixedDelay = 5000` in OutboxProcessor?**

> Two risks:
>
> 1. **Audit latency:** Login events are visible in the audit log up to 5 seconds after login.
>    For real-time security monitoring, 5s delay is acceptable. If you need sub-second visibility,
>    consider `fixedDelay = 500` (100ms → 500ms trade-off between DB load and latency).
>
> 2. **Multiple instances:** If TrustAuth runs as multiple instances (horizontal scaling), each
>    instance runs OutboxProcessor. Two instances could pick up the same PENDING event simultaneously
>    → duplicate Kafka sends → duplicate audit records. The `existsByCorrelationId` idempotency
>    handles this, but we also add an optimistic lock (`@Version`) or status CAS update to prevent
>    double-processing at the outbox level.

---

**Q12: How would you implement the Saga pattern for a multi-step auth flow?**

> The current auth flow is synchronous (not a saga). But if we needed distributed compensation:
>
> Example: "Issue token AND charge billing AND notify webhook" as a saga:
> 1. `IssueToken` → success → emit `TOKEN_ISSUED` event
> 2. `ChargeBilling` (another service) → consumes `TOKEN_ISSUED` → charges → emits `BILLING_OK`
> 3. `NotifyWebhook` → consumes `BILLING_OK` → fires webhook
>
> On failure at step 2: compensating transaction emits `TOKEN_REVOKE` → our service revokes token.
>
> For TrustAuth's current scope (single service), sagas aren't needed. The mention shows you
> understand event-driven microservice patterns.

---

**Q13: What is consumer lag and how do you monitor it?**

> Consumer lag = number of unprocessed messages in a partition = `lastProducedOffset - lastCommittedOffset`.
>
> High lag means the consumer is falling behind the producer. Causes: slow processing (DB writes),
> partition imbalance, consumer thread starvation, consumer crash.
>
> TrustAuth monitors via Micrometer gauge → Prometheus scrape → Grafana alert. Alert thresholds:
> - Warning: lag > 100 (notify on-call)
> - Critical: lag > 1000 (page incident team)
>
> Can also monitor with: `kafka-consumer-groups.sh --describe --group audit-service-group`

---

**Q14: How do you test Kafka consumers without a running Kafka cluster?**

> Three approaches:
>
> 1. **`@EmbeddedKafka` (spring-kafka-test):** Starts an in-process Kafka broker for unit/integration
>    tests. No Docker required. Fast, but limited to single-node behavior.
>
> 2. **Testcontainers + Kafka:** Spins up a real Kafka Docker container for integration tests.
>    Full multi-partition behavior. Slower but more realistic.
>
> 3. **Unit tests with mocked consumers:** Extract business logic from the `@KafkaListener` method
>    into a service class. Test the service directly without Kafka. The listener is just a thin adapter.
>
> TrustAuth uses approach 3 for unit tests (AuditConsumerTest, SecurityAlertConsumerTest) and
> approach 2 for integration tests (`AuditConsumerIntegrationTest` via Testcontainers).

---

**Q15: What's the purpose of `partitionKey` in the outbox pattern?**

> The `partitionKey` determines which Kafka partition receives the message. TrustAuth uses `tenantId`:
> ```java
> kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), payload)
> //                        topic         partitionKey              value
> ```
>
> Kafka hashes the partition key and assigns the message to a partition:
> `partition = murmur2(partitionKey) % numPartitions`
>
> Same `tenantId` → same partition → ordered delivery for that tenant.
> Different tenants → different partitions → parallel processing.

---

**Q16: How does the SecurityAlertConsumer's WebSocket broadcast work under load?**

> `SimpMessagingTemplate.convertAndSend()` sends to all WebSocket clients subscribed to the topic.
> For 1000 concurrent admin users, this means 1000 WebSocket messages per security alert.
>
> Scaling concern: if the broker has 100,000 security.alerts per second and 1000 admin sessions,
> that's 100M WebSocket messages/second — unrealistic for a single server.
>
> Mitigation (designed): Rate-limit the WebSocket broadcast. Buffer events (sliding window of 100ms)
> and send a batch summary rather than individual events. Admin UI shows "47 new events in the last
> 100ms" rather than 47 individual popups.

---

**Q17: What is `auto-offset-reset: earliest` and when would you use `latest`?**

> `earliest`: When a new consumer group starts (no committed offsets), start from the beginning of
> the topic. This means a newly deployed AuditConsumer will process all historical messages.
>
> `latest`: Start from the most recent message. Historical messages are skipped.
>
> TrustAuth uses `earliest` for the AuditConsumer because we want to ensure all audit events
> are persisted, even if the consumer is deployed after events were produced.
>
> `latest` is appropriate for: real-time dashboards (only care about now), notification systems
> (historical alerts are irrelevant), or when the topic is a high-volume event stream where
> replaying from the start would take hours.

---

**Q18: How would you implement idempotent Kafka producers?**

> `enable.idempotence=true` on the producer config:
> ```yaml
> spring.kafka.producer.properties.enable.idempotence: true
> ```
> This adds a producer ID and sequence number to each message. The broker deduplicates within a
> session (same producer ID + sequence). If the producer retries a failed send, the broker
> recognizes the duplicate and doesn't write it twice.
>
> This protects against network-level duplicates (producer sends, times out, retries — broker
> got both). Combined with consumer idempotency (`existsByCorrelationId`), we have end-to-end
> dedup protection.

---

**Q19: What happens to Kafka messages produced before a topic is created?**

> If `autoCreateTopics = "false"` (our `@RetryableTopic` config), Kafka will throw an exception
> when trying to send to a non-existent topic. In the OutboxProcessor, this becomes a caught
> exception → `retryCount++` → eventually FAILED status.
>
> Topics must be created before the application starts. In production: Kafka admin scripts or
> Terraform. In development: `docker-compose` creates topics at startup.
>
> Setting `autoCreateTopics = "false"` is intentional — auto-created topics use default
> partition/replication settings that may not match production requirements.

---

**Q20: How would you implement message priority in Kafka?**

> Kafka does not support message priority natively (unlike RabbitMQ). Options:
>
> 1. **Multiple topics by priority:** `auth.events.critical`, `auth.events.high`, `auth.events.normal`.
>    Consumers poll critical topic first.
>
> 2. **Consumer polling bias:** Consumer explicitly calls `poll()` on high-priority topic more
>    frequently using `pause()/resume()` on low-priority partitions.
>
> 3. **Separate consumer groups with different lag targets:** Critical consumer group has stricter
>    lag SLAs (alert at lag > 10); normal consumer group at lag > 1000.
>
> For TrustAuth: `security.alerts` is already separate from `auth.events`. SecurityAlertConsumer
> handles security events with WebSocket broadcast — the existing topic structure provides priority
> differentiation.

---

**Q21: What is ISR (In-Sync Replicas) and how does `acks=all` relate to it?**

> **ISR:** The set of replicas that are fully caught up with the leader. Typically: all configured
> replicas, unless a replica falls behind.
>
> **`acks=all` (acks=-1):** The producer waits for acknowledgment from ALL ISR replicas before
> considering the send successful. This is the strongest durability guarantee.
>
> Spring Kafka's default: `acks=1` (leader only). TrustAuth configures `acks=all` for auth events
> — we can't afford to lose an audit trail due to leader failure.
>
> Trade-off: higher latency (waiting for all ISR replicas), but no data loss on leader crash.

---

**Q22: How do you handle a poison pill message (a message that always fails processing)?**

> A poison pill is a message that causes the consumer to throw an exception every time it processes
> it — malformed JSON, schema mismatch, unexpected data.
>
> Without DLT handling, a poison pill would block the consumer forever (retry loop, lag grows to ∞).
>
> TrustAuth's handling:
> 1. `@RetryableTopic` retries 3 times (7s total)
> 2. After 3 failures, routes to `.DLT` topic
> 3. `@DltHandler` logs the message details for investigation
> 4. Consumer continues to the next message — poison pill is quarantined in DLT
>
> Operations can inspect the DLT, fix the root cause, and replay the specific message.

---

**Q23: Why does `@DltHandler` not log `event.data()`?**

> `event.data()` may contain PII: `userId`, `ipAddress`, and potentially email addresses or
> device information. Logging PII in error logs:
>
> 1. **GDPR:** Logs are often stored for 30-90 days and may be sent to 3rd-party log aggregators
>    (Datadog, Splunk). This constitutes PII transfer.
> 2. **Security:** Log files are often less protected than the database. PII in logs is an
>    easy attack target.
>
> The DLT handler logs: `topic`, `partition`, `offset`, `correlationId`, `tenantId`, `eventType`,
> `errorMessage` — all of which are sufficient to investigate the failure without exposing user data.

---

**Q24: How does Kafka handle backpressure?**

> Kafka handles backpressure through consumer polling. The consumer controls how many messages
> it fetches per `poll()` call (`max.poll.records`, default 500). If processing is slow, the
> consumer fetches fewer messages → lag builds up → monitor alerts trigger.
>
> Spring Kafka's `SeekToCurrentErrorHandler` can pause partition consumption on error and resume
> after a backoff period — prevents overwhelming a struggling consumer.
>
> For TrustAuth: if DB writes slow down, `@RetryableTopic`'s backoff (1s, 2s, 4s) naturally
> slows consumption. The retry topics act as a built-in backpressure mechanism.

---

**Q25: How would you migrate from JSON serialization to Avro with zero downtime?**

> Zero-downtime schema migration is a multi-step process:
>
> 1. **Deploy Schema Registry** (no code change)
> 2. **Register current JSON schema** as Avro schema (compatible mapping)
> 3. **Deploy dual-format producer:** Produce both JSON (for old consumers) and Avro (for new)
> 4. **Deploy new consumers:** Read Avro format
> 5. **Verify:** Confirm all consumers are on new format
> 6. **Switch producer** to Avro-only
> 7. **Retire JSON consumers**
>
> Using Kafka's compatibility modes:
> - `BACKWARD`: New schema can read data written by old schema (safe to deploy consumers before producers)
> - `FORWARD`: Old schema can read data written by new schema (safe to deploy producers before consumers)
> - `FULL`: Both directions (safest, most restrictive)

---

## 13. Topics to Study

| Topic | Why |
|-------|-----|
| Apache Kafka fundamentals (partitions, offsets, consumer groups) | Foundation |
| Kafka producer/consumer configuration (acks, auto-commit, serializers) | Config questions |
| Transactional Outbox Pattern | Directly implemented — know it cold |
| Dead Letter Topics in Spring Kafka | Directly implemented |
| CloudEvents v1.0 specification | Our event envelope format |
| Kafka KRaft mode (no ZooKeeper) | Infrastructure choice |
| At-least-once vs exactly-once delivery | Common interview topic |
| Saga pattern for distributed transactions | Extension of event-driven knowledge |
| Kafka Streams (real-time aggregations) | Analysis feature designed |
| Schema Registry + Avro | Designed upgrade path |
| Consumer lag monitoring (Prometheus + Grafana) | Operational knowledge |
| Kafka Connect | Designed: for SIEM/Elasticsearch pipeline |
