# TrustAuth 2.0 — SOLID Principles & System Design Patterns
### Interview Preparation | DOC 10

> "Talk is cheap. Show me the code." When asked about SOLID principles, don't just give the dictionary definitions. Anchor every principle to a specific class or architectural decision in TrustAuth 2.0.

---

## Table of Contents
1. [S — Single Responsibility Principle (SRP)](#1-single-responsibility-principle-srp)
2. [O — Open/Closed Principle (OCP)](#2-openclosed-principle-ocp)
3. [L — Liskov Substitution Principle (LSP)](#3-liskov-substitution-principle-lsp)
4. [I — Interface Segregation Principle (ISP)](#4-interface-segregation-principle-isp)
5. [D — Dependency Inversion Principle (DIP)](#5-dependency-inversion-principle-dip)
6. [Design Patterns Used in TrustAuth](#6-design-patterns)
7. [System Design: Anti-Patterns Avoided](#7-anti-patterns-avoided)
8. [Interview Q&A — 10 Questions](#8-interview-qa)

---

## 1. Single Responsibility Principle (SRP)
> **Definition:** A class should have one, and only one, reason to change.

### How it's applied in TrustAuth:
**1. The Filter Chain (Spring Security)**
Instead of one massive `AuthenticationFilter` that checks tenants, rate limits, and JWTs, TrustAuth splits this into highly focused filters:
- `CorrelationIdFilter`: Only adds the UUID to MDC and response headers.
- `TenantFilter`: Only extracts and validates the tenant ID against the registry.
- `RateLimitFilter`: Only checks Bucket4j / Redis limits.
- `JwtAuthFilter`: Only validates the RSA signature and sets the SecurityContext.
*Reason to change:* If Bucket4j is swapped for a custom Redis Lua script, ONLY `RateLimitFilter` changes.

**2. The Outbox Pattern**
- `AuthService` handles authentication logic and saves to the DB.
- `OutboxProcessor` ONLY reads pending DB records and sends them to Kafka.
*Reason to change:* If we switch from Kafka to RabbitMQ, `AuthService` is completely untouched.

---

## 2. Open/Closed Principle (OCP)
> **Definition:** Software entities should be open for extension, but closed for modification.

### How it's applied in TrustAuth:
**1. The Policy Engine (Data-Driven OCP)**
Traditionally, engineers hardcode rules: `if (risk == HIGH) return BLOCK;`. If a new tenant wants a different rule, you have to modify the code (violating OCP).
In TrustAuth, `PolicyEngine` evaluates rules stored in the database.
*Extension:* To add a new rule ("Block all logins from Tor exit nodes"), we just insert a row into `policy_rules`. The Java code (`PolicyEngine.evaluate()`) requires **zero modifications**.

**2. The Risk Engine (Strategy Pattern Concept)**
The `RiskEngine` calculates a final score by aggregating signals (`GeoLookupService`, `ImpossibleTravelDetector`, `DeviceFingerprintService`). 
*Extension:* If we want to add a "VPN IP Detection" signal, we create a new service method, inject it, and add it to the additive sum. We don't have to rewrite the core risk evaluation algorithm.

---

## 3. Liskov Substitution Principle (LSP)
> **Definition:** Subtypes must be substitutable for their base types without altering the correctness of the program.

### How it's applied in TrustAuth:
**1. AbstractRoutingDataSource for Multi-Tenancy**
Spring's `AbstractRoutingDataSource` is a subclass of `DataSource`. Spring's transaction manager expects a standard `DataSource` to get connections.
Our `TenantAwareDataSource` extends `AbstractRoutingDataSource`. Because it strictly adheres to the `DataSource` contract, Spring uses it seamlessly. 
*Substitution:* Spring asks for a connection. `TenantAwareDataSource` dynamically looks up the correct tenant HikariCP pool and returns it. Spring doesn't know or care that tenant routing just occurred.

**2. Cache Abstraction**
We use Spring's `@Cacheable` on the `PolicyEngine`. In development, this is backed by `ConcurrentMapCacheManager`. In production, it's backed by `CaffeineCacheManager`. Because both strictly implement Spring's `Cache` interface, they are 100% substitutable without breaking the application.

---

## 4. Interface Segregation Principle (ISP)
> **Definition:** Clients should not be forced to depend on interfaces they do not use.

### How it's applied in TrustAuth:
**1. REST API Controller Segregation**
We do not have a single `TrustAuthController` that exposes every endpoint. We segregate by consumer domain:
- `Fido2Controller`: Only WebAuthn registration/assertion.
- `AuditController`: Only used by tenant administrators to view logs.
- `TenantAdminController`: Only used by SUPER_ADMINs to provision new databases.
*Benefit:* A client integrating FIDO2 login doesn't need to know about or depend on the audit log schema.

**2. Kafka Consumer Segregation**
Instead of one massive `KafkaConsumer` interface that handles all topics, we have specific listener classes:
- `AuditConsumer`: Listens to `auth.events` to write to the database.
- `SecurityAlertConsumer`: Listens to `security.alerts` to push to WebSockets.
*Benefit:* If the WebSocket dependency goes down, the `AuditConsumer` continues writing to the DB unaffected.

---

## 5. Dependency Inversion Principle (DIP)
> **Definition:** High-level modules should not depend on low-level modules. Both should depend on abstractions.

### How it's applied in TrustAuth:
**1. Repository Abstraction (Spring Data JPA)**
The `AuthService` (high-level business logic) does not depend on PostgreSQL JDBC drivers or raw SQL connections (low-level). It depends on `UserRepository` and `LoginHistoryRepository` interfaces.
*Benefit:* This allowed us to easily mock the repositories during our complex JDK 24 unit tests, injecting manual spies without needing a real database.

**2. Time and External APIs**
The `ImpossibleTravelDetector` doesn't depend on raw HTTP calls. It depends on `GeoLookupService` (abstraction). In tests, we inject a mock `GeoLookupService` to simulate IP locations without making actual network calls.

---

## 6. Design Patterns Used in TrustAuth

**1. Transactional Outbox Pattern (Architecture Pattern)**
*Problem:* Dual-write problem. Saving to DB and publishing to Kafka isn't atomic.
*Solution:* Save the event to an `outbox_events` table in the *same* DB transaction as the business logic. A separate async thread (`OutboxProcessor`) reads the table and publishes to Kafka.

**2. Strategy Pattern**
*Problem:* Different tenants need different authentication flows (FIDO2 vs Magic Link vs MFA).
*Solution:* The `AuthService` acts as the context, delegating the specific credential verification to `Fido2LoginService` or `MagicLinkService`.

**3. Decorator / Chain of Responsibility Pattern**
*Problem:* Requests need multiple layers of validation before hitting business logic.
*Solution:* The Spring Security Filter Chain (Correlation → Tenant → RateLimit → JWT) acts as a chain of responsibility. Each filter can accept, decorate, or reject the request before passing it down.

**4. CQRS (Command Query Responsibility Segregation) — Designed Feature**
*Problem:* Writing millions of audit logs to PostgreSQL is fine, but full-text searching them is slow.
*Solution:* Segregate the Command (Kafka consumer writing to DB) from the Query (Elasticsearch index built from the same Kafka topic for fast reads).

---

## 7. System Design: Anti-Patterns Avoided

| Anti-Pattern | How TrustAuth Avoids It |
|--------------|-------------------------|
| **God Object** | Split `UserService` from `AuthService` from `Fido2Service`. |
| **Distributed Monolith** | Chose a Modular Monolith over microservices. We don't suffer from network latency between auth and risk evaluation. |
| **Synchronous Coupling** | Used Kafka and Outbox. If the Audit database goes down, logins still work. |
| **Leaky Abstraction** | Controllers map Entity objects to DTOs (Data Transfer Objects). We never leak DB annotations or internal fields to the API response. |

---

## 8. Interview Q&A — 10 Questions

**Q1: Which SOLID principle do you think is the most important in TrustAuth and why?**
> Single Responsibility Principle (SRP). Security software must be highly auditable. Because we strictly enforced SRP in our filter chain, when a penetration tester asks "Where do you validate tenant isolation?", I can point to exactly one file: `TenantFilter.java`. If auth, rate limiting, and tenancy were mixed in one class, a bug in rate limiting could accidentally bypass tenant checks.

**Q2: How does TrustAuth adhere to the Open/Closed Principle when adding new risk signals?**
> The `RiskEngine` architecture allows us to add new signals without rewriting the scoring formula. If we want to add an "IP Blacklist" signal, we create a new service, inject it into `RiskEngine`, and add its output to the additive total. Even better, our `PolicyEngine` is data-driven. We can change the entire behavior of the system (e.g., blocking a specific country) by inserting a row into the database, requiring zero code changes.

**Q3: Can you give an example of the Dependency Inversion Principle in your project?**
> The core `AuthService` depends on Spring Data JPA interfaces like `UserRepository`, not on PostgreSQL-specific implementations. This was critical for our unit testing. Because we depended on abstractions, I was able to manually inject constructor mocks to resolve a complex JDK 24 ByteBuddy instrumentation issue, ensuring our business logic was fully tested independent of the database layer.

**Q4: How did you implement the Chain of Responsibility pattern?**
> We used the standard Spring Security filter chain. A request enters the `CorrelationIdFilter` (which generates the trace ID), passes to the `TenantFilter` (which validates the tenant ID header), then the `RateLimitFilter` (which checks Bucket4j), and finally the `JwtAuthFilter`. If any filter fails (e.g., rate limit exceeded), it immediately halts the chain and returns an RFC 7807 error response. It perfectly separates the cross-cutting concerns.

**Q5: What is the dual-write problem and how did you solve it?**
> The dual-write problem occurs when you need to update a database and send a message to a broker (Kafka). If the DB commits but Kafka is down, you lose the event. If you send to Kafka first but the DB rolls back, you've published a ghost event.
> I solved this using the Transactional Outbox Pattern. We save the business entity (`login_history`) AND the event (`outbox_events`) in a single ACID database transaction. A separate async processor then reliably publishes the outbox events to Kafka.

**Q6: Why did you choose a Modular Monolith instead of Microservices?**
> Authentication is highly synchronous and low-latency. If I split Risk, Policy, and FIDO2 into separate microservices, a single login would require 3-4 internal network hops. Network latency and the risk of partial failures (what if Risk service times out?) would degrade the login experience. A modular monolith gives us the code organization of microservices (strict module boundaries) but the execution speed and simple transactional guarantees of a monolith.

**Q7: How did you avoid tight coupling between the authentication flow and the audit log?**
> By using Kafka and event-driven architecture. The `AuthService` doesn't know the `AuditConsumer` exists. It just drops an event in the outbox. If the audit database goes down, or if we are upgrading the audit service, users can still log in perfectly fine. The events simply queue up in Kafka until the consumer comes back online.

**Q8: Explain how you use DTOs to prevent leaky abstractions.**
> If we return JPA Entities directly from our REST controllers, we leak our database schema to the client. We might accidentally serialize internal fields like password hashes or internal IDs. By mapping Entities to DTOs (`RegisterResponse`, `AuditSearchResponse`), we create a strict contract. The database schema can change completely, but as long as we map it to the same DTO, the API clients are unaffected.

**Q9: In a multi-tenant system, how do you handle configuration that applies to only one tenant?**
> The Open/Closed Principle applies here. Instead of hardcoding tenant-specific logic in Java (`if (tenantId.equals("acme"))`), we store tenant configurations in the database. Our `PolicyEngine` checks for rules where `tenant_id = ?`. If a rule exists, it overrides the global default. The code remains clean and generic, while the database holds the specific rules.

**Q10: What design pattern does your Rate Limiter use?**
> It uses the Token Bucket algorithm, implemented via the Bucket4j library backed by Redis. From a design perspective, it acts as a Proxy or Gateway pattern. It intercepts the incoming request, checks the token capacity for that specific IP/Tenant key in Redis, and either allows the request to proceed or short-circuits with an HTTP 429 Too Many Requests.
