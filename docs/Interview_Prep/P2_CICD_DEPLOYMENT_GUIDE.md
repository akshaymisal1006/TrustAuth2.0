# TrustAuth 2.0 — CI/CD Pipeline & Deployment Guide
### Production Series | DOC P2 of 4

> How code goes from a developer's laptop to running in production —
> every step, every check, every gate.

---

## Table of Contents
1. [Development Environment Setup](#1-dev-environment)
2. [Git Branching Strategy](#2-git-branching)
3. [CI Pipeline — GitHub Actions](#3-ci-pipeline)
4. [CD Pipeline — ECS Rolling Deploy](#4-cd-pipeline)
5. [Environment Progression: Dev → Staging → Prod](#5-environments)
6. [Docker Build — Multi-Stage, Security-Hardened](#6-docker-build)
7. [Terraform — Infrastructure as Code](#7-terraform)
8. [Flyway Migration in CI/CD](#8-flyway-cicd)
9. [Feature Flags in Deployment](#9-feature-flags)
10. [Rollback Strategy](#10-rollback)
11. [Secrets in CI/CD — Never in Code](#11-secrets-cicd)
12. [Interview Q&A — 12 Questions](#12-interview-qa)

---

## 1. Development Environment Setup

### Prerequisites
```bash
# Required tools:
- Java 17+ (temurin distribution)
- Maven 3.9+
- Docker Desktop
- Git
- AWS CLI (for ECR push + Secrets Manager)
- Terraform >= 1.2.0
```

### Start Local Infrastructure
```bash
# Start core services (PostgreSQL, Redis, Kafka, MailHog)
docker-compose up -d

# Start with monitoring (Prometheus + Grafana)
docker-compose --profile monitoring up -d

# Check all services healthy
docker-compose ps
```

### Run the Application Locally
```bash
# With default profile (connects to docker-compose services)
mvn spring-boot:run

# With specific profile
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Or after build:
mvn clean package -DskipTests
java -jar target/trustauth-platform-2.0.0-SNAPSHOT.jar
```

### Local Endpoints
| Service | URL |
|---------|-----|
| API | http://localhost:8080/api/v1/ |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Actuator Health | http://localhost:8080/actuator/health |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin/admin) |
| MailHog | http://localhost:8025 |

---

## 2. Git Branching Strategy

### Branch Model: GitHub Flow (simplified GitFlow)
```
main ─────────────────────────────────────────────────────────────►
  │                                                                 │
  ├── feature/TRUST-123-add-geo-mismatch-signal ──────► PR → merge
  │
  ├── feature/TRUST-456-streaming-export ─────────────► PR → merge
  │
  ├── hotfix/TRUST-789-fix-outbox-continue-bug ───────► PR → merge to main + cherry-pick to release
  │
  └── release/v2.1.0 ────────────────────────────────► tag v2.1.0 → production deploy
```

### Branch Naming Conventions
```
feature/TRUST-{ticket}-{short-description}   ← new features
bugfix/TRUST-{ticket}-{short-description}    ← non-critical bugs
hotfix/TRUST-{ticket}-{short-description}    ← critical production bugs
release/v{major}.{minor}.{patch}             ← release candidates
```

### PR Rules
```
Required: 2 approvals from team members
Required: All CI checks pass (build + tests + security scan)
Required: No merge conflicts
Required: Linked JIRA ticket
Optional: Performance test results for database changes
Auto-delete branch on merge
```

---

## 3. CI Pipeline — GitHub Actions

### Current Pipeline (`.github/workflows/ci.yml`)
```yaml
name: TrustAuth CI

on:
  push:
    branches: [main, develop]
  pull_request:
    branches: [main, develop]

jobs:
  build:
    runs-on: ubuntu-latest

    services:
      postgres:           # Real PostgreSQL for integration tests
        image: postgres:16
        env:
          POSTGRES_DB: trustauth_master
          POSTGRES_USER: root
          POSTGRES_PASSWORD: rootpassword
        ports: [5432:5432]
        options: >-
          --health-cmd pg_isready
          --health-interval 10s

      redis:             # Real Redis for integration tests
        image: redis:7
        ports: [6379:6379]

    steps:
    - uses: actions/checkout@v4

    - name: Set up JDK 17
      uses: actions/setup-java@v4
      with:
        java-version: '17'
        distribution: 'temurin'
        cache: maven       # Cache .m2 between runs (faster)

    - name: Compile and Test
      run: mvn clean verify -DskipTests=false

    - name: Upload Test Results
      uses: actions/upload-artifact@v4
      with:
        name: test-results
        path: target/surefire-reports/

    - name: Upload Coverage Report
      uses: actions/upload-artifact@v4
      with:
        name: coverage-report
        path: target/site/jacoco/
```

### Extended Production CI Pipeline (Full Version)
```yaml
name: TrustAuth CI/CD

on:
  push:
    branches: [main]
  pull_request:
    branches: [main]

env:
  AWS_REGION: us-east-1
  ECR_REPOSITORY: trustauth
  ECS_SERVICE: trustauth-prod
  ECS_CLUSTER: trustauth-prod-cluster
  CONTAINER_NAME: trustauth

jobs:
  # ── Stage 1: Build & Test ──────────────────────────────────────────
  test:
    runs-on: ubuntu-latest
    services:
      postgres:
        image: postgres:16-alpine
        env: {POSTGRES_DB: trustauth_master, POSTGRES_USER: trustauth, POSTGRES_PASSWORD: test}
        ports: [5432:5432]
        options: --health-cmd pg_isready --health-interval 10s
      redis:
        image: redis:7-alpine
        ports: [6379:6379]
        options: --health-cmd "redis-cli ping" --health-interval 10s
      kafka:
        image: apache/kafka:3.7.0
        ports: [9092:9092]
        env:
          KAFKA_PROCESS_ROLES: broker,controller
          KAFKA_NODE_ID: "1"
          KAFKA_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093
          KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092

    steps:
    - uses: actions/checkout@v4
    - uses: actions/setup-java@v4
      with: {java-version: '17', distribution: 'temurin', cache: maven}

    - name: Unit Tests
      run: mvn test -Dtest=**/unit/**

    - name: Integration Tests
      run: mvn verify -Pintegration -DskipUnitTests=true
      env:
        SPRING_DATASOURCE_URL: jdbc:postgresql://localhost:5432/trustauth_master
        SPRING_REDIS_HOST: localhost
        SPRING_KAFKA_BOOTSTRAP_SERVERS: localhost:9092

    - name: Code Coverage Check (min 70%)
      run: mvn jacoco:check

    - name: OWASP Dependency Check
      run: mvn org.owasp:dependency-check-maven:check
      continue-on-error: false  # Fail if CVSS >= 7

    - name: Upload Test Reports
      if: always()
      uses: actions/upload-artifact@v4
      with: {name: test-results, path: target/surefire-reports/}

  # ── Stage 2: Security Scan ──────────────────────────────────────────
  security:
    needs: test
    runs-on: ubuntu-latest
    steps:
    - uses: actions/checkout@v4

    - name: Run Trivy (container vuln scan)
      uses: aquasecurity/trivy-action@master
      with:
        scan-type: 'fs'
        scan-ref: '.'
        severity: 'HIGH,CRITICAL'
        exit-code: '1'  # Fail pipeline on HIGH/CRITICAL CVEs

    - name: Secret Scanning (detect leaked creds)
      uses: trufflesecurity/trufflehog@main
      with:
        extra_args: --only-verified

  # ── Stage 3: Build & Push Docker Image ─────────────────────────────
  build-and-push:
    needs: [test, security]
    if: github.ref == 'refs/heads/main' && github.event_name == 'push'
    runs-on: ubuntu-latest
    outputs:
      image: ${{ steps.build.outputs.image }}

    steps:
    - uses: actions/checkout@v4
    - uses: actions/setup-java@v4
      with: {java-version: '17', distribution: 'temurin', cache: maven}

    - name: Build JAR (tests already passed)
      run: mvn package -DskipTests

    - name: Configure AWS credentials
      uses: aws-actions/configure-aws-credentials@v4
      with:
        aws-access-key-id: ${{ secrets.AWS_ACCESS_KEY_ID }}
        aws-secret-access-key: ${{ secrets.AWS_SECRET_ACCESS_KEY }}
        aws-region: ${{ env.AWS_REGION }}

    - name: Login to ECR
      id: login-ecr
      uses: aws-actions/amazon-ecr-login@v2

    - name: Build, tag, push Docker image
      id: build
      env:
        ECR_REGISTRY: ${{ steps.login-ecr.outputs.registry }}
        IMAGE_TAG: ${{ github.sha }}
      run: |
        docker build -t $ECR_REGISTRY/$ECR_REPOSITORY:$IMAGE_TAG .
        docker build -t $ECR_REGISTRY/$ECR_REPOSITORY:latest .
        docker push $ECR_REGISTRY/$ECR_REPOSITORY:$IMAGE_TAG
        docker push $ECR_REGISTRY/$ECR_REPOSITORY:latest
        echo "image=$ECR_REGISTRY/$ECR_REPOSITORY:$IMAGE_TAG" >> $GITHUB_OUTPUT

    - name: Scan pushed image (ECR + Trivy)
      run: |
        aws ecr describe-image-scan-findings \
          --repository-name $ECR_REPOSITORY \
          --image-id imageTag=${{ github.sha }}

  # ── Stage 4: Deploy to Production ──────────────────────────────────
  deploy:
    needs: build-and-push
    runs-on: ubuntu-latest
    environment: production  # Requires manual approval for prod deploys

    steps:
    - name: Configure AWS credentials
      uses: aws-actions/configure-aws-credentials@v4
      with:
        aws-access-key-id: ${{ secrets.AWS_ACCESS_KEY_ID }}
        aws-secret-access-key: ${{ secrets.AWS_SECRET_ACCESS_KEY }}
        aws-region: ${{ env.AWS_REGION }}

    - name: Download task definition
      run: |
        aws ecs describe-task-definition \
          --task-definition trustauth-platform \
          --query taskDefinition > task-definition.json

    - name: Update image in task definition
      id: task-def
      uses: aws-actions/amazon-ecs-render-task-definition@v1
      with:
        task-definition: task-definition.json
        container-name: ${{ env.CONTAINER_NAME }}
        image: ${{ needs.build-and-push.outputs.image }}

    - name: Deploy to ECS
      uses: aws-actions/amazon-ecs-deploy-task-definition@v1
      with:
        task-definition: ${{ steps.task-def.outputs.task-definition }}
        service: ${{ env.ECS_SERVICE }}
        cluster: ${{ env.ECS_CLUSTER }}
        wait-for-service-stability: true  # Block until all tasks healthy

    - name: Notify Slack on deploy
      if: always()
      uses: slackapi/slack-github-action@v1
      with:
        payload: |
          {"text": "TrustAuth deployed: ${{ github.sha }} — ${{ job.status }}"}
      env:
        SLACK_WEBHOOK_URL: ${{ secrets.SLACK_WEBHOOK_URL }}
```

### Pipeline Stages Summary
```
PR opened:
  Stage 1: unit tests + integration tests → 8 min
  Stage 2: security scan (Trivy + TruffleHog) → 3 min
  Total PR feedback: ~11 minutes

Merged to main:
  Stage 1 + 2 (same as PR) → 11 min
  Stage 3: build + push to ECR → 5 min
  [Manual approval gate for production]
  Stage 4: ECS rolling deploy → 5 min
  Total to production: ~21 minutes + approval time
```

---

## 4. CD Pipeline — ECS Rolling Deploy

### How a Deploy Works Step by Step
```
1. GitHub Actions triggers Stage 4 (deploy)
2. Fetch current ECS task definition JSON from AWS API
3. Replace container image tag with new SHA (e.g., sha256-abc123)
4. Register new task definition revision with AWS
5. Update ECS service to use new task definition
6. ECS starts rolling deployment:

   Before:  [Task A v1.0] [Task B v1.0]
   
   Step 1:  [Task A v1.0] [Task B v1.0] [Task C v2.0 STARTING]
   Step 2:  [Task A v1.0] [Task B v1.0] [Task C v2.0 HEALTHY]
            ↑ ALB routes to C while A and B drain
   Step 3:  [Task A DRAINING] [Task B v1.0] [Task C v2.0]
   Step 4:  [Task B v1.0] [Task C v2.0] [Task D v2.0 HEALTHY]
   Step 5:  [Task C v2.0] [Task D v2.0]
   
   After:   [Task C v2.0] [Task D v2.0]

7. GitHub Actions waits for service stability (all tasks healthy)
8. If any task fails health check → ECS rolls back automatically
9. Slack notification on success/failure
```

### Deployment Health Check
```
ECS health check: GET /actuator/health → must return 200 within 5s
Retry: 3 times
Start period: 60s (give Spring Boot time to start)
Failure threshold: 3 consecutive failures → task unhealthy → replaced
```

### Circuit Breaker on Deploy
```
ECS Deployment Circuit Breaker: enabled
  - If > 50% of new tasks fail health check, roll back automatically
  - No manual intervention needed
  - GitHub Actions receives failure status → notifies team
```

---

## 5. Environment Progression: Dev → Staging → Prod

### Three Environments

```
┌─────────────────────────────────────────────────────────────────┐
│  LOCAL (developer machine)                                      │
│  docker-compose up                                              │
│  All services in Docker, no AWS                                 │
│  Data resets on docker-compose down -v                          │
└─────────────────────────────────────────────────────────────────┘
                              │ PR merged to develop
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│  STAGING (AWS us-east-1)                                        │
│  ECS Fargate: 1 task (not HA)                                   │
│  Aurora: db.t3.medium (no serverless, cost saving)              │
│  ElastiCache: 1 node (no replication)                           │
│  MSK: 1 broker (no HA)                                          │
│  Auto-deploys on merge to develop                               │
│  Seeded with anonymised production data                         │
└─────────────────────────────────────────────────────────────────┘
                              │ Release tag cut
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│  PRODUCTION (AWS us-east-1)                                     │
│  ECS Fargate: 2–10 tasks (Multi-AZ)                             │
│  Aurora: Serverless v2 (Multi-AZ)                               │
│  ElastiCache: 2 shards × 1 replica (Multi-AZ)                  │
│  MSK: 3 brokers (3 AZs, SASL/IAM, TLS)                        │
│  Requires manual approval gate before deploy                    │
│  Real tenant data                                               │
└─────────────────────────────────────────────────────────────────┘
```

### Environment Configuration
```
application.yml (base — all environments share):
  trustauth.fido2.challenge-ttl-minutes: 5
  trustauth.audit.retention-days: 90
  ...

application-local.yml:
  spring.datasource.url: jdbc:postgresql://localhost:5432/trustauth_master
  spring.kafka.bootstrap-servers: localhost:9092
  spring.redis.host: localhost

application-staging.yml:
  spring.datasource.url: ${DB_URL}           # from Secrets Manager via ECS
  spring.kafka.bootstrap-servers: ${MSK_URL}
  spring.redis.host: ${REDIS_HOST}
  logging.level.com.trustauth: DEBUG          # more verbose in staging

application-prod.yml:
  spring.datasource.url: ${DB_URL}
  spring.kafka.bootstrap-servers: ${MSK_URL}
  spring.redis.host: ${REDIS_HOST}
  logging.level.com.trustauth: INFO           # INFO only in production
  trustauth.rate-limit.auth.capacity: 10      # production rate limits
```

---

## 6. Docker Build — Multi-Stage, Security-Hardened

### Production Dockerfile (full version)
```dockerfile
# ────────────────────────────────────────────────────────
# Stage 1: Build (full JDK, Maven)
# ────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /workspace

# Copy pom.xml first — Docker layer caches this if pom unchanged
COPY pom.xml .
RUN mvn dependency:go-offline -q   # Pre-download all deps

COPY src ./src
RUN mvn clean package -DskipTests -q

# ────────────────────────────────────────────────────────
# Stage 2: Runtime (minimal JRE — no build tools)
# ────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Security: run as non-root user
RUN addgroup -S trustauth && adduser -S trustauth -G trustauth

# Copy only the fat JAR from build stage
COPY --from=build /workspace/target/trustauth-platform-*.jar app.jar

# Security: non-root ownership
RUN chown trustauth:trustauth app.jar
USER trustauth

# Expose only the app port (not debug ports)
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", \
  # Container-aware JVM settings
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  # Use non-blocking random source (faster in containers)
  "-Djava.security.egd=file:/dev/./urandom", \
  # G1GC for balanced latency/throughput (default in Java 9+)
  "-XX:+UseG1GC", \
  # Expose JMX for CloudWatch Agent (optional)
  "-Dcom.sun.management.jmxremote", \
  "-jar", "app.jar"]
```

### Why Multi-Stage?
- **Stage 1 (build):** Full JDK + Maven + source code = ~600 MB
- **Stage 2 (runtime):** JRE + JAR only = ~180 MB
- **Security:** Build stage has Maven, Git, compiler — not needed at runtime
- **Smaller image = faster ECR pull = faster ECS task startup**

### Container Security Checklist
```
✅ Non-root user (trustauth user, UID 1000)
✅ JRE (not JDK) in runtime stage — no compiler, no jshell
✅ No COPY of source code to runtime stage
✅ No debug ports exposed (only :8080)
✅ Health check configured (ECS uses it for task health)
✅ -XX:+UseContainerSupport (JVM respects cgroup limits)
✅ Trivy scan in CI pipeline (no HIGH/CRITICAL CVEs)
✅ No hardcoded secrets (secrets injected via ECS environment at runtime)
```

---

## 7. Terraform — Infrastructure as Code

### Current Terraform Structure
```
terraform/aws/
├── main.tf          ← Provider, VPC data sources, shared security group
├── variables.tf     ← Input variables (region, environment, db credentials)
├── rds.tf           ← Aurora Serverless v2 cluster
├── elasticache.tf   ← Redis Cluster Mode
└── msk.tf           ← MSK (Managed Kafka)
```

### Production Terraform Plan (Extended)
```hcl
# main.tf
terraform {
  backend "s3" {
    bucket = "trustauth-terraform-state"   # Terraform state in S3
    key    = "prod/terraform.tfstate"
    region = "us-east-1"
    encrypt = true
    dynamodb_table = "trustauth-terraform-locks"  # State locking
  }
}

# VPC (production uses dedicated VPC, not default)
module "vpc" {
  source  = "terraform-aws-modules/vpc/aws"
  version = "~> 5.0"
  name    = "trustauth-prod-vpc"
  cidr    = "10.0.0.0/16"
  azs     = ["us-east-1a", "us-east-1b", "us-east-1c"]
  private_subnets = ["10.0.11.0/24", "10.0.12.0/24", "10.0.13.0/24"]
  public_subnets  = ["10.0.1.0/24",  "10.0.2.0/24",  "10.0.3.0/24"]
  enable_nat_gateway = true
  single_nat_gateway = false  # One NAT per AZ for HA
}

# ECS Cluster
resource "aws_ecs_cluster" "trustauth" {
  name = "trustauth-prod-cluster"
  setting {
    name  = "containerInsights"
    value = "enabled"   # CloudWatch Container Insights
  }
}

# ALB
resource "aws_lb" "trustauth" {
  name               = "trustauth-prod-alb"
  internal           = false
  load_balancer_type = "application"
  subnets            = module.vpc.public_subnets
  security_groups    = [aws_security_group.alb.id]
}

# ACM Certificate
resource "aws_acm_certificate" "trustauth" {
  domain_name       = "*.trustauth.dev"
  validation_method = "DNS"
}
```

### Terraform Workflow in CI/CD
```bash
# On infrastructure-change PR:
terraform fmt     # format check
terraform validate # syntax validation
terraform plan    # show what will change → attached to PR for review

# On merge to main (infra changes):
terraform apply -auto-approve  # apply infrastructure changes

# On application-only PR (no .tf changes):
# Terraform plan shows "No changes" — skip infra apply, only app deploy
```

### State Management
```
Problem: Terraform state must be shared between all developers + CI
Solution: Remote state in S3 + state locking with DynamoDB

S3 bucket: trustauth-terraform-state
  Key: prod/terraform.tfstate  (encrypted at rest, versioned)

DynamoDB table: trustauth-terraform-locks
  → prevents concurrent terraform apply (only one at a time)
```

---

## 8. Flyway Migration in CI/CD

### The Challenge: Multi-Tenant Migration
```
Master DB: 1 Flyway migration path → always up-to-date in CI
Tenant DBs: One per tenant → each has its own Flyway history table
```

### CI Pipeline: Flyway Validate
```yaml
- name: Validate Flyway migrations (no schema drift)
  run: |
    mvn flyway:validate \
      -Dflyway.url=jdbc:postgresql://localhost:5432/trustauth_master \
      -Dflyway.user=trustauth \
      -Dflyway.password=test
```

### Production Flyway Strategy
```
New migration added (e.g., V9__add_geo_columns_to_login_history.sql):

1. CI validates: migration checksums match → pass
2. App deploys: on first connection to each tenant DB, HikariCP pool created
3. TenantMigrationService.migrateForTenant() called:
   Flyway.configure()
       .dataSource(tenantPool)
       .locations("classpath:db/migration/tenant")
       .baselineOnMigrate(true)
       .load()
       .migrate()
4. V9 applied to this tenant DB
5. Next request to another tenant → same process

Result: Each tenant's DB is migrated on first request after deploy
(or via a background migration job for large tenants)
```

### Migration Rules
```
✅ All migrations: forward-only (no rollback migrations — too risky)
✅ Naming: V{version}__{description}.sql (double underscore)
✅ Idempotent: Can re-run without errors (important for repair scenarios)
✅ Non-breaking additions: add nullable column → no downtime
❌ Never: rename a column (two-step: add new + copy + drop old)
❌ Never: modify existing column type that breaks existing data
❌ Never: modify or delete existing V{N}__.sql files (checksum validation breaks)
```

---

## 9. Feature Flags in Deployment

### Tenant Feature Flags (via DB)
```json
// tenant_data_sources.feature_flags (JSONB)
{
  "magiclink_enabled": true,
  "sso_enabled": false,
  "mfa_required": true,
  "max_devices_per_user": 10,
  "elasticsearch_audit_enabled": false,
  "impossible_travel_detection": true
}
```

### How Flags Enable Safe Deployment
```
Scenario: Deploy new "streaming export" feature

1. Ship code with feature flag: @ConditionalOnTenantFlag("streaming_export_enabled")
2. All tenants: streaming_export_enabled = false (feature invisible)
3. Enable for 1 internal tenant: streaming_export_enabled = true
4. Validate for 7 days
5. Enable for beta tenants gradually (10% → 50% → 100%)
6. Full rollout: set default to true, remove flag check from code
```

### Canary Deploy with ECS
```
ECS service: trustauth-prod
ECS task definition v10 (old) and v11 (new)

Canary approach using weighted target groups:
  Target Group A (v10): weight 90
  Target Group B (v11): weight 10
  → 10% of traffic hits new version

Monitor: CloudWatch dashboards + error rate
After 30 min: if error rate stable → shift to 50/50 → then 100% v11
```

---

## 10. Rollback Strategy

### Automatic Rollback (ECS Circuit Breaker)
```
If new tasks fail health check 3+ times → ECS automatically:
1. Stops new task deployment
2. Keeps old tasks running
3. Marks deployment as FAILED
4. GitHub Actions receives failure → sends Slack alert
```

### Manual Rollback (< 2 minutes)
```bash
# Method 1: Redeploy previous task definition revision
aws ecs update-service \
  --cluster trustauth-prod-cluster \
  --service trustauth-prod \
  --task-definition trustauth-platform:42  # previous revision number

# Method 2: Force deploy with previous image tag
docker pull $ECR_REGISTRY/trustauth:previous-sha
docker tag $ECR_REGISTRY/trustauth:previous-sha $ECR_REGISTRY/trustauth:latest
docker push $ECR_REGISTRY/trustauth:latest
# Then run ECS deploy pipeline with latest tag
```

### Database Rollback
```
Flyway does NOT support automatic rollback of schema changes.

Strategy for problematic migrations:
1. Write a new "V{N+1}__rollback_v{N}.sql" forward migration that undoes the change
2. Deploy that migration as a new forward migration
3. This is why: add nullable columns first, copy data, then enforce NOT NULL → each step is safe

For data rollback:
→ Aurora PITR: restore to before the problematic migration ran
→ Only for catastrophic cases (PITR creates a new cluster — requires connection string update)
```

---

## 11. Secrets in CI/CD — Never in Code

### What Goes Where
```
✅ In Git (public): application.yml property names, Terraform variable names
✅ In GitHub Secrets: AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY, SLACK_WEBHOOK_URL
✅ In AWS Secrets Manager: DB passwords, JWT keys, Redis tokens, API keys
✅ In AWS Parameter Store: Non-sensitive config (DB host, MSK endpoint, Redis host)
❌ NEVER in Git: passwords, keys, tokens, connection strings with credentials
❌ NEVER in Docker image: secrets (injected at runtime by ECS from Secrets Manager)
```

### GitHub Repository Secrets (CI/CD authentication)
```
AWS_ACCESS_KEY_ID    → IAM user for CI (ECR push + ECS deploy only)
AWS_SECRET_ACCESS_KEY → paired secret
SLACK_WEBHOOK_URL    → deployment notifications
SNYK_TOKEN          → optional security scanning
```

### IAM Permissions for CI User (Least Privilege)
```json
{
  "Effect": "Allow",
  "Action": [
    "ecr:GetAuthorizationToken",
    "ecr:BatchCheckLayerAvailability",
    "ecr:PutImage",
    "ecr:InitiateLayerUpload",
    "ecr:UploadLayerPart",
    "ecr:CompleteLayerUpload",
    "ecs:UpdateService",
    "ecs:DescribeServices",
    "ecs:RegisterTaskDefinition",
    "ecs:DescribeTaskDefinition",
    "iam:PassRole"
  ],
  "Resource": "arn:aws:ecs:us-east-1:ACCOUNT:service/trustauth-prod/*"
}
```

---

## 12. Interview Q&A — 12 Questions

**Q1: How do you ensure zero-downtime deployments?**
> ECS rolling deployment with `minimumHealthyPercent=100`. New tasks must pass health checks
> before old tasks are drained. ALB connection draining (30s) allows in-flight requests to
> complete. The ECS circuit breaker automatically rolls back if new tasks fail health checks.
> Result: no dropped requests during deployment.

**Q2: How does the CI pipeline prevent bad code from reaching production?**
> Four gates:
> 1. Unit + integration tests (real PostgreSQL, Redis, Kafka via GitHub Actions services)
> 2. Code coverage check (minimum 70% — jacoco:check fails the build if below)
> 3. Trivy security scan (fails on HIGH/CRITICAL CVEs in dependencies or container image)
> 4. TruffleHog secret detection (fails if leaked credentials found in commit history)
>
> All four must pass before Stage 3 (Docker build + ECR push) runs. Production deploy additionally requires a manual approval gate.

**Q3: How do you manage configuration differences between environments?**
> Spring Boot's profile-based configuration: `application-{profile}.yml` files.
> The `SPRING_PROFILES_ACTIVE` environment variable selects the profile.
> Sensitive values (passwords, keys) are never in any yml file — they come from AWS Secrets Manager,
> injected by ECS as environment variables at task startup.
>
> This means: config files are safe to commit to Git (no secrets). Secrets are managed entirely
> in AWS with IAM access control and automatic rotation.

**Q4: How would you implement a blue/green deployment instead of rolling?**
> Blue/green creates a completely new set of tasks (green) alongside the old set (blue):
> 1. Deploy green tasks (100% new version) — not receiving traffic yet
> 2. Validate green with smoke tests / canary traffic
> 3. Switch ALB: point target group to green tasks (atomic, 0 downtime)
> 4. Keep blue running for 15 minutes (instant rollback if needed)
> 5. Drain and stop blue tasks
>
> ECS supports blue/green deployments natively with CodeDeploy integration.
> Advantage over rolling: you can fully test the new version before any user sees it.

**Q5: How do you handle a database migration that affects production live data?**
> Three-phase approach to zero-downtime migrations:
>
> Phase 1: Expand (backward-compatible change)
>   - Add new column as nullable: `ALTER TABLE users ADD COLUMN phone VARCHAR(20)`
>   - Deploy new code that writes to both old and new columns
>
> Phase 2: Migrate data
>   - Background job fills new column for existing rows
>   - Verify data completeness
>
> Phase 3: Contract (cleanup)
>   - Make new column NOT NULL (if needed)
>   - Deploy code that only uses new column
>   - Drop old column in a separate migration

**Q6: What happens if Terraform apply fails mid-way?**
> Terraform state gets partially updated — some resources created, some not.
> The state file reflects what was created. A subsequent `terraform apply` will:
> - Skip already-created resources (idempotent)
> - Create the missing resources
>
> Critical: DynamoDB state lock must be released if the apply was interrupted without
> releasing the lock. `terraform force-unlock {LOCK_ID}` releases it.
>
> We use S3-backed Terraform state with versioning — if state gets corrupted, we can restore
> from a previous version.

**Q7: How do you handle different tenants needing different Docker images (e.g., different feature sets)?**
> We don't. One image, one version — multi-tenancy is handled by feature flags in the database
> per tenant, not by different deployments. All tenants run the same code; their features are
> enabled/disabled via `feature_flags` JSONB in the master DB.
>
> This simplifies operations enormously. If we had tenant-specific images, we'd need per-tenant
> CI pipelines, per-tenant ECR repositories, and per-tenant ECS services.

**Q8: How do you test Terraform infrastructure changes before applying?**
> 1. `terraform validate` — syntax and schema validation (runs in CI on every PR)
> 2. `terraform plan` — shows exactly what will be created/modified/destroyed
>    → Plan output is attached to the PR as a comment for team review
> 3. `terraform apply` only runs on merge to main + manual approval
>
> For risky changes (MSK config, Aurora version upgrade): apply to staging first (same Terraform
> with `environment=staging`), verify staging works, then apply to production.

**Q9: How do you know if a production deployment went wrong?**
> Multiple detection layers:
> 1. ECS health check failure → ECS circuit breaker triggers → auto-rollback → GitHub Actions notified → Slack alert
> 2. CloudWatch alarm: error rate > 1% for 5 minutes → SNS → PagerDuty page
> 3. CloudWatch alarm: P99 latency > 500ms → SNS → Slack alert
> 4. Kafka consumer lag spike → CloudWatch alarm → Slack alert
> 5. Active monitoring: Grafana dashboard shows auth success/fail rates in real-time

**Q10: How do you manage secrets rotation without downtime?**
> For DB passwords (90-day rotation):
> 1. AWS Lambda (managed by Secrets Manager rotation) updates the DB password
> 2. New secret value stored in Secrets Manager
> 3. ECS tasks are NOT automatically restarted — they still have the old password in memory
> 4. At next ECS task replacement (deploy or scale event), new tasks pick up new secret
> 5. Old tasks still work until replaced (DB accepts both old and new password for a 2-hour overlap window)
>
> For JWT private key (manual, rare):
> 1. Generate new key pair
> 2. Update Secrets Manager
> 3. Force ECS deploy (new tasks pick up new key)
> 4. Wait 15 minutes for old tokens to expire

**Q11: What is the purpose of `wait-for-service-stability: true` in the GitHub Actions deploy step?**
> Without this, GitHub Actions marks the deploy job as "success" immediately after calling the
> ECS API to update the service. The actual deployment (starting new tasks, health checks, draining
> old tasks) may take 3–5 minutes and could fail.
>
> With `wait-for-service-stability: true`, GitHub Actions polls ECS every 15 seconds until all
> tasks are healthy (deployment complete) or the deployment times out/fails. This means:
> - "Deploy succeeded" in GitHub Actions = all new tasks are running and healthy
> - Failed deployments are visible in the CI pipeline, not silently broken

**Q12: How would you implement canary deployments for TrustAuth?**
> ECS + ALB weighted routing:
> 1. Create two target groups: `trustauth-stable` (v1.0) and `trustauth-canary` (v2.0)
> 2. ECS service 1: runs old tasks, registers with `trustauth-stable`
> 3. ECS service 2: runs new tasks, registers with `trustauth-canary`
> 4. ALB listener rule: 90% traffic → stable, 10% → canary
> 5. Monitor: CloudWatch dashboards compare error rates between stable and canary
> 6. Promotion: shift to 50/50, then 100% canary
> 7. Rollback: shift weight back to 100% stable if canary shows elevated errors
>
> With AWS App Mesh or CodeDeploy, this can be fully automated with automatic rollback triggers.
