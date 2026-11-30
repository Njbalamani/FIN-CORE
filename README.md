# FinCore

### Sandbox banking, ledger, payments, risk, and audit platform

<p>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-orange?style=for-the-badge&logo=openjdk&logoColor=white">
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?style=for-the-badge&logo=springboot&logoColor=white">
  <img alt="React 19" src="https://img.shields.io/badge/React-19-61DAFB?style=for-the-badge&logo=react&logoColor=black">
  <img alt="PostgreSQL 16" src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=for-the-badge&logo=postgresql&logoColor=white">
  <img alt="Docker Compose" src="https://img.shields.io/badge/Docker-Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white">
  <img alt="MIT License" src="https://img.shields.io/badge/License-MIT-yellow?style=for-the-badge">
</p>

FinCore is a production-style sandbox banking application built with Spring Boot, React, PostgreSQL, and Docker. It demonstrates secure customer onboarding, accounts, deposits, withdrawals, transfers, payments, a double-entry ledger, risk review, reconciliation, notifications, audit logging, JWT authentication, and role-based access control.

> **Sandbox only.** All users, balances, payments, gateway responses, and statements are synthetic. FinCore does not connect to real banking, card, KYC, AML, SWIFT, or payment networks. Never use it with real customer funds or production financial data.

The application source lives in [`Fin-Core`](./Fin-Core).

## System architecture

```mermaid
flowchart LR
    Browser["React SPA<br/>TypeScript + Vite"]
    Proxy["nginx<br/>static hosting + security headers"]
    API["Spring Boot API<br/>REST + JWT + RBAC"]
    DB[("PostgreSQL 16<br/>accounts, ledger, audit")]
    Kafka[("Kafka<br/>optional notifications")]
    Redis[("Redis<br/>optional infrastructure")]
    Gateway["Sandbox gateways<br/>payments + email"]
    Ops["Actuator<br/>health + metrics"]

    Browser -->|"HTTPS / JSON"| Proxy
    Proxy -->|"API requests"| API
    API -->|"Spring Data JPA"| DB
    API -.->|"events"| Kafka
    API -.->|"reserved integration"| Redis
    API --> Gateway
    API --> Ops
```

## Money movement flow

```mermaid
flowchart TD
    A["Client submits transaction or payment"] --> B["JWT authentication and role check"]
    B --> C["Validate request, ownership, KYC, limits, and idempotency key"]
    C --> D["Lock source and target account rows"]
    D --> E["Create transaction + reference + balanced ledger entries"]
    E --> F{"Debits equal credits?"}
    F -- "No" --> G["Rollback entire operation"]
    F -- "Yes" --> H["Update balances and transaction status"]
    H --> I["Write audit, risk, notification, and reconciliation side effects"]
    I --> J["Commit and return the response"]
```

## Core capabilities

- JWT authentication, BCrypt password hashing, stateless sessions, and failed-login lockout with admin unlock.
- Six role types: `SUPER_ADMIN`, `BANK_ADMIN`, `BRANCH_MANAGER`, `FINANCIAL_OFFICER`, `CUSTOMER`, `AUDITOR`.
- Customer onboarding, KYC verification, account creation, account lifecycle control, and customer-scoped reads.
- Deposits, withdrawals, transfers, fees, idempotency, deterministic sandbox payments, and audited reversals.
- Double-entry ledger with debit/credit balance verification and trial-balance reporting.
- Pessimistic row locking, ownership checks, and customer data isolation.
- Rule-based risk scoring, investigation cases, reconciliation runs, and audited adjustments.
- In-app notifications, optional Kafka events, sandbox email logs, and complete audit trails.
- Flyway migrations, Hibernate schema validation, OpenAPI/Swagger, and Actuator health checks.
- React dashboard, account operations, transactions, payments, fraud monitoring, reports, settings, and administration screens.

## Technology stack

| Layer | Technology |
| --- | --- |
| Backend | Spring Boot 4.2, Java 21 target, Spring Web, Security, Data JPA, Validation, Actuator |
| Database | PostgreSQL 16, Flyway, Hibernate |
| Messaging / cache | Spring Kafka, Spring Data Redis |
| Frontend | React 19, TypeScript, Vite, Chart.js, React Router |
| Runtime | nginx, Docker, Docker Compose |
| Build | Maven 3.9+, Node.js 20+, npm |
| API docs | springdoc-openapi, Swagger UI |
| Testing | JUnit 5, MockMvc, H2 PostgreSQL compatibility mode |

## Repository layout

```text
FIN-CORE/
├── .github/workflows/ci.yml     CI for backend, frontend, and Compose
├── Fin-Core/                    Full application source
│   ├── backend/                 Spring Boot API and integration tests
│   ├── frontend/                React + TypeScript SPA
│   ├── docker/                  nginx configuration
│   ├── docs/                    Architecture, API, installation, deployment
│   ├── Dockerfile               Backend container
│   ├── docker-compose.yml       Full local stack
│   └── .env.example             Runtime configuration template
├── LICENSE                      MIT License
└── README.md                    Repository entry point
```

## Requirements

| Requirement | Version | Purpose |
| --- | --- | --- |
| Git | 2.40+ | Clone and version control |
| Docker Engine | 24+ | Build and run containers |
| Docker Compose | v2 | Run PostgreSQL, backend, and frontend |
| JDK | 21+ | Local backend development |
| Maven | 3.9+ | Backend build and tests |
| Node.js | 20+ | Frontend development and build |
| PostgreSQL | 16 | Local development without Docker |

Verify installed tooling:

```bash
git --version
docker --version
docker compose version
java -version
mvn -version
node --version
npm --version
```

## Quick start with Docker Compose

```bash
git clone https://github.com/Njbalamani/FIN-CORE.git
cd FIN-CORE/Fin-Core
cp .env.example .env
docker compose up -d --build
```

PowerShell equivalent for the file copy:

```powershell
Copy-Item .env.example .env
```

Open the application:

| Service | URL |
| --- | --- |
| Frontend | `http://localhost:5173` |
| Backend health | `http://localhost:8080/actuator/health` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |

Useful commands:

```bash
docker compose logs -f backend
docker compose ps
docker compose down
docker compose down -v
```

Optional Kafka and Redis profiles:

```bash
docker compose --profile kafka --profile redis up -d --build
```

## Local development

### Backend

```bash
cd Fin-Core/backend
mvn spring-boot:run
```

### Frontend

```bash
cd Fin-Core/frontend
npm ci
npm run dev
```

### Database setup

```bash
psql -U postgres -c "CREATE ROLE fincore LOGIN PASSWORD 'fincore';"
createdb -U postgres -O fincore fincore
```

Set `DB_URL`, `DB_USER`, `DB_PASSWORD`, and a strong `JWT_SECRET` before starting the backend outside Docker.

## Demo accounts

When `DEMO_DATA=true`, the application creates synthetic users with password `Demo@12345`.

| Username | Role |
| --- | --- |
| `sysadmin` | `SUPER_ADMIN` |
| `bankadmin` | `BANK_ADMIN` |
| `branchmanager` | `BRANCH_MANAGER` |
| `officer` | `FINANCIAL_OFFICER` |
| `auditor` | `AUDITOR` |
| `alice` | `CUSTOMER` |
| `bob` | `CUSTOMER` |

Disable demo data and remove demo users before any non-demo deployment.

## Testing and validation

```bash
cd Fin-Core/backend
mvn test

cd ../frontend
npm ci
npm run build

cd ..
docker compose config --quiet
```

The backend suite covers authentication, authorization, money movement, ledger invariants, reversals, idempotency, privacy scoping, lockout, rate limiting, and API error handling.

## Documentation

- [Application README](./Fin-Core/README.md)
- [Architecture](./Fin-Core/docs/architecture.md)
- [API reference](./Fin-Core/docs/api/API.md)
- [Database model](./Fin-Core/docs/database-er.md)
- [Installation guide](./Fin-Core/docs/installation.md)
- [Deployment guide](./Fin-Core/docs/deployment.md)

## Security notes

- Replace `JWT_SECRET` and `DB_PASSWORD`; never commit real secrets.
- Keep `DEMO_DATA=false` outside local demonstrations.
- Restrict Swagger, OpenAPI, and non-health Actuator endpoints at the reverse proxy.
- Use TLS and an explicit `CORS_ALLOWED_ORIGINS` allowlist.
- Back up PostgreSQL before migrations and test restore procedures.
- Treat audit records and logs as sensitive operational data.

## License

MIT License. Copyright (c) 2026 **N J Bala Manikantan**.

See [LICENSE](./LICENSE) for the full text.
