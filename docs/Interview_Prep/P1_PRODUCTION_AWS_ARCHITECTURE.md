# TrustAuth 2.0 — Production Environment & AWS Architecture
### Production Series | DOC P1 of 4

> This document describes how TrustAuth looks in a real AWS production environment —
> every service, every network boundary, every HA decision.

---

## Table of Contents
1. [Production vs Development — Key Differences](#1-prod-vs-dev)
2. [AWS Services Map — What Replaces What](#2-aws-services-map)
3. [Full AWS Architecture Diagram](#3-architecture-diagram)
4. [VPC & Network Design](#4-vpc-network)
5. [Compute — ECS Fargate](#5-compute-ecs)
6. [Database — Aurora PostgreSQL Serverless v2](#6-aurora-rds)
7. [Cache — ElastiCache Redis Cluster](#7-elasticache)
8. [Messaging — Amazon MSK (Managed Kafka)](#8-msk-kafka)
9. [Load Balancing & TLS — ALB + ACM](#9-load-balancing)
10. [Secrets Management — AWS Secrets Manager](#10-secrets-manager)
11. [Container Registry — Amazon ECR](#11-ecr)
12. [Storage & Backups — S3 + RDS Snapshots](#12-storage-backups)
13. [Multi-Tenant DB Strategy on AWS](#13-multitenant-aws)
14. [High Availability & Disaster Recovery](#14-ha-dr)
15. [Cost Estimation](#15-cost)
16. [Interview Q&A — 15 Questions](#16-interview-qa)

---

## 1. Production vs Development — Key Differences

| Concern | Local (docker-compose) | AWS Production |
|---------|----------------------|----------------|
| **App runtime** | `java -jar` on laptop | ECS Fargate containers (2 tasks min) |
| **Database** | PostgreSQL in Docker | Aurora PostgreSQL Serverless v2 (Multi-AZ) |
| **Cache** | Redis in Docker | ElastiCache Redis Cluster (2 shards, Multi-AZ) |
| **Kafka** | Single broker KRaft | MSK 3-broker cluster (3 AZs, SASL/IAM) |
| **TLS** | None | ALB terminates TLS; ACM-managed certificate |
| **Secrets** | application.yml plaintext | AWS Secrets Manager (rotation enabled) |
| **Logging** | Console + app.log file | CloudWatch Logs (structured JSON) |
| **Metrics** | Prometheus + Grafana containers | CloudWatch + Managed Grafana |
| **Scaling** | Fixed 1 instance | ECS auto-scaling (2–10 tasks) |
| **Backups** | None | RDS automated 7-day snapshots + S3 |
| **Email** | MailHog (local capture) | Amazon SES (production SMTP) |
| **Alerts** | None | CloudWatch Alarms → SNS → PagerDuty |

---

## 2. AWS Services Map — What Replaces What

```
Local Service          →    AWS Service
─────────────────────────────────────────────────────────────────────
Docker container       →    ECS Fargate task (serverless containers)
PostgreSQL (Docker)    →    Aurora PostgreSQL Serverless v2 (Multi-AZ)
Redis (Docker)         →    ElastiCache Redis 7 Cluster Mode
Kafka (KRaft Docker)   →    Amazon MSK 3.5.1 (SASL/IAM auth, TLS)
MailHog                →    Amazon SES (Simple Email Service)
Prometheus (container) →    CloudWatch Metrics + Managed Grafana
Manual HTTPS           →    ALB + ACM wildcard certificate
Local config files     →    AWS Secrets Manager + Parameter Store
Docker Hub             →    Amazon ECR (Elastic Container Registry)
Manual deployment      →    GitHub Actions CI/CD pipeline
Local file storage     →    Amazon S3 (audit exports, GeoIP database)
```

---

## 3. Full AWS Architecture Diagram

```
Internet
    │
    ▼
┌───────────────────────────────────────────────────────────────────┐
│  Route 53 (DNS)                                                   │
│  api.trustauth.dev → ALB DNS name                                 │
└───────────────────────────────┬───────────────────────────────────┘
                                │
    ┌───────────────────────────▼───────────────────────────────┐
    │  Application Load Balancer (ALB)                          │
    │  - Listener: HTTPS :443 → ACM certificate (*.trustauth.dev)│
    │  - Target Group: ECS Fargate tasks on port 8080           │
    │  - Health check: GET /actuator/health                     │
    │  - Idle timeout: 60s                                      │
    └───────────────────────────┬───────────────────────────────┘
                                │ (Private subnet routing)
    ┌───────────────────────────▼───────────────────────────────┐
    │  VPC: 10.0.0.0/16                                         │
    │  ┌──────────────────────────────────────────────────────┐  │
    │  │  Public Subnets (ALB lives here)                     │  │
    │  │  10.0.1.0/24 (us-east-1a)                           │  │
    │  │  10.0.2.0/24 (us-east-1b)                           │  │
    │  │  10.0.3.0/24 (us-east-1c)                           │  │
    │  └──────────────────────────────────────────────────────┘  │
    │                                                            │
    │  ┌──────────────────────────────────────────────────────┐  │
    │  │  Private Subnets (App + Data tier)                   │  │
    │  │  10.0.11.0/24 (us-east-1a)                          │  │
    │  │  10.0.12.0/24 (us-east-1b)                          │  │
    │  │  10.0.13.0/24 (us-east-1c)                          │  │
    │  │                                                      │  │
    │  │  ┌─────────────────────────────────────────────────┐ │  │
    │  │  │  ECS Cluster: trustauth-prod                    │ │  │
    │  │  │                                                 │ │  │
    │  │  │  Task 1 (us-east-1a):  TrustAuth 2.0 (2 vCPU)  │ │  │
    │  │  │  Task 2 (us-east-1b):  TrustAuth 2.0 (2 vCPU)  │ │  │
    │  │  │  Task 3 (us-east-1c):  TrustAuth 2.0 (2 vCPU)  │ │  │
    │  │  │  [Auto-scales 2–10 tasks based on CPU]          │ │  │
    │  │  │                                                 │ │  │
    │  │  │  Each task: 2 vCPU, 4 GB RAM, ephemeral storage │ │  │
    │  │  └─────────────────────────────────────────────────┘ │  │
    │  │                                                      │  │
    │  │  ┌────────────────┐ ┌────────────────┐ ┌──────────┐  │  │
    │  │  │ Aurora         │ │ ElastiCache    │ │ MSK      │  │  │
    │  │  │ PostgreSQL     │ │ Redis Cluster  │ │ (Kafka)  │  │  │
    │  │  │ Serverless v2  │ │ 2 shards       │ │ 3 brokers│  │  │
    │  │  │ Multi-AZ       │ │ Multi-AZ       │ │ 3 AZs    │  │  │
    │  │  │ 0.5–16 ACUs    │ │ cache.t4g.micro│ │kafka.t3  │  │  │
    │  │  └────────────────┘ └────────────────┘ └──────────┘  │  │
    │  └──────────────────────────────────────────────────────┘  │
    └────────────────────────────────────────────────────────────┘

Other AWS Services (outside VPC):
┌──────────────┐  ┌───────────────┐  ┌──────────────┐  ┌────────┐
│ ECR          │  │ Secrets Mgr   │  │ CloudWatch   │  │ S3     │
│ (container   │  │ (DB passwords,│  │ (logs,       │  │ (GeoIP │
│  images)     │  │  JWT keys,    │  │  metrics,    │  │  DB,   │
│              │  │  SMTP creds)  │  │  alarms)     │  │ exports│
└──────────────┘  └───────────────┘  └──────────────┘  └────────┘

┌──────────────┐  ┌───────────────┐
│ SES          │  │ Route 53      │
│ (email for   │  │ (DNS for all  │
│ MagicLink)   │  │  tenants)     │
└──────────────┘  └───────────────┘
```

---

## 4. VPC & Network Design

### Subnet Strategy
```
VPC CIDR: 10.0.0.0/16

Public Subnets (internet-accessible, ALB lives here):
  10.0.1.0/24  us-east-1a  ← ALB node
  10.0.2.0/24  us-east-1b  ← ALB node
  10.0.3.0/24  us-east-1c  ← ALB node

Private Subnets (no direct internet access):
  10.0.11.0/24 us-east-1a  ← ECS tasks + Aurora + ElastiCache + MSK
  10.0.12.0/24 us-east-1b  ← ECS tasks + Aurora + ElastiCache + MSK
  10.0.13.0/24 us-east-1c  ← ECS tasks + Aurora + ElastiCache + MSK

NAT Gateway (1 per AZ for HA):
  - Private subnets route 0.0.0.0/0 → NAT Gateway → Internet Gateway
  - ECS tasks need internet for ECR pull (or use VPC endpoint)
```

### Security Groups
```
sg-alb (ALB Security Group):
  Ingress:  0.0.0.0/0 → :443 (HTTPS from internet)
  Egress:   → sg-ecs :8080

sg-ecs (ECS Task Security Group):
  Ingress:  sg-alb → :8080
  Egress:   → sg-aurora :5432
             → sg-redis  :6379
             → sg-msk    :9096 (SASL/TLS)
             → 0.0.0.0/0 → :443 (AWS APIs: Secrets Manager, SES, S3)

sg-aurora (Aurora Security Group):
  Ingress:  sg-ecs → :5432

sg-redis (ElastiCache Security Group):
  Ingress:  sg-ecs → :6379

sg-msk (MSK Security Group):
  Ingress:  sg-ecs → :9096 (SASL/IAM + TLS)
```

### Why Private Subnets for Everything?
> "Database, cache, and Kafka have no business being on the public internet. Every data breach
> involving a public-facing database is a network configuration mistake. Private subnets with
> security groups ensure that only ECS tasks can reach data stores — no direct external access
> regardless of misconfigured credentials."

---

## 5. Compute — ECS Fargate

### Why ECS Fargate (Not EC2, Not EKS)

| Option | Pro | Con | Our Choice |
|--------|-----|-----|-----------|
| EC2 directly | Full control | You patch OS, manage scaling | ❌ |
| ECS EC2 | Container orchestration | Still manage EC2 instances | ❌ |
| **ECS Fargate** | **Serverless containers** | **Slightly higher cost per task** | **✅** |
| EKS | Kubernetes power | 3x operational overhead, overkill | ❌ at this scale |

ECS Fargate: AWS manages the underlying compute. We define the task (container image + CPU/RAM),
ECS runs it. No SSH, no patching, no capacity planning.

### Task Definition
```json
{
  "family": "trustauth-platform",
  "cpu": "2048",
  "memory": "4096",
  "networkMode": "awsvpc",
  "requiresCompatibilities": ["FARGATE"],
  "executionRoleArn": "arn:aws:iam::ACCOUNT:role/ecsTaskExecutionRole",
  "taskRoleArn": "arn:aws:iam::ACCOUNT:role/trustauth-task-role",
  "containerDefinitions": [{
    "name": "trustauth",
    "image": "ACCOUNT.dkr.ecr.us-east-1.amazonaws.com/trustauth:latest",
    "portMappings": [{"containerPort": 8080}],
    "environment": [
      {"name": "SPRING_PROFILES_ACTIVE", "value": "prod"},
      {"name": "AWS_REGION", "value": "us-east-1"}
    ],
    "secrets": [
      {"name": "DB_PASSWORD",  "valueFrom": "arn:aws:secretsmanager:...trustauth/db-password"},
      {"name": "JWT_PRIVATE_KEY", "valueFrom": "arn:aws:secretsmanager:...trustauth/jwt-private-key"},
      {"name": "REDIS_AUTH_TOKEN", "valueFrom": "arn:aws:secretsmanager:...trustauth/redis-token"}
    ],
    "logConfiguration": {
      "logDriver": "awslogs",
      "options": {
        "awslogs-group": "/ecs/trustauth",
        "awslogs-region": "us-east-1",
        "awslogs-stream-prefix": "ecs"
      }
    },
    "healthCheck": {
      "command": ["CMD-SHELL", "wget -q -O- http://localhost:8080/actuator/health || exit 1"],
      "interval": 30,
      "timeout": 5,
      "retries": 3,
      "startPeriod": 60
    }
  }]
}
```

### Auto-Scaling Policy
```
Service: trustauth-prod
  Desired: 2 tasks
  Min: 2 tasks (always HA — at least 1 per AZ)
  Max: 10 tasks

Scale Out: CPU > 70% for 2 consecutive 60-second periods → add 2 tasks
Scale In:  CPU < 30% for 10 consecutive 60-second periods → remove 1 task
Cooldown:  Scale out: 60s / Scale in: 300s
```

### Rolling Deployment
```
Deployment Circuit Breaker: enabled
Minimum healthy percent: 100% (new tasks start before old ones drain)
Maximum percent: 200% (can run 2x the desired count during deployment)
Deregistration delay: 30s (ALB drains connections before stopping old task)
```

---

## 6. Database — Aurora PostgreSQL Serverless v2

### What Is Aurora Serverless v2?
Aurora Serverless v2 automatically scales database capacity (in ACUs — Aurora Capacity Units)
based on actual load. No instance size to choose — it scales from 0.5 ACU (idle) to 16 ACU (peak).

### Our Terraform Configuration
```hcl
resource "aws_rds_cluster" "trustauth_aurora" {
  cluster_identifier      = "trustauth-aurora-cluster-prod"
  engine                  = "aurora-postgresql"
  engine_version          = "15.3"
  database_name           = "trustauth_master"
  master_username         = var.db_master_username
  master_password         = var.db_master_password
  backup_retention_period = 7                    # 7-day PITR
  preferred_backup_window = "02:00-03:00"        # Backup at 2am UTC

  serverlessv2_scaling_configuration {
    max_capacity = 16.0   # 16 ACU max (~32 vCPU equivalent)
    min_capacity = 0.5    # 0.5 ACU min (saves cost at idle)
  }
}
```

### Master DB vs Tenant DBs on AWS
```
Master DB: Aurora Serverless v2 cluster (shared)
   └── Contains: tenant_data_sources table
                 (connection strings for each tenant's DB)

Tenant DBs: Two options based on tenant size:

   Small/Medium Tenants: Separate PostgreSQL schema in a shared Aurora cluster
   │  └── Aurora cluster: trustauth-tenants-shared
   │      ├── DB: tenant_acme_corp
   │      ├── DB: tenant_globex
   │      └── DB: tenant_initech

   Enterprise Tenants: Dedicated Aurora instance
      └── Aurora instance: trustauth-tenant-enterprise-co
          └── DB: trustauth (single tenant, dedicated resources)
```

### Connection String Management
```
ECS Task → Secrets Manager GET → DB credentials
         → master DB → tenant_data_sources table → tenant DB URL
         → tenant DB URL is also stored in Secrets Manager
           (encrypted at rest, rotated every 90 days)
```

### RDS IAM Authentication (Designed)
Instead of passwords, ECS tasks use IAM role to authenticate:
```
ECS Task (with IAM role) → RDS generate-db-auth-token → short-lived token → connect to Aurora
```
- No password to rotate
- Token expires in 15 minutes
- Audited in CloudTrail

---

## 7. Cache — ElastiCache Redis Cluster

### Our Terraform Configuration
```hcl
resource "aws_elasticache_replication_group" "trustauth_redis" {
  replication_group_id       = "trustauth-redis-prod"
  node_type                  = "cache.t4g.micro"    # 0.5 GB RAM
  num_node_groups            = 2                    # 2 shards
  replicas_per_node_group    = 1                    # 1 replica per shard (Multi-AZ)
  automatic_failover_enabled = true                 # Auto-promote replica on primary fail
  multi_az_enabled           = true
  at_rest_encryption_enabled = true                 # AES-256 at rest
  transit_encryption_enabled = true                 # TLS in transit
}
```

### Cluster Structure
```
Shard 0:  Primary (us-east-1a)  ←→  Replica (us-east-1b)
Shard 1:  Primary (us-east-1b)  ←→  Replica (us-east-1c)

Total: 4 nodes, 2 primaries, 2 replicas
Failover: < 60 seconds (ElastiCache automatic)
```

### Data Distribution Across Shards
Redis Cluster uses consistent hashing. Key → hash slot → shard:
```
{acme-corp}:fido2:challenge:*    → Shard 0 (hashed on {acme-corp})
{acme-corp}:rate:auth:*          → Shard 0 (same tenant, same shard)
{globex}:fido2:challenge:*       → Shard 1 (different tenant)
jwt:block:*                      → distributed across shards
```

**Why curly braces in key names matter:** Redis Cluster uses the `{tag}` inside curly braces
for hash slot calculation. All keys with `{acme-corp}` go to the same shard — ensuring that
multi-key operations (MGET, pipelines) work correctly for per-tenant data.

---

## 8. Messaging — Amazon MSK (Managed Kafka)

### Our Terraform Configuration
```hcl
resource "aws_msk_cluster" "trustauth_kafka" {
  cluster_name           = "trustauth-kafka-prod"
  kafka_version          = "3.5.1"
  number_of_broker_nodes = 3                    # 1 per AZ

  broker_node_group_info {
    instance_type = "kafka.t3.small"            # 2 vCPU, 2 GB RAM per broker
    client_subnets = [
      "subnet-us-east-1a",
      "subnet-us-east-1b",
      "subnet-us-east-1c"
    ]
    storage_info {
      ebs_storage_info { volume_size = 50 }     # 50 GB EBS per broker
    }
  }

  client_authentication {
    sasl { iam = true }                         # IAM authentication (no passwords)
  }

  encryption_info {
    encryption_in_transit {
      client_broker = "TLS"                     # Encrypted client→broker
      in_cluster    = true                      # Encrypted broker→broker
    }
  }
}
```

### MSK vs Self-Managed Kafka

| Feature | Self-Managed (docker) | MSK |
|---------|----------------------|-----|
| Broker management | You manage ZooKeeper/KRaft | AWS manages |
| Multi-AZ replication | Manual setup | Built-in (1 broker per AZ) |
| Authentication | Custom setup | IAM (no password to manage) |
| TLS | Manual cert management | Managed by AWS |
| Monitoring | Custom | CloudWatch + MSK dashboard |
| Storage scaling | Manual | Automatic |
| Upgrade | Manual | Managed upgrade (2-hour window) |

### Topic Configuration on MSK
```
auth.events:         3 partitions, RF=3 (1 copy per broker)
tenant.lifecycle:    1 partition,  RF=3
credential.events:   2 partitions, RF=3
security.alerts:     2 partitions, RF=3
auth.events.DLT:     1 partition,  RF=3
security.alerts.DLT: 1 partition,  RF=3
```

RF=3 (Replication Factor 3): Every message is stored on all 3 brokers. One broker can fail
without any message loss.

---

## 9. Load Balancing & TLS — ALB + ACM

### ALB Configuration
```
ALB: trustauth-prod-alb
  Type: Application (HTTP/HTTPS)
  Scheme: internet-facing
  Subnets: public subnets (all 3 AZs)

Listeners:
  HTTP :80 → Redirect to HTTPS :443 (301)
  HTTPS :443 → Forward to Target Group

Target Group: trustauth-prod-tg
  Protocol: HTTP (ALB terminates TLS)
  Port: 8080
  Health check: GET /actuator/health → 200 OK
  Deregistration delay: 30s (graceful drain)
  Stickiness: disabled (JWT is stateless)
```

### ACM Certificate
```
Certificate: *.trustauth.dev (wildcard)
Validation: DNS (Route 53 CNAME record)
Auto-renewal: ACM renews 60 days before expiry
Attached to: ALB HTTPS listener
```

### Why No Stickiness?
TrustAuth is completely stateless — JWT validation only needs the public key (embedded in
the app). Any ECS task can handle any request. Load balancer round-robins across all healthy
tasks. No session affinity needed.

---

## 10. Secrets Management — AWS Secrets Manager

### What We Store in Secrets Manager

| Secret Name | Content | Rotation |
|------------|---------|----------|
| `trustauth/prod/db-master-password` | Aurora master password | 90 days (Lambda rotation) |
| `trustauth/prod/db-tenant-passwords` | JSON map of tenant → password | 90 days |
| `trustauth/prod/jwt-private-key` | RSA-4096 private key (PEM) | Manual (rare) |
| `trustauth/prod/jwt-public-key` | RSA-4096 public key (PEM) | Manual (rare) |
| `trustauth/prod/redis-auth-token` | ElastiCache AUTH token | 90 days |
| `trustauth/prod/ses-smtp-credentials` | SES SMTP username + password | Manual |
| `trustauth/prod/totp-encryption-key` | AES-256 key for TOTP secrets | Manual (rare) |
| `trustauth/prod/maxmind-license-key` | GeoLite2 download key | Yearly |

### How ECS Tasks Read Secrets
```
ECS Task Definition → "secrets" array:
[
  {
    "name": "SPRING_DATASOURCE_PASSWORD",
    "valueFrom": "arn:aws:secretsmanager:us-east-1:ACCOUNT:secret:trustauth/prod/db-master-password"
  },
  {
    "name": "JWT_PRIVATE_KEY",
    "valueFrom": "arn:aws:secretsmanager:us-east-1:ACCOUNT:secret:trustauth/prod/jwt-private-key"
  }
]
```
Secrets are injected as environment variables at task startup. The ECS agent (running as
`ecsTaskExecutionRole`) calls Secrets Manager API at container start time.

### IAM Role for ECS Tasks
```json
{
  "Effect": "Allow",
  "Action": ["secretsmanager:GetSecretValue"],
  "Resource": "arn:aws:secretsmanager:us-east-1:ACCOUNT:secret:trustauth/prod/*"
}
```

---

## 11. Container Registry — Amazon ECR

### Image Lifecycle
```
Developer push → GitHub Actions build → mvn package → docker build →
docker push to ECR → ECS rolling deploy pulls latest tag
```

### ECR Repository
```
Repository: ACCOUNT.dkr.ecr.us-east-1.amazonaws.com/trustauth
Mutable tags: yes (latest tag updated on every deploy)
Immutable tags: yes (SHA-based tags are never overwritten)
Scan on push: enabled (ECR Trivy scan for CVEs)
Image tag: SHA of the git commit (e.g., sha256-a1b2c3d4)

Lifecycle policy: Keep last 10 images, delete untagged images > 7 days
```

### Multi-Stage Dockerfile (Production)
```dockerfile
# Stage 1: Build
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn clean package -DskipTests

# Stage 2: Runtime (minimal image)
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Non-root user (security best practice)
RUN addgroup -S trustauth && adduser -S trustauth -G trustauth
USER trustauth

COPY --from=build /workspace/target/trustauth-platform-*.jar app.jar

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q -O- http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
```

**Key JVM flags:**
- `-XX:+UseContainerSupport`: JVM respects container memory limits (not host RAM)
- `-XX:MaxRAMPercentage=75.0`: Use up to 75% of container RAM (4GB task → 3GB heap)
- `-Djava.security.egd=file:/dev/./urandom`: Faster SecureRandom on Linux containers

---

## 12. Storage & Backups

### S3 Buckets
```
trustauth-prod-geodb/
  └── GeoLite2-City.mmdb    (updated monthly via Lambda cron)

trustauth-prod-audit-exports/
  └── {tenantId}/{date}/export-{uuid}.csv.gz  (streaming export results)
  └── Lifecycle: Glacier after 30 days, delete after 1 year

trustauth-prod-db-backups/
  └── {date}/                (supplemental manual snapshots)
  └── Lifecycle: delete after 90 days
```

### RDS Automated Backups
```
Aurora automated backups:
  Retention: 7 days (PITR — restore to any second in 7 days)
  Backup window: 02:00–03:00 UTC (lowest traffic)

Point-in-Time Recovery (PITR):
  RPO: up to 5 seconds (Aurora applies transaction logs continuously)
  RTO: 10–30 minutes (restore to new cluster, update connection strings)
```

---

## 13. Multi-Tenant DB Strategy on AWS

### Tier 1: Shared Aurora Cluster (Small/Medium Tenants)
```
Aurora Cluster: trustauth-shared-tenants
  ├── Database: tenant_alpha_corp
  ├── Database: tenant_beta_inc
  └── Database: tenant_gamma_llc

Connection from HikariCP:
  host: trustauth-shared-tenants.cluster-xyz.us-east-1.rds.amazonaws.com
  database: tenant_alpha_corp  (per tenant)
  credentials: from Secrets Manager per tenant
```

### Tier 2: Dedicated Aurora Instance (Enterprise Tenants)
```
Aurora Cluster: trustauth-enterprise-co-dedicated
  └── Database: trustauth  (single tenant)

Connection from HikariCP:
  host: trustauth-enterprise-co.cluster-xyz.us-east-1.rds.amazonaws.com
  database: trustauth
  credentials: dedicated Secrets Manager secret
```

### Tenant Onboarding Automation
```
Admin API: POST /api/v1/admin/tenants
           {tenantId, tier: "shared"|"enterprise", region: "us-east-1"}
                  ↓
          TenantProvisioningService
                  ↓ (if enterprise tier)
          Call AWS SDK → Create RDS cluster (or database in shared cluster)
                  ↓
          Store connection config in master DB
                  ↓
          Store credentials in Secrets Manager
                  ↓
          Publish TENANT_PROVISIONED event → Kafka → Audit
```

---

## 14. High Availability & Disaster Recovery

### Recovery Metrics
| Metric | Target | How Achieved |
|--------|--------|-------------|
| **RTO** (Recovery Time Objective) | < 5 minutes | ECS restarts failed tasks in < 60s; Aurora failover < 30s; ElastiCache failover < 60s |
| **RPO** (Recovery Point Objective) | < 5 seconds | Aurora PITR; ElastiCache sync replication |
| **Availability Target** | 99.9% (8.7h downtime/year) | Multi-AZ everything, auto-scaling, health checks |

### Failure Scenarios & Recovery

| Failure | Detection | Recovery | Downtime |
|---------|-----------|----------|----------|
| ECS task crash | ALB health check fails → task deregistered | ECS starts replacement task | < 60s |
| AZ outage | ALB routes to other AZs | ECS places new tasks in healthy AZs | 0 (Multi-AZ) |
| Aurora primary fail | Multi-AZ automatic failover | Replica promoted, DNS updated | < 30s |
| ElastiCache primary fail | Automatic failover | Replica promoted | < 60s |
| MSK broker fail | Kafka replication | Other 2 brokers serve traffic | 0 (RF=3) |
| Secrets Manager unavailable | ECS task startup fails | Task retries (new task start attempt) | Per-task delay |

### Circuit Breakers (Resilience4J)
```
Redis Circuit Breaker:
  Failure threshold: 5 failures in 10 seconds
  Open duration: 30 seconds
  Fallback: in-memory Caffeine (degraded rate limiting)

Database Circuit Breaker:
  Failure threshold: 3 failures in 5 seconds
  Open duration: 60 seconds
  Fallback: return 503 (auth cannot proceed without DB)

Kafka Circuit Breaker (OutboxProcessor):
  Failure threshold: All retries exhausted
  Fallback: Event stays PENDING in DB, retried on next 5s cycle
```

---

## 15. Cost Estimation (Monthly, Production Scale)

| Service | Config | Est. Monthly Cost |
|---------|--------|------------------|
| ECS Fargate | 2 tasks × 2vCPU × 4GB, 24/7 | ~$120 |
| Aurora Serverless v2 | avg 2 ACUs, 20 GB storage | ~$80 |
| ElastiCache | 2 × cache.t4g.micro | ~$50 |
| MSK | 3 × kafka.t3.small + 3×50GB EBS | ~$200 |
| ALB | 1 ALB + LCU usage | ~$25 |
| ECR | 10 images × ~200MB | ~$5 |
| Secrets Manager | 10 secrets | ~$5 |
| CloudWatch | Logs + metrics + alarms | ~$30 |
| S3 | GeoIP + exports | ~$5 |
| Route 53 | 1 hosted zone | ~$1 |
| SES | First 62K emails/month free | ~$0 |
| NAT Gateway | 3 AZs | ~$100 |
| **Total** | | **~$621/month** |

> **Note:** MSK and NAT Gateway dominate the cost. For dev/staging, MSK can be replaced with
> a single-broker Kafka on EC2 (t3.medium, ~$30/month). For small tenants, Confluent Cloud
> Serverless Kafka may be cheaper than MSK.

---

## 16. Interview Q&A — 15 Questions

**Q1: Why ECS Fargate instead of EKS (Kubernetes)?**
> At TrustAuth's current scale (2–10 service instances), EKS adds operational overhead without
> benefit. EKS requires managing the control plane (even with managed), configuring pod networking
> (VPC CNI), writing deployment/service/ingress YAML, managing node groups, and operating cluster
> upgrades. ECS Fargate gives us: container orchestration, auto-scaling, rolling deploys, health
> checks, service discovery — all without the Kubernetes learning curve overhead.
>
> If TrustAuth grew to 50+ services with complex inter-service routing, EKS with Istio would make
> sense. At one service, it's premature.

**Q2: What happens during a deploy — does traffic drop?**
> Zero downtime rolling deploy. ECS Fargate with `minimumHealthyPercent=100` ensures:
> 1. New task starts, passes health check (GET /actuator/health 200)
> 2. New task registers with ALB target group
> 3. ALB begins routing traffic to new task
> 4. Old task deregisters (ALB stops routing new connections, existing connections drain 30s)
> 5. Old task stops
>
> The 30-second deregistration delay allows in-flight requests to complete gracefully.

**Q3: How does the JWT public key reach all ECS tasks?**
> The RSA public key is stored in Secrets Manager. At task startup, ECS injects it as the
> `JWT_PUBLIC_KEY` environment variable. Spring reads it via `@Value("${jwt.public-key}")`.
> All tasks have the same public key at startup — no coordination needed.
>
> Key rotation: update Secrets Manager secret → force new ECS task deployment → new tasks
> pick up new key. Old tokens signed with old key are still valid (they haven't expired).
> Old tasks continue running with old key until deployment completes.

**Q4: How does MSK IAM authentication work?**
> MSK with IAM auth means Kafka clients use AWS IAM credentials to authenticate — no password.
> The ECS task's IAM role has permission to connect to MSK (`kafka-cluster:Connect`).
> The Kafka client uses AWS SigV4 signing (similar to how all AWS SDK calls work) on the
> SASL OAUTHBEARER mechanism. AWS MSK validates the IAM signature on each connection.
>
> Benefit: no Kafka credentials to rotate, all access is audited in CloudTrail.

**Q5: How would you handle database connection pooling at scale with many tenants?**
> The main challenge is that HikariCP creates one pool per tenant. 100 tenants × 10 max
> connections = 1000 DB connections. Aurora's max_connections limit must be set high enough.
>
> Solutions:
> 1. **PgBouncer in transaction mode:** ECS tasks connect to PgBouncer → PgBouncer multiplexes
>    to fewer actual DB connections (1000 application connections → 50 DB connections)
> 2. **Aurora Serverless connection pooling:** Aurora Data API is connection-pool-less (HTTP-based)
>    but has higher latency per query
> 3. **RDS Proxy:** AWS managed connection pooler for RDS/Aurora — auto-scales, IAM auth,
>    roughly same benefit as PgBouncer

**Q6: What is PITR and when would you use it?**
> PITR (Point-in-Time Recovery) — restore a database to any point within the backup retention
> window (7 days for our Aurora cluster). Aurora applies transaction logs continuously, so RPO
> can be as low as 5 seconds.
>
> When to use it: accidental data deletion (`DELETE FROM users` without WHERE clause), schema
> corruption, or a bug that wrote bad data. You restore to 1 second before the incident occurred.
>
> The restore process creates a NEW cluster — you can verify data integrity before cutting over.
> Zero risk to the running production cluster.

**Q7: Why Aurora Serverless v2 instead of a fixed-size RDS instance?**
> Fixed RDS instance (e.g., db.t3.medium): you choose the size upfront, pay for it 24/7 regardless
> of load. During off-peak (2am), you're paying for 2 vCPU you're not using.
>
> Aurora Serverless v2: scales from 0.5 ACU (idle) to 16 ACU (peak) in seconds. Pay for what
> you use. For TrustAuth with variable tenant load (enterprise tenant has 10k logins/day, small
> tenant has 100), serverless is more cost-efficient and automatically handles traffic spikes.

**Q8: How do you rotate the JWT RSA private key?**
> 1. Generate a new RSA-4096 key pair
> 2. Update Secrets Manager: new private key in `trustauth/prod/jwt-private-key`
> 3. Keep OLD public key accessible alongside new public key (for tokens signed before rotation)
> 4. Deploy new ECS tasks (pick up new private key)
> 5. Wait for all old tokens to expire (15 minutes max)
> 6. Remove old public key from rotation
>
> During the 15-minute window: new tokens signed with new key, old tokens (still valid) signed with old key. JWT filter tries new key, falls back to old key if verification fails.

**Q9: How does CloudWatch structured logging work?**
> Spring Boot logs in JSON format (logback-spring.xml with JsonEncoder). Each log line:
> ```json
> {"timestamp":"2024-01-01T12:00:00Z", "level":"INFO", "correlationId":"abc-123",
>  "tenantId":"acme-corp", "userId":"uuid", "message":"Risk evaluation complete",
>  "score":45, "level":"MEDIUM"}
> ```
> ECS sends logs to CloudWatch Logs via the `awslogs` log driver.
> CloudWatch Logs Insights queries structured JSON: `filter tenantId="acme-corp" | stats count() by eventType`.

**Q10: What's your disaster recovery plan if the entire us-east-1 region goes down?**
> Cross-region DR strategy (designed):
> 1. Aurora Global Database: automatic replication to us-west-2 with < 1s lag. Failover promotes
>    the us-west-2 cluster to primary (15-30 minute RTO for global DB failover)
> 2. MSK MirrorMaker2: continuously replicates Kafka topics to us-west-2 MSK cluster
> 3. ElastiCache: no built-in cross-region replication — rebuild from warm-up on failover
> 4. ECS: deploy identical infrastructure in us-west-2 via same Terraform + same ECR image
> 5. Route 53 health check: if us-east-1 ALB fails → Route 53 routes to us-west-2 ALB
>
> RPO: ~1-5 minutes (Aurora lag + Kafka MirrorMaker lag)
> RTO: ~30-60 minutes (semi-manual failover)
