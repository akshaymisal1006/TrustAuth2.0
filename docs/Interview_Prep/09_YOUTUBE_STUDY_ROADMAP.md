# TrustAuth 2.0 — YouTube Study Roadmap
### Interview Preparation | DOC 9 of 9

> Search these topics yourself — topic names are stable, URLs expire.
> Study in the order given (P0 before P1 before P2 before P3).
> Total: ~37 hours of focused study.

---

## Priority 0 — Must Know (Do These First)

These are the foundations of your project. Every interview question assumes you know these.

| Topic | Search For | Best Channel | Est. Time |
|-------|-----------|--------------|-----------|
| Spring Boot 3 fundamentals | "Spring Boot 3 full course 2024" | Amigoscode, Daily Code Buffer | 6h |
| Spring Security 6 with JWT | "Spring Security 6 JWT tutorial" | Amigoscode | 3h |
| Apache Kafka crash course | "Apache Kafka tutorial for beginners" | TechWorld with Nana | 3h |
| Kafka consumer groups & offsets | "Kafka consumer groups explained" | Confluent Developer | 1h |
| FIDO2 / WebAuthn explained | "WebAuthn explained" / "Passkeys explained" | Fireship, Google Chrome Developers | 1.5h |
| Redis fundamentals | "Redis crash course" | TechWorld with Nana | 1.5h |
| PostgreSQL fundamentals | "PostgreSQL tutorial for beginners" | Amigoscode | 2h |
| Spring Data JPA deep dive | "Spring Data JPA tutorial" | Amigoscode | 2h |
| Docker & Docker Compose | "Docker tutorial for beginners" | TechWorld with Nana | 2h |

---

## Priority 1 — Core Project Tech (Week 2)

| Topic | Search For | Best Channel | Est. Time |
|-------|-----------|--------------|-----------|
| JWT (RS256 vs HS256) | "JWT authentication explained RS256" | Fireship, Hussein Nasser | 1h |
| Transactional Outbox Pattern | "Transactional outbox pattern" | Hussein Nasser, Milan Jovanovic | 1h |
| Dead Letter Topics in Kafka | "Kafka dead letter queue tutorial" | Confluent Developer | 1h |
| Multi-tenancy patterns Java | "Multi-tenant architecture Spring Boot" | Daily Code Buffer | 1h |
| Flyway database migrations | "Flyway Spring Boot tutorial" | Amigoscode | 1h |
| Rate limiting token bucket | "Token bucket rate limiting explained" | Hussein Nasser | 30min |
| Resilience4J circuit breaker | "Resilience4j tutorial Spring Boot" | Daily Code Buffer | 1h |
| WebSocket STOMP Spring Boot | "WebSocket Spring Boot tutorial" | Amigoscode | 1h |
| Micrometer Prometheus Grafana | "Spring Boot monitoring Prometheus Grafana" | TechWorld with Nana | 1.5h |
| RFC 7807 Problem Details | "RFC 7807 Spring Boot" | search GitHub / Baeldung article | 30min |

---

## Priority 2 — System Design & Scalability (Week 3)

**Note:** FAANG/WITCH interviews heavily test your system design thinking. These topics help you
talk confidently about "how would you scale this?"

| Topic | Search For | Best Channel | Est. Time |
|-------|-----------|--------------|-----------|
| System design fundamentals | "System design interview crash course" | ByteByteGo (Alex Xu) | 3h |
| CAP theorem explained | "CAP theorem explained with examples" | Gaurav Sen | 1h |
| Consistent hashing | "Consistent hashing explained" | Gaurav Sen, ByteByteGo | 1h |
| Database sharding strategies | "Database sharding explained" | ByteByteGo | 1h |
| CQRS pattern explained | "CQRS pattern explained" | Milan Jovanovic | 1h |
| Event Sourcing | "Event sourcing explained" | Milan Jovanovic | 1h |
| API Gateway pattern | "API Gateway design pattern" | Hussein Nasser | 1h |
| HikariCP connection pool tuning | "HikariCP configuration tips" | search Baeldung + GitHub | 30min |
| PostgreSQL indexes (B-Tree, GIN) | "PostgreSQL index types explained" | Hussein Nasser | 1h |
| Redis Cluster and data structures | "Redis Cluster explained" | TechWorld with Nana | 1h |

---

## Priority 3 — Advanced / Designed Features (Week 4)

These cover the "analysis-only" features you'll present as designed and documented.

| Topic | Search For | Best Channel | Est. Time |
|-------|-----------|--------------|-----------|
| Elasticsearch fundamentals | "Elasticsearch tutorial for beginners" | TechWorld with Nana | 2h |
| Elasticsearch vs PostgreSQL | "Elasticsearch vs PostgreSQL full-text search" | Hussein Nasser | 30min |
| Kafka Streams real-time processing | "Kafka Streams tutorial" | Confluent Developer | 1.5h |
| Confluent Schema Registry + Avro | "Kafka Schema Registry Avro tutorial" | Confluent Developer | 1h |
| OpenTelemetry distributed tracing | "OpenTelemetry Spring Boot" | TechWorld with Nana | 1h |
| Machine learning for fraud detection | "Fraud detection machine learning" | StatQuest with Josh Starmer | 1h |
| MaxMind GeoIP2 Java | "GeoIP Java MaxMind tutorial" | search GitHub examples | 30min |
| Haversine formula explained | "Haversine formula explained" | search / Khan Academy | 30min |
| GDPR for developers | "GDPR explained for developers" | Fireship | 30min |
| SOC2 compliance overview | "SOC2 compliance explained" | search | 30min |
| Multi-region active-passive setup | "Multi-region database architecture" | ByteByteGo | 1h |
| Debezium CDC outbox pattern | "Debezium outbox pattern" | Hussein Nasser | 1h |

---

## Key Channels to Subscribe To

| Channel | Why |
|---------|-----|
| **ByteByteGo** (Alex Xu) | Best system design content. "System Design Interview" book author. |
| **Amigoscode** | Best Spring Boot + Spring Security full courses. |
| **TechWorld with Nana** | Best Docker, Kubernetes, Redis, Kafka infrastructure courses. |
| **Hussein Nasser** | Best backend engineering deep dives (databases, protocols, patterns). |
| **Fireship** | Best concise concept explanations (JWT, WebAuthn, GDPR). |
| **Confluent Developer** | Best Kafka deep dives (official Confluent channel). |
| **Daily Code Buffer** | Good Spring Boot + microservices tutorials. |
| **Gaurav Sen** | Best theoretical CS + system design (CAP, consistent hashing). |
| **Milan Jovanovic** | Best .NET patterns that translate well to Java (CQRS, DDD, outbox). |

---

## Article Resources (Read, Don't Just Watch)

| Topic | Source |
|-------|--------|
| Spring Security architecture | docs.spring.io/spring-security (official docs) |
| Outbox Pattern | microservices.io/patterns/data/transactional-outbox.html |
| CloudEvents spec | cloudevents.io |
| WebAuthn spec | w3c.github.io/webauthn |
| FIDO2 overview | fidoalliance.org/fido2 |
| JWT RFC 7519 | tools.ietf.org/html/rfc7519 |
| RFC 7807 Problem Details | tools.ietf.org/html/rfc7807 |
| HikariCP configuration | github.com/brettwooldridge/HikariCP (README — extremely detailed) |
| Flyway docs | flywaydb.org/documentation |
| Bucket4j docs | github.com/bucket4j/bucket4j |
| Baeldung Spring Boot | baeldung.com (search any Spring topic here first) |

---

## Interview Day Cheat Sheet — 5-Minute Review

> Read this the morning of your interview.

**Project in one sentence:**
"Adaptive authentication platform — FIDO2 passwordless login + 6-signal risk engine + tenant-configurable policies + Kafka-driven audit trail + database-per-tenant isolation."

**3 most impressive technical points:**
1. Transactional Outbox Pattern — Kafka failures never block login
2. Impossible travel detection — Haversine formula, 900 km/h threshold
3. Database-per-tenant with AbstractRoutingDataSource — physical isolation

**3 key design decisions to mention unprompted:**
1. Modular monolith (not microservices) — auth is synchronous, network hops are expensive
2. RS256 JWT (not HS256) — asymmetric, public key can verify without private key
3. InheritableThreadLocal for tenant context — @Async tasks inherit correctly

**3 analysis features to mention as designed:**
1. CQRS + Elasticsearch for audit read model — separate write (Kafka consumer) from read (search)
2. ML risk scoring — gradient boosting on login history features
3. Schema Registry + Avro — type-safe Kafka schema evolution

**When asked "how would you scale this?"**
1. Stateless app → horizontal scaling (load balancer + more instances)
2. OutboxProcessor → leader election (Redis SETNX) for single-writer guarantee
3. Database connections → PgBouncer connection pooler
4. Kafka → increase partitions, add consumer instances
5. Audit queries → Elasticsearch (read replica for query path)
