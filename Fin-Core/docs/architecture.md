# Architecture

FinCore is a modular monolith: the Spring Boot API owns all authorization and business rules, while PostgreSQL is the source of truth for balances, the ledger, and audit history. Kafka and Redis are optional infrastructure; sandbox gateways simulate external providers.

## System context

```mermaid
flowchart LR
    User["Sandbox user / operator"]
    Browser["Browser"]
    SPA["React SPA served by nginx"]
    API["FinCore Spring Boot API"]
    DB[("PostgreSQL 16")]
    Kafka[("Kafka topic: fincore.notifications")]
    Redis[("Redis")]
    Audit[("Audit logs in PostgreSQL")]
    Gateway["Sandbox payment + email gateways"]

    User --> Browser
    Browser --> SPA
    SPA -->|REST over HTTP with Bearer JWT| API
    User -.->|Swagger UI via browser| API
    API -->|JPA and Flyway| DB
    API -->|double-entry postings and audit records| Audit
    API -.->|KAFKA_ENABLED=true| Kafka
    API -.->|configured but not used by current business logic| Redis
    API -->|simulated outcomes only| Gateway
```

The browser never talks directly to PostgreSQL or external providers. API documentation is generated from the running application; sandbox gateway outcomes are deterministic simulations and never reach a real bank or payment network.

## Container view

```mermaid
flowchart TB
    subgraph Client
        Browser["Browser"]
    end

    subgraph Runtime["Docker Compose / local runtime"]
        direction TB
        NGINX["nginx:80<br/>frontend container"]
        APP["Spring Boot:8080<br/>backend container"]
        PG[("postgres:5432<br/>postgres-data volume")]
        KAFKA[("kafka:9092<br/>KRaft broker, optional profile")]
        REDIS[("redis:6379<br/>optional profile")]
    end

    Browser -->|SPA assets| NGINX
    Browser -->|/api and JWT| APP
    APP -->|JDBC| PG
    APP -.->|notification events| KAFKA
    APP -.->|future cache/session use| REDIS
```

The default Compose stack starts PostgreSQL, backend, and frontend. Kafka and Redis use profiles and remain disabled at the application level unless `KAFKA_ENABLED`/`REDIS_ENABLED` are set to `true`.

## Transaction processing sequence

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant CT as TransactionController
    participant TS as TransactionService
    participant DB as PostgreSQL
    participant LS as LedgerService
    participant NS as NotificationService
    participant RE as RiskEngine

    C->>CT: POST /api/transactions/transfer
    CT->>TS: transfer(source, target, amount, key)
    TS->>DB: Find by idempotency key
    alt same key and same payload
        DB-->>TS: Existing transaction
        TS-->>CT: Original TransactionResponse
    else new key
        TS->>DB: SELECT source/target accounts FOR UPDATE
        TS->>TS: Validate active status, currency, limits, funds
        TS->>DB: Save PENDING transaction and reference
        TS->>LS: post(transaction, principal, fee)
        LS->>LS: Verify debits equal credits
        LS->>DB: Save balanced LedgerEntry rows
        TS->>DB: Update balances, set POSTED, write audit log
        TS->>NS: Notify transaction recipient
        NS->>DB: Save Notification
        TS->>RE: evaluate(transaction)
        RE->>DB: Save RiskAssessment
        opt score at or above auto-case-score
            RE->>DB: Save InvestigationCase and risk-alert Notification
        end
        TS-->>CT: TransactionResponse
    end
    CT-->>C: 200 OK or 409/4xx on conflict/validation
```

Mermaid sources are also stored under `docs/diagrams/`.

## Consistency

A financial operation runs in one Spring `@Transactional` boundary. The service writes the transaction, transaction reference, ledger entries, account balances, audit log, notification, and risk assessment in the same database transaction. A failure such as insufficient funds, an unbalanced posting, or a validation error rolls back all of them. Deposits, withdrawals, transfers, payments, and reversals therefore do not leave a posted transaction without balanced ledger entries.

Ledger postings are verified before save: debits and credits must be equal for every transaction. Reversals create a new `ADJUSTMENT` transaction with opposite-direction entries and mark the original as `REVERSED`. Reconciliation adjustments create their own audited adjustment transaction instead of editing ledger entries.

## Idempotency

Clients supply an `idempotencyKey` for transactions, payments, and manual reconciliation adjustments. Unique database constraints back the application-level check. Replaying a key with the same request returns the existing response; replaying it with a different type, account pair, or amount returns `409 CONFLICT`. Payment responses are also keyed by the same idempotency value, so repeated `POST /api/payments` calls do not initiate a second sandbox payment. Payment idempotency keys are scoped to the initiating customer: replaying another customer's key or reusing a key with a different account pair, amount, or method is rejected without returning the original payment.

## Locking

Balances are updated through `SELECT ... FOR UPDATE` pessimistic row locks on the source and target accounts. The source account is locked first and the target is reused when both are the same. Limits are checked in UTC day/month windows and insufficient funds are rejected before any ledger write. The checked `balance >= 0` and `amount > 0` constraints in PostgreSQL provide a second line of defense.

## RBAC

`SecurityConfig` defines coarse path rules: `/api/admin/**`, Swagger/OpenAPI, `actuator/info`, and `actuator/metrics` are limited to `SUPER_ADMIN` and `BANK_ADMIN`; `/api/analytics/**`, `/api/reports/trial-balance`, `/api/ledger/**`, `/api/risk/**`, and `/api/reconciliation/**` are limited to staff and auditor roles; health probes and auth endpoints remain public, and all other API paths require authentication. Method-level `@PreAuthorize` annotations further restrict account creation, status changes, customer verification, reversals, case updates, and reconciliation mutations. Customer-specific service checks restrict `CUSTOMER` users to their own profile, accounts, notifications, transactions, and initiated payments, and require verified KYC plus ownership of every account before money movement. Repeated bad passwords lock the persisted user record after the configured threshold; admins can unlock it and reset the counter.

## Audit

`AuditService` records actor, action, entity type/id, details, outcome, IP address, and user agent for significant changes. Audit rows live in PostgreSQL and are readable through `GET /api/admin/audit`. Automated risk case creation, payment outcomes, reconciliation runs and adjustments, account status changes, customer verification, reversals, and user creation are all audited. The records are append-oriented but are not cryptographically tamper-evident; database access controls and backup retention are required.
