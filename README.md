# TrustAuth Platform

> **Adaptive authentication platform** with FIDO2 passwordless login, risk-based scoring, TOTP step-up MFA, and multi-tenant (Database-Per-Tenant) architecture.

[![Java](https://img.shields.io/badge/Java-17-blue)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.5-green)](https://spring.io/projects/spring-boot)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

---

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                     TrustAuth Platform                       │
│                                                              │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌────────────┐  │
│  │  fido2   │→ │   risk   │→ │  policy  │→ │    auth    │  │
│  │ register │  │  engine  │  │  engine  │  │  JWT / tok │  │
│  │  login   │  │  scoring │  │  rules   │  │  RS256     │  │
│  └──────────┘  └──────────┘  └──────────┘  └────────────┘  │
│       │                           ↓               │         │
│  ┌────┴──────┐  ┌──────────┐  ┌──────────┐       │         │
│  │    mfa    │  │  event   │→ │  audit   │       │         │
│  │  (TOTP)   │  │ (Kafka)  │  │ consumer │       │         │
│  └───────────┘  └──────────┘  └──────────┘       │         │
│                                                    │         │
│  ┌─────────────────────────────────────────────────┘         │
│  │  security: TenantFilter, CorrelationIdFilter, JwtAuth    │
│  │  common: GlobalExceptionHandler, RFC 7807, Resilience4J  │
│  │  tenant: DataSourceRouter, MigrationService, AdminAPI    │
│  └───────────────────────────────────────────────────────────│
└──────────────────────────────────────────────────────────────┘
         │              │              │              │
    PostgreSQL       PostgreSQL      Redis          Kafka
     (master)       (per-tenant)   (challenges)   (audit events)
```

## Core Authentication Flow

```
Client Request + X-Tenant-ID header
  → TenantFilter (validate + route to tenant DB)
  → CorrelationIdFilter (UUID in MDC for tracing)
  → FIDO2 Assertion (WebAuthn4J — challenge/response + sign counter)
  → Risk Engine (4 weighted signals → LOW / MEDIUM / HIGH + factors[])
  → Policy Engine (DB-driven rules → ALLOW / STEP_UP / BLOCK)
    ├─ ALLOW  → JWT RS256 + Refresh Token (SHA-256 hashed, grace period rotation)
    ├─ STEP_UP → TOTP Challenge (opaque mfaToken → verify → then JWT)
    └─ BLOCK  → 403 RFC 7807 with risk factors
  → Kafka Event (fire-and-forget, never blocks login)
  → Audit Consumer (idempotent persistence)
```

## Tech Stack

| Component | Technology | Version |
|-----------|-----------|---------|
| Runtime | Java | 17 |
| Framework | Spring Boot | 3.2.5 |
| Database | PostgreSQL | 16 |
| Cache | Redis | 7 |
| Messaging | Kafka (KRaft) | 3.7 |
| FIDO2 | WebAuthn4J | 0.22.2 |
| JWT | JJWT (RS256) | 0.12.5 |
| TOTP | java-otp (RFC 6238) | 0.4.0 |
| Resilience | Resilience4J | 2.2.0 |
| Caching | Caffeine | managed |
| Metrics | Micrometer + Prometheus | managed |
| Dashboards | Grafana | latest |
| API Docs | SpringDoc OpenAPI | 2.5.0 |
| Migration | Flyway | managed |
| Testing | JUnit 5 + Mockito + Testcontainers | managed |

## Quick Start

### Prerequisites
- Java 17+
- Maven 3.9+
- Docker & Docker Compose

### 1. Start Infrastructure

```bash
docker-compose up -d
```

This starts: PostgreSQL (master + tenant), Redis, Kafka (KRaft mode).

### 2. Run the Application

```bash
mvn spring-boot:run
```

### 3. Access

| Service | URL |
|---------|-----|
| **Swagger UI** | http://localhost:8080/swagger-ui.html |
| **API Base** | http://localhost:8080/api/v1/ |
| **Actuator Health** | http://localhost:8080/actuator/health |
| **Prometheus Metrics** | http://localhost:8080/actuator/prometheus |

### 4. Monitoring (Optional)

```bash
docker-compose --profile monitoring up -d
```

| Service | URL | Credentials |
|---------|-----|-------------|
| **Grafana** | http://localhost:3000 | admin / admin |
| **Prometheus** | http://localhost:9090 | — |

## Multi-Tenant Architecture (BYODB)

Each tenant gets a **physically separate database** with full data isolation:

- **Master DB** — Tenant registry (connection strings, RP config, feature flags)
- **Tenant DBs** — Per-tenant schema with users, credentials, audit logs
- **Dynamic Routing** — `AbstractRoutingDataSource` with lazy HikariCP pool creation
- **Auto-Migration** — Flyway runs automatically when a new tenant pool is created
- **Redis Isolation** — All keys prefixed with `{tenantId}:` via `TenantKeyPrefix`
- **FIDO2 Isolation** — Each tenant has its own RP ID, RP Name, and allowed origins

## Risk Engine Signals

| Signal | Weight | Source |
|--------|--------|--------|
| New device detected | +25 | `login_history` lookup |
| Failed velocity (3+ in 10 min) | +20 | `login_history` count |
| Account previously locked | +20 | `users.locked_until` |
| Unusual hour (23:00–05:00 UTC) | +10 | Request timestamp |

**Scoring:** LOW (0–30) → ALLOW, MEDIUM (31–60) → STEP_UP, HIGH (61–100) → BLOCK

All responses include explainable `factors[]` — never just a score.

## Key Design Decisions

| Decision | Rationale |
|----------|-----------|
| **Modular Monolith** | Auth flow is synchronous — every module is on the critical path. Splitting adds network hops with no benefit at this scale. |
| **No Separate Auth Server** | Key isolation matters when multiple services exist. With one service, separation is security theater. |
| **Kafka Fire-and-Forget** | Audit writes never block login. If Kafka is down, login succeeds and the missed event is logged. |
| **Refresh Token Hashing** | Raw UUID to client, SHA-256 hash in DB. Combined with 30-second grace period rotation. |
| **Opaque MFA Token** | TOTP verify accepts `mfaToken` not `userId` — prevents targeted DoS on the attempt limit. |
| **Passkey Sign Counter Skip** | Modern passkeys (iCloud, Google) return counter=0. Strict enforcement would block legitimate users. |
| **Database-Per-Tenant** | Auth data demands physical isolation — a query bug in shared schema leaks credentials across tenants. |

See [docs/adr/](docs/adr/) for full Architecture Decision Records.

## API Endpoints

### Authentication
| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| POST | `/api/v1/fido2/register/options` | No | Generate FIDO2 registration challenge |
| POST | `/api/v1/fido2/register/verify` | No | Verify attestation and store credential |
| POST | `/api/v1/fido2/login/options` | No | Generate FIDO2 login challenge |
| POST | `/api/v1/fido2/login/verify` | No | Verify assertion → Risk → Policy → JWT |
| POST | `/api/v1/auth/refresh` | No | Rotate refresh token |
| POST | `/api/v1/auth/logout` | JWT | Revoke refresh token + blocklist JWT |
| GET | `/api/v1/auth/me` | JWT | Current user profile |

### MFA
| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| POST | `/api/v1/mfa/totp/setup` | JWT | Generate TOTP secret + otpauth URI |
| POST | `/api/v1/mfa/totp/verify-setup` | JWT | Confirm TOTP enrollment |
| POST | `/api/v1/mfa/totp/verify` | No | Verify TOTP code (step-up flow) |
| GET | `/api/v1/mfa/status` | JWT | Check TOTP enrollment status |

### Admin
| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| GET | `/api/v1/admin/audit-logs` | JWT | Paginated audit log query |
| POST | `/api/v1/admin/tenants` | JWT | Onboard new tenant |

## Testing

```bash
# Unit tests
mvn test

# Integration tests (requires Docker)
mvn verify -Pintegration

# Coverage report
mvn test jacoco:report
# Open target/site/jacoco/index.html
```

## Project Structure

```
src/main/java/com/trustauth/platform/
├── audit/          Kafka consumer, audit persistence, admin API
├── auth/           JWT RS256, refresh tokens, Spring Security
├── common/         GlobalExceptionHandler, RFC 7807, metrics, health, resilience, tenant
├── event/          Kafka producer, CloudEvents v1.0
├── fido2/          WebAuthn4J register/login, Redis challenges
├── mfa/            TOTP RFC 6238, step-up trigger, AES-256 secret encryption
├── policy/         DB-driven rules → ALLOW/STEP_UP/BLOCK, Caffeine caching
├── risk/           Signal scoring → LOW/MEDIUM/HIGH + explainable factors
├── security/       TenantFilter, CorrelationIdFilter, JwtAuthFilter, RateLimitFilter
└── user/           User entity, account lock (10 failures → 30 min lock)
```

## License

This project is for educational and portfolio purposes.
