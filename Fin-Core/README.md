# FinCore

### Production-style sandbox banking platform

<p>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk&logoColor=white">
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?style=flat-square&logo=springboot&logoColor=white">
  <img alt="React 19" src="https://img.shields.io/badge/React-19-61DAFB?style=flat-square&logo=react&logoColor=black">
  <img alt="PostgreSQL 16" src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white">
  <img alt="Docker Compose" src="https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white">
  <img alt="MIT License" src="https://img.shields.io/badge/License-MIT-yellow?style=flat-square">
</p>

FinCore is a full-stack sandbox banking and financial transaction management platform. It combines a Spring Boot API, React SPA, PostgreSQL database, double-entry accounting, sandbox payment processing, risk monitoring, reconciliation, notifications, and audit logging in one deployable project.

> **Sandbox only.** Every account, customer, balance, payment, statement, and gateway response is synthetic. FinCore is not connected to real banking, card, KYC, AML, SWIFT, or payment networks. Do not use it with real customer data, credentials, funds, or production financial information.

## Contents

- [Architecture](#architecture)
- [Transaction lifecycle](#transaction-lifecycle)
- [Features](#features)
- [Technology stack](#technology-stack)
- [Project structure](#project-structure)
- [Requirements](#requirements)
- [Installation](#installation)
- [Environment configuration](#environment-configuration)
- [Demo accounts](#demo-accounts)
- [Testing](#testing)
- [Operations](#operations)
- [API documentation](#api-documentation)
- [Security](#security)
- [License](#license)

## Architecture

FinCore is a modular monolith. The API is the only component that owns authorization and financial business rules. PostgreSQL is the source of truth for accounts, balances, ledger entries, payments, risk cases, reconciliation, notifications, and audit history. Kafka and Redis are optional infrastructure; the default Compose stack runs PostgreSQL, the backend, and the frontend.

```mermaid
flowchart LR
    User["Browser user"]
    SPA["React 19 SPA<br/>TypeScript + Vite"]
    Nginx["nginx<br/>static assets + security headers"]
    API["Spring Boot 4.2 API<br/>REST / JWT / RBAC"]
    DB[("PostgreSQL 16<br/>Flyway + Hibernate")]
    Kafka[("Kafka<br/>optional notifications")]
    Redis[("Redis<br/>optional infrastructure")]
    Payment["Sandbox payment gateway"]
    Email["Sandbox email gateway"]
    Actuator["Actuator<br/>health / metrics"]

    User --> SPA
    SPA --> Nginx
    Nginx -->|"JSON over HTTP(S)"| API
    API -->|"transactions and queries"| DB
    API -.->|"KAFKA_ENABLED=true"| Kafka
    API -.->|"REDIS_ENABLED=true"| Redis
    API --> Payment
    API --> Email
    API --> Actuator
```

### Container and deployment topology

```mermaid
flowchart TB
    subgraph Host["Docker Compose host"]
        Frontend["frontend<br/>nginx :80 → host :5173"]
        Backend["backend<br/>Spring Boot :8080"]
        Postgres[("postgres<br/>PostgreSQL 16")]
        Kafka[("kafka<br/>optional profile")]
        Redis[("redis<br/>optional profile")]
    end

    Browser["Browser"] --> Frontend
    Frontend -->|"VITE_API_URL"| Backend
    Backend --> Postgres
    Backend -.-> Kafka
    Backend -.-> Redis
```

## Transaction lifecycle

Every money movement operation runs inside a single Spring `@Transactional` boundary. Account rows are locked before mutation, ledger debits and credits are verified, and side effects are written before commit. A validation failure rolls back the complete operation.

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant API as Spring Boot API
    participant Auth as JWT / RBAC
    participant DB as PostgreSQL
    participant Risk as Risk + Notification
    participant Gateway as Sandbox Gateway

    Client->>API: POST /api/transactions or /api/payments
    API->>Auth: Validate token, role, ownership, KYC, limits
    Auth-->>API: Authorized principal
    API->>DB: Check idempotency key
    alt Same request already processed
        DB-->>API: Return existing result
        API-->>Client: Idempotent response
    else New request
        API->>DB: Lock account rows
        API->>DB: Save transaction, reference, and balanced ledger entries
        API->>DB: Update balances and status
        API->>Risk: Write audit, risk case, and notification
        opt Payment
            API->>Gateway: Process sandbox payment
            Gateway-->>API: Success or decline
        end
        API->>DB: Commit
        API-->>Client: Transaction / payment response
    end
```

## Features

### Identity and access

- JWT bearer authentication with BCrypt password hashing and stateless sessions.
- Roles: `SUPER_ADMIN`, `BANK_ADMIN`, `BRANCH_MANAGER`, `FINANCIAL_OFFICER`, `CUSTOMER`, `AUDITOR`.
- Persisted failed-login counter, account lockout threshold, generic authentication errors, and admin unlock.
- Customer-scoped profile, account, transaction, payment, and notification access.
- Staff and auditor read access with method-level authorization for sensitive operations.

### Banking and ledger

- Customer onboarding, KYC verification, account creation, account status changes, and account closure.
- Deposits, withdrawals, transfers, payments, fees, running balances, and account statements.
- Double-entry ledger with debit/credit verification and trial-balance reporting.
- Pessimistic account locking for concurrent balance changes.
- Transaction reference generation and collision-safe idempotency.
- Audited reversals with linked original transactions and deterministic behavior.
- Customer transaction reads restricted to owned accounts; payment reads restricted to the initiating customer.

### Payments and controls

- Sandbox payment gateway with deterministic decline simulation and automatic reversal.
- Payment idempotency scoped to the initiating customer and request payload.
- Daily and monthly transaction limits.
- Customer KYC and account ownership checks before money movement.
- In-memory, per-process rate limiting by principal and route group.

### Risk, reconciliation, and audit

- Rule-based risk scoring with automatic investigation-case creation.
- Fraud-monitoring screens and case review workflow.
- Reconciliation runs, unmatched-entry detection, manual adjustments, and summary reporting.
- Append-oriented audit records with actor, action, entity, outcome, IP address, user agent, and details.
- In-app notifications, optional Kafka events, and sandbox email logging.

### Frontend experience

- React 19 + TypeScript + Vite dashboard.
- Responsive layouts, accessible navigation, mobile sidebar handling, and keyboard-friendly tabs.
- Accounts, transfers, payments, transactions, fraud monitoring, reconciliation, reports, settings, and administration pages.
- Local-calendar date handling, currency formatting, masked account numbers, toast feedback, and stale-response protection.

## Technology stack

| Layer | Technology |
| --- | --- |
| Backend | Spring Boot 4.2, Spring Web, Security, Data JPA, Validation, Actuator |
| Language | Java 21 target |
| Database | PostgreSQL 16, Flyway, Hibernate |
| Messaging | Spring Kafka, optional `fincore.notifications` topic |
| Cache / infrastructure | Spring Data Redis, optional Compose profile |
| Frontend | React 19, TypeScript, Vite, React Router, Chart.js |
| Web server | nginx |
| Containers | Docker, Docker Compose |
| Build | Maven 3.9+, Node.js 20+, npm |
| API docs | springdoc-openapi, Swagger UI |
| Tests | JUnit 5, MockMvc, H2 in PostgreSQL compatibility mode |

## Project structure

```text
Fin-Core/
├── backend/
│   ├── src/main/java/com/fincore/
│   │   ├── config/          Security, OpenAPI, demo data
│   │   ├── domain/          JPA entities and enums
│   │   ├── dto/             Request and response records
│   │   ├── repository/      Spring Data repositories
│   │   ├── security/        JWT filter, rate limiter, user details
│   │   ├── service/         Business rules and financial workflows
│   │   └── web/             REST controllers and error handling
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/migration/    Flyway migrations
│   └── src/test/            Integration and security tests
├── frontend/
│   ├── src/components/      Layout, charts, icons, UI primitives
│   ├── src/lib/             API client, auth, formatting, hooks
│   ├── src/pages/           Feature pages
│   └── Dockerfile           Frontend production image
├── docker/
│   └── nginx.conf
├── docs/
│   ├── api/API.md
│   ├── architecture.md
│   ├── database-er.md
│   ├── deployment.md
│   ├── installation.md
│   └── diagrams/
├── Dockerfile
├── docker-compose.yml
├── .env.example
└── LICENSE
```

## Requirements

| Tool | Minimum version | Notes |
| --- | --- | --- |
| Git | 2.40+ | Required to clone the repository |
| Docker Engine | 24+ | Recommended runtime |
| Docker Compose | v2 | Required for the full stack |
| JDK | 21+ | Required for local backend development |
| Maven | 3.9+ | Backend build and test commands |
| Node.js | 20+ | Frontend build and development |
| npm | 10+ | Installed with Node.js |
| PostgreSQL | 16 | Only required for local development without Docker |

Check the toolchain:

```bash
git --version
docker --version
docker compose version
java -version
mvn -version
node --version
npm --version
```

## Installation

### Option 1: Docker Compose

From the repository root:

```bash
git clone https://github.com/Njbalamani/FIN-CORE.git
cd FIN-CORE/Fin-Core
cp .env.example .env
docker compose up -d --build
```

PowerShell:

```powershell
git clone https://github.com/Njbalamani/FIN-CORE.git
Set-Location .\FIN-CORE\Fin-Core
Copy-Item .env.example .env
docker compose up -d --build
```

Check startup:

```bash
docker compose ps
docker compose logs -f backend
```

Open:

| Service | URL |
| --- | --- |
| Application | `http://localhost:5173` |
| Backend health | `http://localhost:8080/actuator/health` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |

Optional Kafka and Redis:

```bash
docker compose --profile kafka --profile redis up -d --build
```

Set `KAFKA_ENABLED=true` and/or `REDIS_ENABLED=true` in `.env`, then recreate the backend container. Both are disabled by default.

### Option 2: Local development

Create the database:

```bash
psql -U postgres -c "CREATE ROLE fincore LOGIN PASSWORD 'fincore';"
createdb -U postgres -O fincore fincore
```

Start the backend:

```bash
cd backend
mvn spring-boot:run
```

Start the frontend in a second terminal:

```bash
cd frontend
npm ci
npm run dev
```

Set `DB_URL`, `DB_USER`, `DB_PASSWORD`, and a strong `JWT_SECRET` before starting the backend outside Docker.

## Environment configuration

Copy `.env.example` to `.env` and replace secrets before any non-demo deployment.

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/fincore` | JDBC URL; Compose overrides the host to `postgres` |
| `DB_USER` | `fincore` | Database user |
| `DB_PASSWORD` | `fincore` | Database password |
| `JWT_SECRET` | Local sandbox value in Compose | HMAC secret; use at least 32 random bytes |
| `MAX_FAILED_LOGINS` | `5` | Failed attempts before lockout |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` | Kafka bootstrap servers |
| `REDIS_HOST` | `redis` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `KAFKA_ENABLED` | `false` | Publish notification events |
| `REDIS_ENABLED` | `false` | Reserved Redis integration toggle |
| `DEMO_DATA` | `false` backend; `true` Compose | Create synthetic demo users and activity |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000` | Browser origins allowed by the API |
| `FRONTEND_PORT` | `5173` | Host port for the frontend container |
| `VITE_API_URL` | `http://localhost:8080` | API URL baked into the production frontend build |
| `SERVER_PORT` | `8080` | Backend HTTP port |

## Demo accounts

When `DEMO_DATA=true`, startup creates these users with password `Demo@12345`.

| Username | Role |
| --- | --- |
| `sysadmin` | `SUPER_ADMIN` |
| `bankadmin` | `BANK_ADMIN` |
| `branchmanager` | `BRANCH_MANAGER` |
| `officer` | `FINANCIAL_OFFICER` |
| `auditor` | `AUDITOR` |
| `alice` | `CUSTOMER` |
| `bob` | `CUSTOMER` |

Demo data also creates synthetic customers, accounts, deposits, transfers, a withdrawal, a payment, and a reconciliation run. Remove or disable demo users before any non-demo deployment.

## Testing

Backend integration tests use H2 in PostgreSQL compatibility mode, disable Flyway and demo data, and do not require external services.

```bash
cd backend
mvn test
mvn verify
```

Frontend checks:

```bash
cd frontend
npm ci
npm run build
```

Compose validation:

```bash
docker compose config --quiet
```

## Operations

```bash
docker compose ps
docker compose logs -f backend
docker compose logs -f frontend
docker compose restart backend
docker compose down
docker compose down -v
```

`docker compose down` preserves named volumes. `docker compose down -v` permanently removes PostgreSQL, Kafka, and Redis data volumes.

Back up PostgreSQL before migrations or upgrades:

```bash
docker compose exec postgres pg_dump -U fincore fincore > fincore-backup.sql
```

## API documentation

- [Full endpoint reference](docs/api/API.md)
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Core route groups:

| Area | Base path | Access |
| --- | --- | --- |
| Authentication | `/api/auth` | Public login; authenticated session checks |
| Customers | `/api/customers` | Role-scoped customer data |
| Accounts | `/api/accounts` | Customer-owned or staff access |
| Transactions | `/api/transactions` | Customer-owned or staff access |
| Payments | `/api/payments` | Customer-owned or staff access |
| Risk | `/api/risk` | Staff and auditor review |
| Reconciliation | `/api/reconciliation` | Staff and auditor review |
| Reports and ledger | `/api/reports`, `/api/ledger` | Staff and auditor access |
| Administration | `/api/admin` | Super admin and bank admin |

## Security

- Replace `JWT_SECRET` and `DB_PASSWORD`; never commit real credentials.
- Keep `DEMO_DATA=false` outside local demonstrations.
- Restrict Swagger, OpenAPI, and non-health Actuator endpoints at the reverse proxy.
- Use TLS and an explicit `CORS_ALLOWED_ORIGINS` allowlist.
- Run containers as non-root and keep images patched.
- Back up PostgreSQL before migrations and test restore procedures.
- Treat logs and audit records as sensitive; the sandbox email gateway writes message content to logs.
- Audit records are append-oriented but not cryptographically tamper-evident.

## License

MIT License. Copyright (c) 2026 **N J Bala Manikantan**.

See [LICENSE](LICENSE) for the full text.
