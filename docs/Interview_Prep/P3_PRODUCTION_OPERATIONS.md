# TrustAuth 2.0 — Production Operations & Observability
### Production Series | DOC P3 of 4

> How the system behaves at runtime — monitoring, alerting, incident response,
> SLOs, and what a production day looks like.

---

## Table of Contents
1. [SLOs & SLAs — The Commitments](#1-slos-slas)
2. [Observability Stack — Metrics, Logs, Traces](#2-observability-stack)
3. [CloudWatch Alarms — When We Get Paged](#3-cloudwatch-alarms)
4. [Metrics Emitted by TrustAuth (Micrometer)](#4-metrics)
5. [Structured Logging — What Every Log Line Contains](#5-structured-logging)
6. [Grafana Dashboards — What We Monitor](#6-grafana-dashboards)
7. [Typical Production Day — Login Flow Under Load](#7-typical-day)
8. [Incident Response Runbook](#8-incident-response)
9. [On-Call Rotation & Escalation](#9-oncall)
10. [Capacity Planning](#10-capacity-planning)
11. [Security Events in Production](#11-security-events)
12. [Production Kafka Behavior](#12-kafka-production)
13. [Interview Q&A — 15 Questions](#13-interview-qa)

---

## 1. SLOs & SLAs — The Commitments

### Service Level Objectives (Internal Targets)

| Metric | SLO Target | Measurement Window | Alert Threshold |
|--------|-----------|-------------------|----------------|
| **Availability** | 99.9% | 30-day rolling | < 99.5% |
| **Login Success Latency (P50)** | < 80ms | 5-minute window | > 150ms |
| **Login Success Latency (P99)** | < 300ms | 5-minute window | > 500ms |
| **Error Rate (5xx)** | < 0.1% | 5-minute window | > 1% |
| **Kafka Consumer Lag** | < 100 messages | 1-minute window | > 500 |
| **FIDO2 Challenge Cache Hit Rate** | > 99% | 1-hour window | < 95% |
| **Risk Engine Evaluation Time (P99)** | < 50ms | 5-minute window | > 100ms |

### SLA → SLO Mapping (What We Promise Tenants)

```
SLA Tier         Monthly Uptime    Error Budget    What Tenants Get
─────────────────────────────────────────────────────────────────────
Starter          99.5%             3.6 hours/month  Best effort support
Professional     99.9%             43 minutes/month 1-hour response SLA
Enterprise       99.95%            22 minutes/month 15-minute response SLA
```

### Error Budget Math
```
99.9% availability = 0.1% downtime per month
Per month (30 days × 24h × 60m = 43,200 minutes):
Error budget = 43,200 × 0.001 = 43.2 minutes

Current consumption: measured by CloudWatch Synthetic Canary
  → Runs a login flow every 5 minutes
  → Failure = 5 minutes of downtime consumed
  → Alert when error budget < 10 minutes remaining
```

---

## 2. Observability Stack — Metrics, Logs, Traces

### The Three Pillars

```
METRICS (what happened?)
  └── Micrometer (in-app) → CloudWatch Metrics → Grafana dashboards + CloudWatch Alarms

LOGS (why did it happen?)
  └── SLF4J + Logback (in-app) → structured JSON → ECS awslogs driver → CloudWatch Logs
      CloudWatch Logs Insights (query language for JSON logs)

TRACES (where did time go?)
  └── correlationId (manual) → propagated through MDC → Kafka headers → audit records
      [Future: OpenTelemetry → AWS X-Ray]
```

### Local Development Monitoring
```
Application (localhost:8080)
  → Prometheus scrapes /actuator/prometheus
  → Prometheus (localhost:9090)
  → Grafana (localhost:3000) — pre-loaded dashboards from monitoring/grafana-dashboard.json
```

### Production Monitoring (AWS)
```
Application (ECS tasks)
  → /actuator/prometheus endpoint
  → CloudWatch Agent (sidecar container in ECS task) scrapes metrics
  → CloudWatch Metrics → Grafana (AWS Managed Grafana)

Logs:
  → Application logs (JSON) → ECS awslogs driver → CloudWatch Logs
  → /aws/ecs/trustauth log group → retention: 30 days
  → CloudWatch Logs Insights for ad-hoc queries
```

---

## 3. CloudWatch Alarms — When We Get Paged

### Alarm → Notification Chain
```
CloudWatch Alarm fires
    → SNS Topic: trustauth-alerts
        ├── PagerDuty (for P1/P2 alarms — phone call at 2am)
        └── Slack #trustauth-alerts (for P3 alarms — just a message)
```

### Production Alarms

| Alarm | Condition | Severity | Action |
|-------|-----------|----------|--------|
| `trustauth-high-error-rate` | HTTP 5xx > 1% for 5min | P1 | PagerDuty (wake up on-call) |
| `trustauth-latency-p99-high` | P99 > 500ms for 5min | P2 | PagerDuty |
| `trustauth-kafka-lag-critical` | Consumer lag > 1000 | P2 | PagerDuty |
| `trustauth-ecs-task-count-low` | Running tasks < 2 | P1 | PagerDuty |
| `trustauth-aurora-cpu-high` | Aurora CPU > 80% for 15min | P2 | Slack + PagerDuty |
| `trustauth-redis-memory-high` | ElastiCache mem > 80% | P3 | Slack only |
| `trustauth-security-alert-spike` | security.alerts topic lag > 500 | P2 | PagerDuty |
| `trustauth-error-budget-low` | Error budget < 10min remaining | P2 | PagerDuty |
| `trustauth-cert-expiry` | ACM cert < 30 days (backup) | P3 | Slack only |

---

## 4. Metrics Emitted by TrustAuth (Micrometer)

### Spring Boot Actuator Auto-Metrics (Free)
```
# JVM Metrics
jvm.memory.used{area="heap"}          ← heap usage (watch for OOM)
jvm.gc.pause                          ← GC pause duration
jvm.threads.live                      ← active thread count

# HTTP Metrics
http.server.requests{uri,method,status} ← all request latency + count
http.server.requests{status="5xx"}      ← error rate

# DB Metrics (HikariCP)
hikaricp.connections.active{pool=HikariPool-acme-corp}  ← per-tenant pool usage
hikaricp.connections.pending                             ← connection wait queue
hikaricp.connections.timeout                             ← timeouts (connection pool exhaustion)

# Kafka Metrics
kafka.consumer.fetch.rate
kafka.producer.record.send.rate
```

### Custom TrustAuth Metrics
```java
// Risk engine — signal fire rate
meterRegistry.counter("trustauth.risk.signal", "signal", "new_device").increment();
meterRegistry.counter("trustauth.risk.signal", "signal", "impossible_travel").increment();
// ... per signal

// Risk score distribution
meterRegistry.summary("trustauth.risk.score", "tenant", tenantId).record(score);

// Risk level distribution
meterRegistry.counter("trustauth.risk.level", "level", riskLevel.name()).increment();

// Policy decision distribution
meterRegistry.counter("trustauth.policy.decision", "decision", "ALLOW").increment();
meterRegistry.counter("trustauth.policy.decision", "decision", "STEP_UP").increment();
meterRegistry.counter("trustauth.policy.decision", "decision", "BLOCK").increment();

// FIDO2 outcomes
meterRegistry.counter("trustauth.fido2.login", "result", "success", "tenant", tenantId).increment();
meterRegistry.counter("trustauth.fido2.login", "result", "failure", "reason", "signCounter").increment();

// Outbox processor
meterRegistry.counter("trustauth.outbox.processed").increment();
meterRegistry.counter("trustauth.outbox.failed").increment();
meterRegistry.gauge("trustauth.outbox.pending", outboxRepo, r -> r.countByStatus("PENDING"));

// Kafka consumer lag
meterRegistry.gauge("trustauth.kafka.consumer.lag",
    Tags.of("topic", topic, "groupId", groupId), lagValue);
```

### Example Prometheus Output
```
# HELP trustauth_risk_signal_total Number of times a risk signal fired
# TYPE trustauth_risk_signal_total counter
trustauth_risk_signal_total{signal="new_device",tenant="acme-corp"} 142.0
trustauth_risk_signal_total{signal="impossible_travel",tenant="acme-corp"} 3.0
trustauth_risk_signal_total{signal="new_country",tenant="globex"} 27.0

# HELP trustauth_policy_decision_total Policy engine decisions
# TYPE trustauth_policy_decision_total counter
trustauth_policy_decision_total{decision="ALLOW"} 5623.0
trustauth_policy_decision_total{decision="STEP_UP"} 312.0
trustauth_policy_decision_total{decision="BLOCK"} 47.0
```

---

## 5. Structured Logging — What Every Log Line Contains

### Logback Configuration (logback-spring.xml)
```xml
<encoder class="net.logstash.logback.encoder.LogstashEncoder">
    <includeMdcKeyName>correlationId</includeMdcKeyName>
    <includeMdcKeyName>tenantId</includeMdcKeyName>
    <includeMdcKeyName>userId</includeMdcKeyName>
</encoder>
```

### Every Log Line Includes
```json
{
  "timestamp": "2024-01-15T10:30:45.123Z",
  "level": "INFO",
  "logger": "com.trustauth.platform.fido2.service.Fido2LoginService",
  "thread": "http-nio-8080-exec-4",
  "message": "Risk evaluation complete",
  "correlationId": "550e8400-e29b-41d4-a716-446655440000",
  "tenantId": "acme-corp",
  "userId": "3f4a5b6c-7d8e-9f0a-b1c2-d3e4f5a6b7c8",
  "riskScore": 45,
  "riskLevel": "MEDIUM",
  "signals": ["New device detected", "Login from new country: US"]
}
```

### Key MDC Fields Set Per Request
```java
// CorrelationIdFilter:
MDC.put("correlationId", correlationId);

// TenantFilter:
MDC.put("tenantId", tenantId);

// JwtAuthFilter (after authentication):
MDC.put("userId", claims.getSubject());

// Cleared in filter finally blocks:
MDC.remove("correlationId");
MDC.remove("tenantId");
MDC.remove("userId");
```

### CloudWatch Logs Insights Queries

```sql
-- Find all events for a specific correlation ID (trace a request)
filter correlationId = "550e8400-e29b-41d4-a716-446655440000"
| sort @timestamp

-- Error rate by tenant in last hour
filter level = "ERROR"
| stats count() as errorCount by tenantId
| sort errorCount desc
| limit 10

-- Impossible travel events in last 24 hours
filter message like /Impossible travel/
| stats count() as incidents by tenantId
| sort incidents desc

-- P99 risk evaluation latency
filter message = "Risk evaluation complete"
| stats pct(@duration, 99) as p99_ms by bin(5m)

-- BLOCK rate by tenant
filter message like /POLICY_BLOCK/
| stats count() as blocks by tenantId
| sort blocks desc
```

---

## 6. Grafana Dashboards — What We Monitor

### Dashboard 1: TrustAuth Production Overview
```
Row 1: Health Summary
  ├── ECS Running Task Count (gauge, target: 2+)
  ├── Auth Success Rate % (gauge, target: > 99%)
  ├── P99 Login Latency (gauge, target: < 300ms)
  └── Kafka Consumer Lag (gauge, target: < 100)

Row 2: Auth Volume
  ├── Login attempts/min (time series, last 1h)
  ├── ALLOW vs STEP_UP vs BLOCK (stacked area, last 1h)
  ├── FIDO2 vs MFA vs MagicLink (pie chart, last 24h)
  └── Failed logins / tenant (top 10 bar chart)

Row 3: Risk Engine
  ├── Risk signal fire rate (multi-line, 1h)
  ├── Risk score distribution (heatmap)
  ├── Impossible travel events (count, last 24h)
  └── New device detections (count, last 24h)

Row 4: Infrastructure
  ├── Aurora CPU % + connections count
  ├── ElastiCache memory % + hit rate
  ├── MSK broker message rate
  └── OutboxProcessor pending count
```

### Dashboard 2: Security Alerts (Real-Time)
```
Row 1: Alert Volume
  ├── Rate limit violations / min (last 30 min, real-time)
  ├── Account locks in last hour
  ├── Policy blocks in last hour
  └── Suspicious IPs detected

Row 2: Geo Map
  └── World map: login attempt density by country (last 1h)

Row 3: Top Threat Sources
  ├── Top 10 IPs by rate limit violations
  ├── Top 10 accounts by failed attempts
  └── Top 10 blocked tenants
```

### Dashboard 3: Per-Tenant Drill-Down
```
Tenant Selector (dropdown): acme-corp

Panels:
  ├── Login volume / day (bar chart, last 30 days)
  ├── Auth success rate (gauge)
  ├── Risk distribution (pie: LOW/MEDIUM/HIGH/CRITICAL)
  ├── Active users (unique userIds in last 24h)
  ├── Device fingerprints (unique count)
  └── Audit events by type (bar chart)
```

---

## 7. Typical Production Day — Login Flow Under Load

### Traffic Pattern
```
Time (UTC)  Logins/min  Notes
─────────────────────────────────────────────────
00:00–05:00     15      Off-peak (night in Asia/EU/US)
05:00–09:00    250      Asia/Pacific business hours start
09:00–17:00    850      Global peak (US + EU overlap)
12:00–13:00   1200      Daily peak (US morning + EU afternoon)
17:00–20:00    400      US end-of-day
20:00–00:00    150      After-hours
```

### What Happens During Peak (850 logins/min)
```
850 logins/min = ~14 logins/second

Per login request, TrustAuth does:
  1. CorrelationIdFilter: 0.1ms
  2. TenantFilter: 0.5ms (Redis cache hit: tenant valid)
  3. RateLimitFilter: 1.5ms (Redis Bucket4j GETDEL)
  4. FIDO2 challenge retrieval: 0.8ms (Redis GETDEL)
  5. WebAuthn4J validation: 2ms (in-process ECDSA verify)
  6. Risk Engine:
     - DB: existsByUserIdAndDeviceFingerprint: 1ms
     - DB: countFailedAttemptsSince: 1ms
     - DB: user.lockedUntil: 0.5ms (part of user fetch)
     - GeoIP: 0.1ms (MaxMind in-process)
     - ImpossibleTravelDetector: 0.2ms (math)
     - DB: findRecentCountryCodes: 1ms
     - DB: findLastSuccessfulLoginWithGeo: 1ms
  7. PolicyEngine: 0.5ms (Caffeine cache hit)
  8. AuthService.issueTokens: 2ms (RSA sign)
  9. DB: save loginHistory: 2ms
  10. DB: save outboxEvent: 1ms
  Total: ~15ms (DB: ~7ms, Redis: ~3ms, compute: ~5ms)

At 14/s:
  DB connections used: ~14 × 10ms = 0.14 active connections/tenant
  Redis ops/s: 14 × 3 = 42 ops/s (Redis handles 1M+ ops/s)
  ECS CPU: ~20% per task at peak (2 tasks = 10% avg)
  
ECS auto-scale triggers at 70% CPU → would need ~7 tasks for sustained 10,000 logins/min
```

### OutboxProcessor Under Peak
```
Peak: 850 logins/min = 850 LOGIN_SUCCESS events/min
      + STEP_UP/BLOCK events ≈ 950 outbox events/min

OutboxProcessor runs every 5 seconds:
  950 events/min ÷ 12 cycles/min = ~80 events per cycle
  Each event: Kafka send (5ms) → 80 × 5ms = 400ms per cycle
  Processor runs for 400ms out of every 5000ms (8% busy)

Consumer lag:
  AuditConsumer processes 950 events/min (15 events/sec)
  DB write per event: 2ms
  15 events × 2ms = 30ms processing per second
  Consumer easily keeps up (lag stays near 0)
```

---

## 8. Incident Response Runbook

### P1: Auth Service Completely Down (ECS Tasks All Unhealthy)

```
Detection:
  → CloudWatch Alarm: trustauth-ecs-task-count-low (running < 2)
  → PagerDuty pages on-call engineer

Step 1 (0–2 min): Verify
  aws ecs describe-services --cluster trustauth-prod-cluster --services trustauth-prod
  → Check: runningCount, desiredCount, events
  → Check: CloudWatch Logs: /aws/ecs/trustauth (last 100 lines)

Step 2 (2–5 min): Immediate triage
  a) Recent deployment?
     aws ecs describe-services → check deployment history
     → If yes: rollback immediately
       aws ecs update-service --task-definition trustauth-platform:PREVIOUS_REVISION

  b) Application crash? (OOM, startup failure)
     CloudWatch Logs Insights:
       filter level = "ERROR" | tail 50
     → If OOM: increase task memory in task definition → deploy
     → If startup failure: check Secrets Manager connectivity, DB connectivity

  c) Infrastructure issue?
     → Check Aurora status: CloudWatch Aurora metrics (CPU, connections, errors)
     → Check ElastiCache status
     → Check MSK status

Step 3 (5–15 min): Remediation
  → Based on root cause from Step 2

Step 4: Post-incident
  → Write incident report (see Incident Template)
  → Add monitoring for root cause
  → Update runbook if gap found
```

### P2: High Error Rate (5xx > 1%)

```
Detection:
  → CloudWatch Alarm: trustauth-high-error-rate
  → PagerDuty

Step 1: Identify error type
  CloudWatch Logs Insights:
    filter status >= 500
    | stats count() by uri, message
    | sort count desc

Step 2: Common causes + fixes
  500 on /fido2/login → DB connectivity issue → check Aurora
  500 on all endpoints → Secrets Manager unreachable → check VPC endpoints
  500 on /admin/* → Role misconfiguration → check JWT claims
  503 everywhere → ECS tasks overloaded → check CPU → trigger manual scale-out

Step 3: Scale-out if CPU-related
  aws ecs update-service --desired-count 5 --cluster trustauth-prod-cluster --service trustauth-prod
```

### P3: Kafka Consumer Lag Spike

```
Detection:
  → CloudWatch Alarm: trustauth-kafka-lag-critical (lag > 1000)
  → Slack notification

Step 1: Identify stuck consumer
  Check CloudWatch Metrics: kafka.consumer.lag by consumer-group
  → audit-service-group or security-alert-group?

Step 2: Common causes
  Slow DB writes (AuditConsumer) → check Aurora write latency
  Consumer exception (poison pill) → check DLT topic for new messages
  Consumer crash → check ECS task health

Step 3: Recover
  → Fix root cause
  → Consumer will catch up automatically (Kafka holds messages)
  → Monitor lag decreasing after fix
```

### P1: Security Incident — Credential Stuffing Attack

```
Detection:
  → SecurityAlertConsumer → WebSocket → Admin Dashboard: "RATE_LIMIT_VIOLATED" spike
  → CloudWatch Alarm: security-alert-spike

Step 1 (0–2 min): Assess scale
  CloudWatch Logs: filter message like /rate limit/ | stats count() by ipAddress
  → How many IPs? 1 IP = single attacker. 1000+ IPs = botnet.

Step 2: Contain
  Single IP:
    aws wafv2 create-ip-set (add to WAF block list)
  Botnet (many IPs, all from one ASN/country):
    aws wafv2 create-rule (block the ASN or geo)

Step 3: Notify tenants
  → If specific tenant targeted: notify tenant admin

Step 4: Post-incident
  → Add IPs to threat intelligence feed
  → Evaluate if rate limit thresholds need adjustment
```

---

## 9. On-Call Rotation & Escalation

### On-Call Schedule
```
Rotation: weekly, rotating among senior engineers
On-call hours: 24/7 for P1/P2, business hours for P3

Week assignment: Monday 09:00 UTC → next Monday 09:00 UTC

Primary on-call: receives all PagerDuty alerts
Secondary on-call: receives escalation if primary doesn't acknowledge within 15 min
Engineering Lead: receives escalation after 30 min
```

### Alert Severity & Response Times
| Severity | Examples | Acknowledge SLA | Resolve SLA |
|----------|---------|----------------|-------------|
| P1 (Critical) | Auth down, data loss | 5 minutes | 1 hour |
| P2 (High) | High error rate, Kafka lag | 15 minutes | 4 hours |
| P3 (Medium) | Elevated latency, cert expiry | Business hours | 24 hours |
| P4 (Low) | Non-impacting anomaly | Next business day | 1 week |

### Escalation Path
```
PagerDuty Alert
  → Primary On-Call (5 min to acknowledge)
    → Secondary On-Call (15 min)
      → Engineering Lead (30 min)
        → VP Engineering (1 hour, P1 only)
```

---

## 10. Capacity Planning

### Current Capacity
```
ECS Fargate:
  2 tasks × 2vCPU × 4GB RAM
  Each task handles ~100 logins/sec (comfortable)
  Total capacity: ~200 logins/sec = 12,000 logins/min
  Current peak: 1,200 logins/min (10% of capacity)

Aurora Serverless:
  Current: 0.5–2 ACU (scales automatically)
  Max: 16 ACU (can handle 10x current load)

ElastiCache:
  2 × cache.t4g.micro (0.5 GB each)
  Redis memory used: ~50 MB at peak (FIDO2 challenges + rate limit buckets + JWT blocklist)
  Current usage: ~10% of capacity

MSK:
  3 × kafka.t3.small
  Current throughput: ~15 messages/sec
  Capacity: ~1,000 messages/sec per broker
```

### When to Scale

| Signal | Action |
|--------|--------|
| ECS CPU avg > 70% for 30 min | Increase min desired count + check auto-scale policy |
| Aurora CPU > 60% consistently | Increase max ACU to 32 |
| ElastiCache memory > 70% | Upgrade to cache.r7g.medium |
| MSK storage > 80% | Expand EBS volume or add partitions |
| HikariCP pending > 0 (connection wait) | Increase max connections or add PgBouncer |

### Tenant Growth Plan
```
Current: 5 tenants
50 tenants: Same infra. 50 × 10 HikariCP max = 500 DB connections.
  → Aurora max_connections: ~1000. Comfortable.

500 tenants: 5000 DB connections → Aurora max_connections exceeded.
  → Add PgBouncer connection pooler (sidecar in ECS task)
  → Or: RDS Proxy (AWS managed connection pooler)
  → Tier tenants: small tenants share Aurora cluster, enterprise get dedicated

5000 tenants: 
  → Dedicated Aurora clusters per region
  → Connection pooling at PgBouncer layer
  → Consider CockroachDB for global multi-region tenants
```

---

## 11. Security Events in Production

### Real-Time Security Dashboard (Admin WebSocket)
```
Connected admins see live events on /topic/security-events:
  → Every POLICY_BLOCK: "User X from IP Y blocked — Impossible travel (8400km in 20min)"
  → Every ACCOUNT_LOCKED: "Account Z locked after 10 failed attempts"
  → Every RATE_LIMIT_VIOLATED: "IP 203.0.113.45 exceeded rate limit (auth endpoint)"
  → Every SUSPICIOUS_IP_DETECTED: "Known bad IP 198.51.100.1 attempted login for tenant A"
```

### Security Event Volume (Typical Day)
```
Event                    Count/Day   Notes
─────────────────────────────────────────────────────────
LOGIN_SUCCESS            12,000      Normal daily logins
LOGIN_FAILURE            2,400       ~20% failure rate (wrong device, expired)
MFA_TRIGGERED            3,600       30% of logins trigger STEP_UP
POLICY_BLOCK             480         4% of logins blocked (mostly impossible travel)
RATE_LIMIT_VIOLATED      150         Mostly automated scanners
ACCOUNT_LOCKED           45          After 10 failed attempts
FIDO2_CREDENTIAL_REG     120         New device registrations
TOTP_ENROLLED            60          MFA enrollments
```

### Automated Response Actions
```
RATE_LIMIT_VIOLATED (3rd time same IP in 1 hour):
  → Publish SUSPICIOUS_IP_DETECTED
  → SecurityAlertConsumer → WebSocket → Admin dashboard shows IP

ACCOUNT_LOCKED (for a tenant's critical account):
  → Email alert to tenant admin (SES)
  → SecurityAlertConsumer → alerting webhook to Slack/PagerDuty

IMPOSSIBLE_TRAVEL + POLICY_BLOCK:
  → Audit log entry
  → WebSocket broadcast to admin
  → Count tracked per tenant (for anomaly baseline)
```

---

## 12. Production Kafka Behavior

### Normal vs Abnormal

```
Normal state:
  auth.events:        lag ≈ 0  (consumers keep up in real-time)
  security.alerts:    lag ≈ 0  (high-priority, fast consumers)
  credential.events:  lag ≈ 0

Abnormal states and their meaning:
  audit-service-group lag > 100:
    → DB writes slowing down (Aurora busy?)
    → AuditConsumer throwing exceptions?
    → Check DLT topic for rejected messages

  security-alert-group lag > 50:
    → WebSocket broadcast failures?
    → All admin sessions disconnected?
    → Check SecurityAlertConsumer logs

  DLT topic growing:
    → Schema mismatch (JSON deserialization failing)
    → Tenant not found in DB (consumer trying to set tenant context)
    → @DltHandler logs the details — check CloudWatch Logs
```

### Outbox Table Health (Business Hours Dashboard)
```sql
-- Query in CloudWatch Logs Insights / direct DB:
SELECT status, COUNT(*) as count 
FROM outbox_events 
WHERE created_at > NOW() - INTERVAL '1 hour'
GROUP BY status;

-- Expected:
-- PROCESSED: 950  (all sent)
-- PENDING:   0-5  (waiting for next 5s cycle)
-- FAILED:    0    (any value here needs investigation)
```

### MSK Topic Monitoring
```
CloudWatch MSK Metrics:
  BytesInPerSec by broker  → write throughput (should be balanced across brokers)
  BytesOutPerSec by broker → read throughput
  UnderReplicatedPartitions → should be 0 (> 0 means broker issues)
  OfflinePartitionsCount   → must be 0 (> 0 is P1 incident)
  ProducerTotalTimeMsMean  → producer latency (should be < 50ms)
```

---

## 13. Interview Q&A — 15 Questions

**Q1: How do you know TrustAuth is working correctly in production right now?**
> Five signals I check:
> 1. **ECS task count** → CloudWatch: 2 running, 0 failed (healthy deployment)
> 2. **Error rate** → CloudWatch: HTTP 5xx < 0.1% (no application errors)
> 3. **P99 latency** → Grafana: < 300ms (performance normal)
> 4. **Kafka consumer lag** → CloudWatch: < 10 (audit pipeline healthy)
> 5. **Outbox FAILED count** → DB query: 0 (all events delivered to Kafka)
>
> I have these on a Grafana dashboard. A single glance tells me if something is wrong.

**Q2: How do you distinguish a slow user from a slow system?**
> Separate the metrics:
> - **System latency:** CloudWatch `http.server.requests` P99 across all users. If P99 is high,
>   the system is slow.
> - **Outlier user:** Correlate by `tenantId` in Grafana. One tenant at P99=2s, others at P99=100ms
>   → that tenant has a specific issue (e.g., their DB query is slow, their tenant DB has a lock).
> - **Risk engine contribution:** I track risk engine duration separately. If it's P99=150ms,
>   I investigate which signal is slow (likely a DB query on a large `login_history` table).

**Q3: What's your first action when you're paged at 2am for a P1 alert?**
> 1. Check ECS running task count — are tasks up? If 0 → deployment rollback immediately.
> 2. Check CloudWatch Logs: last 50 ERROR lines — what's failing?
> 3. Check if it was triggered by a recent deployment (ECS deployment history).
> 4. If yes: rollback. If no: triage root cause (Aurora? ElastiCache? Kafka?).
> 5. My goal in the first 5 minutes: restore service (even if the root cause fix comes later).

**Q4: How do you prevent the 'OutboxProcessor: only one instance processes at a time' problem?**
> In a multi-task deployment (2+ ECS tasks), both tasks run the OutboxProcessor `@Scheduled` method
> simultaneously. Two instances can pick up the same PENDING events.
>
> Current mitigation: `existsByCorrelationId` idempotency on the consumer side absorbs duplicates.
>
> Ideal solution: distributed leader election. Use Redis SETNX to claim a "leader" lock:
> `SET outbox:leader {taskId} NX EX 60` — only the task that acquires the lock runs the processor.
> Other tasks skip that cycle. Lock auto-expires in 60s; if the leader crashes, another task
> takes over within 60s.

**Q5: What does the Grafana dashboard show you that CloudWatch alarms alone don't?**
> Alarms are threshold-based: "alert if X > Y for Z minutes." They tell you something is broken.
> Grafana shows you **trends before they become alarms**:
>
> - Risk score distribution slowly shifting toward HIGH over 7 days → emerging attack pattern
> - OutboxProcessor pending count gradually growing → Kafka slowing down (before lag alarm fires)
> - STEP_UP rate increasing for one tenant → their policy rules may need tuning
> - HikariCP pending connections appearing for one tenant → their DB needs more connections
>
> Operational intelligence comes from trend visualization, not just threshold alerts.

**Q6: How do you handle a situation where you can't reproduce a production bug?**
> First line: structured logs + correlationId. Every error includes the correlationId. I search
> CloudWatch Logs for that correlationId → see the full request lifecycle (filter assignment,
> tenant validation, all log lines from that request).
>
> If it's intermittent: add more logging around the suspected area, deploy to staging, try to
> reproduce. If it only happens with specific tenant data, restore staging from production data
> (anonymized) and reproduce there.
>
> If it's a race condition: look at CloudWatch X-Ray traces for timing gaps. Add distributed
> tracing (OpenTelemetry) to that code path.

**Q7: What's your strategy for a database that's growing too large?**
> `login_history` and `audit_events` are the highest-growth tables. Strategy:
>
> 1. **Retention job** (already implemented): delete events older than N days (configurable per tenant).
>    Default: 90 days. Reduces table size automatically.
> 2. **PostgreSQL table partitioning**: partition `audit_events` by `created_at` (monthly).
>    Each partition is a separate physical table. Drop old partitions with `DROP TABLE` — instant,
>    vs slow `DELETE WHERE created_at < N`.
> 3. **Archive to S3**: before retention deletion, stream to S3 Parquet format. Analysts can
>    query via Athena. DB stays small; audit history stays accessible.
> 4. **Elasticsearch** (designed): move audit reads to Elasticsearch — PostgreSQL only holds
>    recent 30 days, Elasticsearch holds historical index.

**Q8: How do you measure the impact of the Risk Engine on login latency?**
> I instrument each signal separately with Micrometer Timer:
> ```java
> Timer.Sample sample = Timer.start(meterRegistry);
> // ... risk evaluation ...
> sample.stop(meterRegistry.timer("trustauth.risk.engine.duration",
>     "tenant", tenantId));
> ```
> Grafana shows: P50=5ms, P99=45ms for risk evaluation. Most latency is from DB queries.
>
> To optimize: identify the slowest query via `@Query` + `EXPLAIN ANALYZE`. Add composite index
> if missing. Cache recent login history per user in Redis (TTL=30s) to eliminate the slowest
> `login_history` reads.

**Q9: What happens to the audit log if the ECS task crashes during a login?**
> The login flow uses `@Transactional`. If the task crashes:
> - During or before DB commit: transaction rolls back → no login record, no outbox event → user sees connection error, retries
> - After DB commit but before response: login succeeded, `login_history` saved, `outbox_events` saved. JWT was never sent to client. Client gets timeout → retries from the start (re-initiates FIDO2 flow).
>
> The audit record is preserved. The user may see a failed attempt, but the platform has a complete record. No audit gap.

**Q10: How does structured logging help during a security investigation?**
> Scenario: tenant reports "We think someone logged into our admin account from Russia."
> Without structured logs: Ctrl+F "Russia" in log files → impossible to correlate.
>
> With structured logs + CloudWatch Logs Insights:
> ```sql
> filter tenantId = "acme-corp"
> | filter message like /Login from new country/
> | filter @timestamp >= "2024-01-14T00:00:00"
> | fields correlationId, userId, ipAddress, riskScore, @message
> ```
> → Instantly see all logins from new countries for that tenant, with correlationId to trace the full session.

**Q11: How do you test the monitoring setup itself?**
> Chaos engineering approach:
> 1. **Alarm validation**: manually trigger a known bad state → verify alarm fires → verify PagerDuty receives it. Done quarterly.
> 2. **CloudWatch Synthetic Canary**: runs a real login flow every 5 minutes. If it fails, the alarm fires. This tests the full stack end-to-end, including ALB, ECS, DB, Redis.
> 3. **Game Day**: simulate an AZ outage by stopping all ECS tasks in us-east-1a. Verify:
>    - ALB routes to remaining tasks
>    - ECS starts replacement tasks in other AZs
>    - Alarms fire at the right thresholds
>    - Runbooks are followed correctly by on-call

**Q12: How do you handle a memory leak in production without downtime?**
> Memory leak detection:
> 1. Grafana: `jvm.memory.used{area="heap"}` steadily increasing over 24 hours without drops
> 2. Alert: heap > 85% of container memory limit
>
> Response:
> 1. Enable Java Flight Recorder (JFR) via JVM flags: `-XX:+FlightRecorder -XX:StartFlightRecording=duration=5m,filename=/tmp/recording.jfr`
> 2. ECS exec to the task: `aws ecs execute-command ...` → attach to JFR recording → download
> 3. Analyze with JDK Mission Control (offline)
> 4. Meanwhile: reduce ECS task memory (or increase it to buy time)
> 5. ECS auto-restarts tasks when they crash (OOM) — service stays up (other tasks serve)
> 6. Fix code, deploy, verify heap stabilizes

**Q13: What's the impact of a Kafka broker failure on TrustAuth?**
> MSK cluster has 3 brokers (1 per AZ) with replication factor 3. Each partition is replicated
> to all 3 brokers. If broker 1 fails:
>
> - Kafka elects a new leader for partitions that had broker 1 as leader
> - Leader election: ~10-30 seconds for Kafka to detect + elect
> - During election: producer `send()` calls in OutboxProcessor throw `NotLeaderOrFollowerException`
> - OutboxProcessor catches exception → `retryCount++` → event stays PENDING
> - After leader election: OutboxProcessor succeeds on next 5-second cycle
>
> User impact: audit lag of ~30-35 seconds for events produced during broker failure. No login
> failures (login doesn't depend on Kafka — outbox pattern). Zero data loss (events in PENDING state in DB).

**Q14: How do you communicate a planned maintenance window to tenants?**
> For TrustAuth (99.9% SLA), planned maintenance windows are extremely rare. Our rolling deploy
> strategy means most changes are zero-downtime. For maintenance that requires downtime (e.g.,
> major Aurora version upgrade requiring a restart):
>
> 1. Notify tenants 7 days in advance via email (SES) and admin dashboard banner
> 2. Schedule for lowest-traffic window (Saturday 02:00–04:00 UTC)
> 3. Perform maintenance
> 4. Send "all clear" notification
> 5. Document in status page (statuspage.io or CloudWatch Synthetics)
>
> Target: < 2 planned maintenance windows per year.

**Q15: How do you track the SLO error budget in real time?**
> CloudWatch Synthetic Canary runs a synthetic login flow every 5 minutes:
> - Success: 5 minutes of availability consumed (successfully)
> - Failure: 5 minutes of downtime consumed (from error budget)
>
> Error budget dashboard:
> ```
> Monthly error budget: 43.2 minutes (99.9% SLA)
> Consumed this month: 8 minutes (canary failures × 5 min each)
> Remaining: 35.2 minutes
> Burn rate: 0.4 min/day (healthy — on track to finish month with budget)
>
> Alert: if remaining < 10 minutes → P2 alarm → freeze all non-critical deployments
>        until next calendar month
> ```
