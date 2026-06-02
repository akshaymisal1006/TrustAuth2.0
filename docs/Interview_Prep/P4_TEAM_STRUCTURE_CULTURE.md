# TrustAuth 2.0 — Team Structure, Roles & Engineering Culture
### Production Series | DOC P4 of 4

> How the team that built and operates TrustAuth is structured, who owns what,
> and how engineering decisions are made. Essential for "tell me about your team" questions.

---

## Table of Contents
1. [Overall Team Structure](#1-team-structure)
2. [Engineering Roles — Responsibilities in Detail](#2-engineering-roles)
3. [Ownership Map — Who Owns What](#3-ownership-map)
4. [RACI Matrix — Decision Making](#4-raci)
5. [Sprint Structure & Ceremonies](#5-sprint-structure)
6. [Code Review Process & Standards](#6-code-review)
7. [On-Call & Incident Culture](#7-oncall-culture)
8. [Architecture Decision Records (ADRs)](#8-adrs)
9. [New Developer Onboarding](#9-onboarding)
10. [Career Path & Growth](#10-career-path)
11. [Interview Q&A — 12 Questions](#11-interview-qa)

---

## 1. Overall Team Structure

### Team: TrustAuth Platform (8 People)

```
┌─────────────────────────────────────────────────────────────────────┐
│  Engineering Manager (1)                                            │
│  Reports to: VP Engineering                                         │
│  Responsible for: Roadmap, team health, hiring, stakeholder mgmt   │
└─────────────────────────────────────────┬───────────────────────────┘
                                          │
          ┌───────────────────────────────┼──────────────────────────┐
          │                               │                          │
┌─────────▼──────────┐       ┌────────────▼──────────┐  ┌───────────▼──────────┐
│  Backend Squad (3) │       │  Security Squad (2)   │  │  DevOps/Infra (2)    │
│                    │       │                       │  │                      │
│  Sr. SWE (Lead)    │       │  Security Engineer    │  │  Sr. DevOps Engineer │
│  SWE (Mid)         │       │  (AppSec, pentest,    │  │  (AWS, Terraform,    │
│  SWE (Junior)      │       │   threat modeling)    │  │   Kafka, observ.)    │
│                    │       │                       │  │                      │
│  Own: FIDO2,       │       │  Auth Engineer        │  │  DevOps Engineer     │
│  Risk Engine,      │       │  (Auth protocols,     │  │  (CI/CD, Docker,     │
│  PolicyEngine,     │       │   cryptography,       │  │   monitoring)        │
│  MFA, Events       │       │   compliance)         │  │                      │
└────────────────────┘       └───────────────────────┘  └──────────────────────┘
```

### Cross-Functional Team (External but closely involved)
```
Product Manager:  Defines tenant requirements, prioritizes roadmap
QA Engineer:      E2E test automation, security regression tests
Technical Writer: API documentation, tenant integration guides
Solutions Architect: Pre-sales, tenant architecture reviews
```

---

## 2. Engineering Roles — Responsibilities in Detail

### Engineering Manager
```
Day-to-day:
  ✦ Weekly 1:1s with each team member
  ✦ Sprint planning + grooming facilitation
  ✦ Stakeholder communication (business, security, compliance)
  ✦ Incident escalation (notified for P1s)
  ✦ Hiring (reviews all candidate interviews, makes offers)

Strategic:
  ✦ 6-month roadmap planning with Product Manager
  ✦ Build vs Buy decisions (e.g., use WebAuthn4J or build our own)
  ✦ Architecture review sign-off
  ✦ Budget for AWS spend + tooling
```

### Senior Software Engineer (Backend Lead)
```
Technical ownership:
  ✦ Core authentication flow architecture (FIDO2, Risk, Policy, JWT)
  ✦ Architecture Decision Records (ADRs) — writes them, gets team buy-in
  ✦ Code review of all architectural changes
  ✦ Performance optimization (query tuning, JVM tuning)
  ✦ Technical interviews for SWE candidates

Day-to-day:
  ✦ Implements complex features (new risk signals, policy engine extensions)
  ✦ Mentors junior engineers (weekly pair programming, code walkthrough)
  ✦ Incident P1 escalation contact (woken up if on-call can't resolve)
  ✦ Sprint tech lead (breaks down epics into implementable stories)

In TrustAuth specifically:
  ✦ Designed the Transactional Outbox Pattern
  ✦ Chose database-per-tenant isolation
  ✦ Wrote the initial ImpossibleTravelDetector spec
```

### Software Engineer (Mid-Level)
```
Technical ownership:
  ✦ Specific modules (e.g., Audit module, MagicLink, TOTP)
  ✦ Unit + integration tests for owned modules
  ✦ API contract definitions (OpenAPI specs)

Day-to-day:
  ✦ Implements features from JIRA tickets
  ✦ Writes unit + integration tests (owns test coverage for their module)
  ✦ Participates in code review (gives + receives reviews)
  ✦ On-call rotation (every 4 weeks primary)
  ✦ Writes RFC comments on ADRs
```

### Junior Software Engineer
```
Day-to-day:
  ✦ Implements well-defined tickets (isolated features, bug fixes)
  ✦ Writes unit tests
  ✦ Participates in code review (gives reviews with guidance)
  ✦ Pair programs with senior/mid engineers for complex tasks
  ✦ Maintains documentation
  ✦ Not on primary on-call yet (shadowing secondary on-call)

Growth goals (6 months):
  ✦ Own one complete module independently
  ✦ Write and lead one ADR
  ✦ Primary on-call rotation
```

### Security Engineer (AppSec)
```
Technical ownership:
  ✦ Threat model for all new features (STRIDE methodology)
  ✦ Penetration testing (quarterly)
  ✦ OWASP Top 10 compliance review
  ✦ Security review gate for all PRs touching auth flow
  ✦ Incident response lead for security incidents

Day-to-day:
  ✦ Reviews all PRs touching authentication, token handling, crypto
  ✦ Runs DAST (Dynamic Application Security Testing) on staging
  ✦ Manages vulnerability disclosure program
  ✦ Updates OWASP Dependency Check exclusions + reviews findings
```

### Authentication Engineer (Protocols)
```
Technical ownership:
  ✦ FIDO2/WebAuthn spec compliance
  ✦ OAuth2/OIDC SSO integration
  ✦ TOTP (RFC 6238) implementation
  ✦ JWT standards (RFC 7519) adherence
  ✦ Cryptography choices (key sizes, algorithms)

Day-to-day:
  ✦ Tracks FIDO Alliance spec updates
  ✦ Tests with real authenticators (YubiKey, Touch ID, Android biometrics)
  ✦ Validates WebAuthn4J library behavior against spec
  ✦ Writes security-sensitive integration tests
```

### Senior DevOps Engineer
```
Technical ownership:
  ✦ AWS infrastructure (Terraform ownership)
  ✦ ECS cluster + task definitions
  ✦ Aurora + ElastiCache + MSK provisioning + tuning
  ✦ CI/CD pipeline (GitHub Actions workflows)
  ✦ Monitoring stack (CloudWatch, Grafana, PagerDuty setup)
  ✦ Incident response infrastructure (runbooks, escalation paths)

Day-to-day:
  ✦ Reviews all infrastructure PRs
  ✦ Capacity planning (monthly)
  ✦ AWS cost optimization (reserved instances, savings plans)
  ✦ Security group + IAM policy reviews
  ✦ Disaster recovery drills (quarterly)
```

### DevOps Engineer
```
Technical ownership:
  ✦ Docker image builds + ECR lifecycle policies
  ✦ GitHub Actions workflow maintenance
  ✦ Terraform modules (assisted by Sr. DevOps)
  ✦ CloudWatch Logs Insights queries + dashboards

Day-to-day:
  ✦ Triages CloudWatch alerts
  ✦ Maintains Grafana dashboards
  ✦ Responds to P3 on-call alerts
  ✦ Automates repetitive operational tasks
```

---

## 3. Ownership Map — Who Owns What

### Code Ownership (GitHub CODEOWNERS)
```
# .github/CODEOWNERS

# Backend modules → Backend Lead required to approve
src/main/java/com/trustauth/platform/fido2/      @nikita-lead @security-engineer
src/main/java/com/trustauth/platform/risk/       @nikita-lead
src/main/java/com/trustauth/platform/policy/     @nikita-lead @auth-engineer
src/main/java/com/trustauth/platform/audit/      @mid-swe
src/main/java/com/trustauth/platform/common/     @nikita-lead
src/main/java/com/trustauth/platform/event/      @mid-swe

# Security-sensitive paths → Security Engineer required
src/main/java/com/trustauth/platform/auth/       @security-engineer @nikita-lead
src/main/java/com/trustauth/platform/mfa/        @auth-engineer @security-engineer

# Infrastructure → DevOps required
terraform/                                        @sr-devops
.github/workflows/                                @sr-devops @devops-engineer
Dockerfile                                        @devops-engineer

# Test coverage → Module owners required
src/test/                                         @nikita-lead
```

### Service Ownership (PagerDuty)
```
Service: TrustAuth-Auth-Flow
  Primary owner: Backend Squad
  Escalation: Backend Lead → Engineering Manager

Service: TrustAuth-Infrastructure
  Primary owner: DevOps Squad
  Escalation: Sr. DevOps → Engineering Manager

Service: TrustAuth-Security-Events
  Primary owner: Security Squad
  Escalation: Security Engineer → Engineering Manager
```

---

## 4. RACI Matrix — Decision Making

| Decision | Engineering Manager | Backend Lead | Security Engineer | Sr. DevOps | Auth Engineer |
|----------|---------------------|-------------|------------------|------------|---------------|
| Add a new risk signal | Informed | **Responsible** | Consulted | Informed | Consulted |
| Change JWT expiry time | Informed | Consulted | **Responsible** | Informed | **Accountable** |
| Add a new Kafka topic | Informed | Consulted | Informed | **Responsible** | Informed |
| Major DB schema change | Informed | **Responsible** | Consulted | Consulted | Informed |
| Upgrade AWS service version | **Accountable** | Informed | Informed | **Responsible** | Informed |
| Incident response lead | Notified | Consulted | **Responsible** (security) | **Responsible** (infra) | Informed |
| New tenant onboarding | **Accountable** | Informed | Consulted | **Responsible** | Informed |
| Architecture Decision (ADR) | Reviewed | **Responsible** | Consulted | Consulted | Consulted |
| On-call rotation change | **Responsible** | Consulted | Informed | Consulted | Informed |
| Vendor/library selection | **Accountable** | **Responsible** | Consulted | Consulted | Consulted |

> R = Responsible (does the work), A = Accountable (final decision), C = Consulted, I = Informed

---

## 5. Sprint Structure & Ceremonies

### Sprint Duration: 2 Weeks

### Sprint Calendar (2-week cycle)

```
Week 1, Monday:    Sprint Planning (2 hours)
  ├── Product Manager presents priorities
  ├── Backend Lead estimates stories (planning poker)
  ├── Commit to sprint goal
  └── Stories assigned to engineers

Week 1–2, Daily:   Daily Standup (15 min, async-first)
  ├── Each engineer posts in Slack: "Done / Doing / Blockers"
  └── Sync standup only if a blocker needs team discussion

Week 1, Wednesday: Backlog Grooming (1 hour, bi-weekly)
  ├── Refine stories for next sprint
  ├── Break down epics
  └── Add acceptance criteria

Week 2, Thursday:  Sprint Demo (1 hour)
  ├── Each engineer demos their completed feature on staging
  ├── Product Manager + Security team invited
  └── Feedback incorporated into next sprint backlog

Week 2, Friday:    Sprint Retrospective (1 hour)
  ├── Format: Start / Stop / Continue
  ├── Action items assigned with owners
  └── 1 action item from previous retro reviewed
```

### Definition of Done
```
✅ Code reviewed (2 approvals)
✅ Unit tests written + passing
✅ Integration tests updated (if DB schema changes)
✅ All CI checks passing (tests + security scan)
✅ Security review: if touching auth flow, security engineer approved
✅ Deployed to staging (auto-deploy on merge to develop)
✅ Staging smoke test: manual API test on staging environment
✅ JIRA ticket updated + linked to PR
✅ API documentation updated (OpenAPI spec)
✅ No new CRITICAL/HIGH CVEs introduced
```

### Story Sizing (Fibonacci)
```
1 point:   Trivial change, < 2 hours. E.g., update config value, add log line
2 points:  Small isolated change, < 4 hours. E.g., add new endpoint, fix bug
3 points:  Medium complexity, < 1 day. E.g., add risk signal, update DB schema
5 points:  Complex feature, 1–2 days. E.g., implement CQRS audit read model
8 points:  Major feature, 3–5 days. E.g., full FIDO2 registration flow
13 points: Too large → split into smaller stories
```

---

## 6. Code Review Process & Standards

### Review Requirements
```
All PRs require:
  - 2 approvals from team members
  - 1 approval must be from module CODEOWNER
  - Security-sensitive PRs: 1 approval from security engineer

PR Size Guidelines:
  Target: < 400 lines changed
  > 400 lines: split into smaller PRs or request an exception
  (Large PRs get lower-quality reviews — reviewers lose focus)
```

### Review Checklist (Mental Model)
```
Correctness:
  □ Does the code do what the ticket says?
  □ Are edge cases handled? (null checks, empty lists, negative numbers)
  □ Are exceptions handled correctly? (not swallowed silently)
  □ Is error handling correct (right HTTP status, RFC 7807 format)?

Security:
  □ No hardcoded secrets (passwords, keys, tokens)
  □ Input validation on all user-provided data
  □ SQL: JPA parameterized queries (no string concatenation)
  □ No PII in log statements
  □ No sensitive data in exception messages (shown to users)

Performance:
  □ N+1 query problem? (eager loading when needed, batch fetches)
  □ Large collections handled in batches (not all at once)
  □ DB queries indexed (check EXPLAIN plan for complex queries)
  □ No blocking operations on HTTP thread (especially: Thread.sleep)

Observability:
  □ Key business events logged at INFO level
  □ Errors logged at ERROR level with correlationId
  □ Metrics emitted for new features (Micrometer counters/timers)
  □ No MDC context leakage (always cleared in finally)

Tests:
  □ Happy path covered
  □ Error path covered (what if DB throws? what if Redis unavailable?)
  □ Test names describe the scenario (not testMethod1())
  □ No @Ignore or @Disabled without explanation
```

### Code Review Culture
```
DO:
  ✦ Ask questions rather than make demands: "Could we..." instead of "You must..."
  ✦ Explain the WHY: "I'd prefer X because [reason], thoughts?"
  ✦ Distinguish blocking vs non-blocking comments: [blocking] vs [nit]
  ✦ Review within 24 hours (don't block teammates)
  ✦ Approve when satisfied, not when perfect

DON'T:
  ✗ Nitpick style issues (we have checkstyle for that)
  ✗ Request rewrites without explanation
  ✗ Leave PRs unreviewed for > 2 days
  ✗ Block on personal preference, only on correctness/security/performance
```

---

## 7. On-Call & Incident Culture

### On-Call Principles
```
1. "The pager is a communication tool, not a punishment"
   → If you're paged too often: fix the root cause, not the person

2. Blame-free incident culture
   → Root cause analysis focuses on system failures, not human error
   → "How did our system allow this to happen?" not "Who screwed this up?"

3. Psychological safety
   → Junior engineers are NOT on primary on-call alone
   → Every P1 page has a secondary on-call as backup
   → If you're overwhelmed: escalate immediately, no stigma

4. On-call compensation
   → Time off the following week equivalent to weekend paging
   → Quarterly on-call bonus for all engineers in rotation
```

### Post-Incident Review (PIR) Process
```
After every P1/P2 incident:
  1. Timeline document (written within 24 hours by incident lead)
     → Chronological: what happened, when, who noticed, what actions were taken
  
  2. PIR meeting (within 72 hours, ~90 minutes)
     → Participants: all involved engineers + EM
     → NOT a blame session — "5 Whys" root cause analysis
  
  3. Action items (assigned, with due dates, tracked in JIRA)
     → "Add alarm for X before Y happens" (monitoring gap)
     → "Implement circuit breaker for Z" (resilience gap)
     → "Update runbook for Q scenario" (documentation gap)
  
  4. Follow-up: 2 weeks later, all action items reviewed in retro
```

### PIR Template
```markdown
## Incident Report: TrustAuth-{DATE}-{SHORT_DESCRIPTION}

### Impact
- Affected: {X% of logins / specific tenants}
- Duration: {start time} → {resolution time} = {total duration}
- User impact: {login failures / degraded performance}

### Timeline
| Time (UTC) | Event | Actor |
|------------|-------|-------|
| 02:15 | PagerDuty alert fired: trustauth-high-error-rate | System |
| 02:20 | On-call engineer acknowledges | Nikita |
| 02:22 | Identified: Aurora CPU at 100%, connections saturated | Nikita |
| 02:25 | Action: increased Aurora max ACU to 32 | Nikita |
| 02:35 | Error rate dropped to < 0.1% | System |
| 02:40 | All clear declared | Nikita |

### Root Cause
A new tenant with unexpectedly high volume joined. Their large login_history table
caused full table scans due to missing index on (user_id, success, created_at).

### Resolution
Added composite index: CREATE INDEX CONCURRENTLY ...
Increased Aurora ACU ceiling from 16 to 32.

### What Went Well
- Alert fired within 3 minutes of degradation
- On-call was able to identify and resolve without escalation

### What Could Be Improved
- Missing index not caught in PR review (no EXPLAIN plan requirement)
- No tenant-specific DB performance baseline alarms

### Action Items
| Item | Owner | Due |
|------|-------|-----|
| Add EXPLAIN PLAN to code review checklist | Backend Lead | 2024-02-01 |
| Create alarm: per-tenant query latency > 200ms | DevOps | 2024-02-05 |
| Add index on login_history for all tenant DBs | Mid SWE | 2024-01-28 |
```

---

## 8. Architecture Decision Records (ADRs)

### What is an ADR?
An ADR (Architecture Decision Record) is a short document that captures an important
architectural decision, its context, and its consequences. We write one for every significant
technical decision so future engineers understand *why* the system is built the way it is.

### ADR Location
```
docs/adr/
├── ADR-001-database-per-tenant.md
├── ADR-002-modular-monolith-over-microservices.md
├── ADR-003-rs256-jwt-over-hs256.md
├── ADR-004-transactional-outbox-pattern.md
├── ADR-005-webauthn4j-library-choice.md
├── ADR-006-redis-challenge-store.md
├── ADR-007-caffeine-for-policy-cache.md
└── ADR-008-ecs-fargate-over-eks.md
```

### ADR Template
```markdown
# ADR-{N}: {Short Title}

## Status
[Proposed | Accepted | Deprecated | Superseded by ADR-{M}]

## Context
What is the situation/problem that requires this decision?
What are the constraints and goals?

## Decision
What did we decide to do?

## Options Considered
| Option | Pro | Con |
|--------|-----|-----|
| Option A | ... | ... |
| Option B (chosen) | ... | ... |

## Consequences
### Positive
- What benefits does this decision bring?

### Negative / Trade-offs
- What do we give up or accept?

### Risks
- What could go wrong?
- What would cause us to reconsider?

## References
- Link to relevant docs, RFCs, blog posts
```

### Example: ADR-001 (Database-Per-Tenant)
```markdown
# ADR-001: Database-Per-Tenant Isolation

## Status
Accepted

## Context
TrustAuth is a multi-tenant authentication platform. We need to choose how to isolate
tenant data. Security is the primary constraint — a data leak between tenants is catastrophic
for an auth platform.

## Decision
Each tenant gets a physically separate PostgreSQL database.

## Options Considered
| Option | Pro | Con |
|--------|-----|-----|
| Row-level security (shared table) | Simple schema | SQL bug can cross tenants; no physical isolation |
| Schema-per-tenant | Better isolation | Still same PostgreSQL instance; schema pollution |
| Database-per-tenant (chosen) | Physical isolation | More connection pools; more migration overhead |

## Consequences
### Positive
- A SQL bug cannot expose cross-tenant data (different databases)
- GDPR: each tenant's data can be in a different region
- Tenant backup/restore is independent

### Negative
- HikariCP pool per tenant (connection overhead at scale)
- Flyway migration must run per tenant

### Risks
- At 1000+ tenants: connection pool explosion → mitigate with PgBouncer
- Operational overhead: more databases to monitor

## References
- https://www.postgresql.org/docs/current/ddl-rowsecurity.html
- https://docs.aws.amazon.com/AmazonRDS/latest/AuroraUserGuide/aurora-multi-master.html
```

---

## 9. New Developer Onboarding

### Week 1: Environment & Context
```
Day 1:
  □ Hardware setup + GitHub access + AWS IAM credentials (readonly first)
  □ Read README.md + all ADRs in docs/adr/
  □ Run docker-compose up, start the app locally, call an API
  □ Read DOC 1 (Project Master Overview) from Interview_Prep docs

Day 2:
  □ Code walkthrough with Backend Lead (2 hours): tour of all modules
  □ Read DOC 2 (FIDO2) and run a complete registration + login locally
  □ Set up debugging breakpoints in Fido2LoginService.verifyAssertion()

Day 3:
  □ Read DOC 3 (Risk Engine) — understand all 6 signals
  □ Write a simple new risk signal (time zone mismatch — practice)
  □ Submit first PR (documentation improvement or minor bug fix)

Day 4–5:
  □ Shadow on-call engineer for 1 week (no responsibility, just observe)
  □ Read DOC 5 (Kafka) + trace an event from login to audit_events
  □ Read DOC 7 (Multi-tenancy) + understand TenantContextHolder risk
```

### Week 2: First Real Task
```
□ Pick up a "good first issue" ticket (labeled in JIRA)
□ Pair program with mid-level engineer for the first day of the ticket
□ Write the code + tests independently
□ Submit PR for code review
□ Respond to review comments
□ Deploy to staging via auto-deploy on develop merge
□ Smoke test on staging before demo
```

### Week 3–4: Independence
```
□ Primary owner of a small module
□ On-call secondary rotation begins (shadowing, not primary)
□ Lead a backlog grooming session
□ Write first ADR (for a minor technical decision in their module)
```

### Buddy System
- Every new engineer is paired with a senior buddy for the first 30 days
- Buddy is the first point of contact for any question (no question is too small)
- 30-minute daily check-in for the first 2 weeks

---

## 10. Career Path & Growth

### Engineering Ladder
```
Junior SWE (L3)
  → Mid SWE (L4) — owns a module, writes ADRs, code review participant
    → Senior SWE (L5) — leads architecture, mentors juniors, cross-team impact
      → Staff SWE (L6) — defines technical direction across multiple teams
        → Principal SWE (L7) — company-wide technical leadership

DevOps Ladder:
  DevOps Engineer → Senior DevOps → Staff DevOps → Infrastructure Lead
```

### Promotion Criteria (L4 → L5 Example)
```
Technical:
  ✦ Independently owns and delivers complex features (5+ points, multiple sprints)
  ✦ Writes thorough, useful code reviews (not just approvals)
  ✦ Leads at least 2 ADRs with measurable positive outcome
  ✦ On-call primary for 6+ months without escalations

Leadership:
  ✦ Mentors 1+ junior engineers effectively (junior's growth is the metric)
  ✦ Drives sprint technical breakdown without prompting
  ✦ Proactively identifies risks before they become incidents

Collaboration:
  ✦ Cross-squad impact (worked with security or devops squad on shared problem)
  ✦ Positive feedback from peers in 360 review
```

### Learning Budget
```
Per engineer per year:
  $2,000 — conferences, books, courses
  5 days — dedicated learning time (not counted as sprint capacity)

Company-sponsored certifications relevant to TrustAuth:
  AWS Solutions Architect Associate/Professional
  CISSP or CEH (for security engineers)
  Certified Kubernetes Administrator (future EKS migration)
  CIPP/E (GDPR, for anyone on compliance-facing work)
```

---

## 11. Interview Q&A — 12 Questions

**Q1: Tell me about the team you worked with on TrustAuth.**
> We were an 8-person team: 3 backend engineers, 2 security engineers, 2 DevOps engineers, and
> an engineering manager. The team was split into functional squads — backend owned the auth
> logic (FIDO2, risk engine, policy), security owned threat modeling and protocol compliance,
> and DevOps owned the AWS infrastructure and CI/CD pipeline.
>
> I was on the backend squad as a mid-level engineer, owning the Audit module and the MagicLink
> flow. I also contributed to the Risk Engine signals (particularly the impossible travel detector)
> and participated in the Outbox Pattern design discussion.

**Q2: How did you handle technical disagreements in your team?**
> We used ADRs (Architecture Decision Records) to make decisions visible and structured. Anyone
> who wanted to propose a change would write an ADR draft, list the options with pros/cons, and
> share it for asynchronous review.
>
> A concrete example: there was debate about using shared schema vs. database-per-tenant. The
> backend lead wrote ADR-001 laying out both options. After discussion (the security engineer
> pointed out row-level security SQL bugs could cross tenants), the team reached consensus on
> database-per-tenant. The ADR captured the rationale — 6 months later when a new engineer
> asked "why separate databases?", we pointed them to ADR-001.

**Q3: How did you collaborate with the security team?**
> The security engineer was a required CODEOWNER on all files under `fido2/` and `auth/`. Every
> PR touching authentication required their approval. This wasn't bureaucracy — they would often
> catch issues we didn't: a timing vulnerability in token comparison, an MDC leak that could
> expose tenant context.
>
> The auth engineer (protocol specialist) gave us confidence that we were implementing the WebAuthn
> spec correctly. They tested with real authenticators (YubiKey 5C, iPhone Face ID, Android fingerprint).
> Without this role, we could have passed our own tests but failed against real-world devices.

**Q4: How did you decide what to build vs. buy?**
> We used a "build vs. buy" discussion framework: Do we have a unique competitive advantage in
> building this? Does this need to evolve with our specific requirements?
>
> Examples:
> - **WebAuthn4J (buy):** WebAuthn crypto verification is a spec-defined operation. Building it
>   correctly (ECDSA, CBOR, all the edge cases) would take months and carry significant security risk.
>   Library is audited, maintained by the FIDO community. Clear buy decision.
> - **Risk Engine (build):** The signals (impossible travel, velocity, geo mismatch) and their weights
>   are specific to our tenant requirements. A generic fraud SaaS product doesn't know our tenants'
>   risk profiles. Clear build decision.
> - **MaxMind GeoLite2 (buy):** Building a GeoIP database is not our core competency. Buy.

**Q5: How did you ensure the junior engineer's code quality without micromanaging?**
> Two mechanisms:
>
> 1. **Pair programming on first task:** The junior codes, I observe and ask questions rather than
>    telling. "What happens if `geo` is null here?" — they reason through it and add the null check.
>    They learn by doing, not by being told.
>
> 2. **Code review as a teaching tool:** When reviewing their PRs, I don't just say "fix this."
>    I explain: "[blocking] This has a TOCTOU race condition — if we use GET + DEL instead of GETDEL,
>    two concurrent requests could both GET the challenge. Use `redisTemplate.opsForValue().getAndDelete()`."
>    The explanation becomes a learning moment that generalizes beyond this PR.

**Q6: How did you handle a situation where you disagreed with a decision that had already been made?**
> When the initial OutboxProcessor implementation used `break` (which stalls processing on the
> first failed event), I flagged it in code review. The original author believed a failed Kafka
> send was serious enough to stop the entire cycle.
>
> I documented my concern: a single poison-pill or temporary Kafka timeout would block ALL subsequent
> audit events — a much bigger problem than one delayed event. I proposed `continue` — treat each
> event independently. The security engineer weighed in (concerned about silent failure accumulation)
> and suggested the retryCount + FAILED status as the safety valve.
>
> We converged on `continue` with retryCount + FAILED status + the DLT consumer for alerting.
> The key: I raised the concern constructively, with concrete failure scenarios, not just "I think
> we should do X." The decision was documented in the ADR.

**Q7: How did you estimate work as a mid-level engineer?**
> I use story points (Fibonacci: 1, 2, 3, 5, 8) with reference stories as anchors:
> - 3 points = "add a new risk signal" (I've done it, I know: 1 service method + 1 repo query + tests)
> - 5 points = "streaming export endpoint" (new endpoint + ResponseBody + CSV format + tests)
> - 8 points = "CQRS audit read model" (multiple services, Elasticsearch setup, consumer changes)
>
> I try to break anything > 8 points into smaller pieces. A 13-point story usually means I don't
> fully understand the requirements — the break-down process is the understanding.

**Q8: What did your sprint velocity look like and how did you track it?**
> Team velocity: ~40 story points per sprint (2 weeks) for 3 backend engineers.
> ~13 points per engineer on average.
>
> We tracked velocity in JIRA (burndown chart). We used velocity to set realistic commitments —
> Product Manager couldn't push more than 40 points into a sprint without negotiating scope.
>
> Velocity dipped during weeks with: production incidents (lost 8–16 hours), tech debt sprints
> (1 sprint per quarter dedicated to no-feature work), onboarding new engineers.

**Q9: How did your team prioritize security vs. feature velocity?**
> Security was non-negotiable for us — it's our product's core value proposition. We had a few
> practices that embedded security into the development process:
>
> 1. **Security review gate:** Auth-touching PRs required security engineer approval. This wasn't optional.
> 2. **Threat modeling for new features:** Any new endpoint or auth flow got a 30-minute threat
>    modeling session (STRIDE) before we wrote a line of code.
> 3. **OWASP Dependency Check in CI:** No ship if HIGH/CRITICAL CVE introduced.
> 4. **Quarterly penetration testing:** External red team. Findings became P1 issues, immediately
>    on the backlog.
>
> Feature velocity never came at the cost of security. If a feature needed a security shortcut,
> it was delayed, not shipped insecurely.

**Q10: How did you handle the multi-database scenario (PostgreSQL, MySQL, CockroachDB, Oracle)?**
> The docker-compose environment showed the platform's ability to support heterogeneous databases
> — different tenants can run on different DB engines. This is a key differentiator: a legacy
> enterprise tenant might already have Oracle infrastructure; we can connect to it without requiring
> a migration.
>
> AbstractRoutingDataSource supports any JDBC-compatible DB. JPA Hibernate abstracts the SQL dialect
> differences. Flyway has multi-database support — we write standard SQL that Flyway adapts per dialect.
>
> In practice (production): we target Aurora PostgreSQL as the standard for new tenants. Legacy
> enterprise tenants can retain their MySQL or Oracle. Our app is DB-agnostic by design.

**Q11: How did you manage technical debt in a fast-moving project?**
> We allocated one sprint per quarter (called "Tech Debt Sprint") with no new feature work.
> During planning, engineers nominated tech debt items: missing tests, incomplete error handling,
> slow queries, outdated dependencies. The team voted on priority.
>
> Outside these sprints, we used the "boy scout rule": leave the campsite cleaner than you found it.
> If you're touching a file with missing tests, add the tests. If you're in a class with a known
> N+1 query, fix it while you're there.
>
> We also tracked tech debt in a JIRA component called "TechDebt" with severity labels. Product
> Manager reviewed it quarterly — some items made it into regular sprints if they were blocking
> new features.

**Q12: What would you do differently if you were starting TrustAuth from scratch?**
> Three things:
>
> 1. **Start with OpenTelemetry distributed tracing from day one.** We built correlationId propagation
>    manually (MDC, Kafka headers). OpenTelemetry would have given us distributed traces automatically.
>    Adding it to an existing system is harder than starting with it.
>
> 2. **Write the ADRs before the code.** Some early decisions (like the ThreadLocal approach for
>    multi-tenancy) were made informally. We understood the `clear()` requirement only after a
>    near-miss. Writing ADR-001 (database-per-tenant) before implementation would have surfaced
>    the `InheritableThreadLocal` vs `ThreadLocal` issue earlier.
>
> 3. **Consumer lag alerting from sprint 1.** We added Kafka consumer lag monitoring in sprint 6.
>    Before that, we had silent audit delays we didn't know about. Observability should be built
>    alongside features, not added as an afterthought.
