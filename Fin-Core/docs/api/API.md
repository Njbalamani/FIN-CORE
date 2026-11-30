# FinCore API

Base URL: `http://localhost:8080`

Swagger UI: `http://localhost:8080/swagger-ui.html`
OpenAPI JSON: `http://localhost:8080/v3/api-docs`

All `/api` endpoints except `/api/auth/login` and `/api/auth/register` require an `Authorization: Bearer <token>` header from the login endpoint. `/api/auth/me` is permitted by the security filter but needs a valid authenticated principal to return data.

## Role aliases

| Alias | Roles |
| --- | --- |
| Public | No token required |
| Authenticated | Any of the six roles |
| Admin | `SUPER_ADMIN`, `BANK_ADMIN` |
| Finance | `SUPER_ADMIN`, `BANK_ADMIN`, `BRANCH_MANAGER`, `FINANCIAL_OFFICER` |
| Ops | Finance plus `AUDITOR` |
| Status manager | `SUPER_ADMIN`, `BANK_ADMIN`, `BRANCH_MANAGER` |
| Reviewer | `SUPER_ADMIN`, `BANK_ADMIN`, `FINANCIAL_OFFICER` |

Customers can only list/view their own customer profile and accounts and the statements linked to those accounts. Other roles can view all accounts and customers.

## Authentication

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| POST | `/api/auth/login` | Public | `LoginRequest`: `username`, `password` | `AuthResponse`: `token`, `tokenType`, `expiresInSeconds`, `username`, `role` |
| POST | `/api/auth/register` | Public | `RegisterCustomerRequest`: username, email, password, fullName, firstName, lastName, optional phone/addressLine/city/country | `201` with `customerCode`, `username`, `kycStatus` (`PENDING`) |
| GET | `/api/auth/me` | Authenticated | None | `username`, `role`, `fullName`, `email` |

Failed logins increment a persisted per-user counter. After `fincore.security.max-failed-logins` failures (default `5`) the user is locked; login returns a generic `401` either way. An admin unlocks the account with `POST /api/admin/users/{id}/unlock`.

## Administration

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/admin/users` | Admin | None | User summaries: id, username, email, fullName, role, enabled, locked, failedLoginAttempts, lastLoginAt |
| POST | `/api/admin/users` | Admin | `CreateUserRequest`: username, email, password (10-100 chars), fullName, role | Created user summary |
| POST | `/api/admin/users/{id}/unlock` | Admin | UUID path variable | Unlocks the user, resets failed login attempts, and returns the updated user summary |
| GET | `/api/admin/audit` | Admin | None | Latest 200 audit-log entries |
| GET | `/api/admin/integrity` | Admin | None | `postedTransactions`, `balanced`, `imbalanced`, `integrityOk` |
| GET | `/api/admin/ledger-balances` | Admin | None | Ledger totals per transaction reference (`reference`, `netAmount`) |

## Customers and accounts

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/customers` | Authenticated | None | `Customer[]`; customer role sees only its own profile |
| GET | `/api/customers/{id}` | Authenticated | UUID path variable | `Customer`; customer role restricted to own profile |
| GET | `/api/customers/{id}/activity` | Authenticated | UUID path variable | `customerCode`, `kycStatus`, `verificationStatus`, `riskTier` |
| POST | `/api/customers/{id}/verify?status=VERIFIED` | Finance | `status` query parameter (`KycStatus`) | Updated `Customer` |
| POST | `/api/accounts` | Finance | `CreateAccountRequest`: customerId, accountType (`SAVINGS`/`CURRENT`/`BUSINESS`), branchCode, dailyLimit, monthlyLimit | `AccountResponse` with generated account number |
| GET | `/api/accounts` | Authenticated | None | `AccountResponse[]`; customer role sees only its own accounts |
| GET | `/api/accounts/{accountNumber}` | Authenticated | Account number | `AccountResponse`; customer role restricted to own account |
| PATCH | `/api/accounts/{accountNumber}/status?status=ACTIVE` | Status manager | `status` query parameter (`ACTIVE`/`FROZEN`/`CLOSED`) | Updated `AccountResponse` |
| GET | `/api/accounts/{accountNumber}/statement` | Authenticated | Optional `from`, `to` Instants; defaults to last 30 days | `TransactionResponse[]` for the account and period |

## Transactions

`TransactionRequest` contains `idempotencyKey`, `sourceAccountNumber`, `targetAccountNumber`, `amount`, optional `description`, and optional `category`. Deposit uses the target account (the controller falls back to `sourceAccountNumber` if no target is supplied), withdrawal uses the source account, and transfer requires two different accounts. A `CUSTOMER` principal must be KYC-verified and own every source/target account; staff roles retain existing behavior.

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| POST | `/api/transactions/deposit` | Authenticated | `TransactionRequest` | `TransactionResponse` |
| POST | `/api/transactions/withdraw` | Authenticated | `TransactionRequest` | `TransactionResponse` |
| POST | `/api/transactions/transfer` | Authenticated | `TransactionRequest` | `TransactionResponse` |
| GET | `/api/transactions/recent` | Authenticated | None | Latest 50 `TransactionResponse[]`; customer role sees only transactions on its own accounts |
| GET | `/api/transactions/{reference}` | Authenticated | Transaction reference | `TransactionResponse`; customer role restricted to its own accounts |
| POST | `/api/transactions/{reference}/reverse?reason=...` | Reviewer | `reason` query parameter | Reversal `TransactionResponse`; original becomes `REVERSED` |

Fees are 0 for deposits, 0.05% for withdrawals, and 0.1% for transfers/payments, rounded to two decimals. Reusing an idempotency key with the same type, accounts, and amount returns the original transaction; reusing it with a different payload returns `409`.

## Payments

`PaymentRequest` contains `idempotencyKey`, source/target account numbers, `amount`, `method` (`BANK_TRANSFER`, `CARD`, `DIRECT_DEBIT`, `WALLET`), and optional `description`. A sandbox payment first posts a linked `PAYMENT` transaction. If the gateway declines, the transaction is reversed and no funds remain moved. An idempotency key containing `fail` deterministically simulates a decline. Customers may only replay their own payment idempotency keys; replaying another customer's key or reusing a key with a different account pair, amount, or method returns `409`.

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| POST | `/api/payments` | Authenticated | `PaymentRequest` | `PaymentResponse` with status `COMPLETED` or `FAILED` |
| GET | `/api/payments/recent` | Authenticated | None | Latest 50 `PaymentResponse[]`; customer role sees only payments it initiated |
| GET | `/api/payments/{reference}` | Authenticated | Payment reference | `PaymentResponse`; customer role restricted to payments it initiated |

## Ledger

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/ledger/accounts` | Ops | None | Active `LedgerAccount[]` |
| GET | `/api/ledger/entries?from=...&to=...` | Ops | Required `from`, `to` Instants | `LedgerEntry[]` ordered newest first |
| GET | `/api/ledger/transactions/{reference}/balance` | Ops | Transaction reference | `BalanceCheck`: transactionId, debits, credits, balanced |
| GET | `/api/ledger/trial-balance` | Ops | None | Map keyed by ledger code with code, name, type, debits, credits, net |

## Risk and investigations

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/risk/assessments` | Ops | None | Latest 100 `RiskAssessment[]` |
| GET | `/api/risk/cases` | Ops | None | `InvestigationCase[]` newest first |
| GET | `/api/risk/summary` | Ops | None | `assessments` and `cases` counts |
| PATCH | `/api/risk/cases/{id}` | Reviewer | `CaseUpdateRequest`: status, assignedTo, notes, resolution | Updated `InvestigationCase`; audit entry records reviewer |

Scores of 75 or higher (`fincore.risk.auto-case-score`) open an `OPEN`/`HIGH` investigation case automatically and notify `FINANCIAL_OFFICER` users.

## Reconciliation

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| POST | `/api/reconciliation/run` | Finance | `ReconciliationRequest`: `from`, `to`, optional notes | Reconciliation summary with id, status, counts, and entries |
| GET | `/api/reconciliation/history` | Ops | None | Latest 50 reconciliation summaries |
| GET | `/api/reconciliation/{id}` | Ops | UUID path variable | Reconciliation summary |
| POST | `/api/reconciliation/{id}/entries/{entryId}/adjust` | Reviewer | `AdjustmentRequest`: amount, notes | Updated summary; unmatched entry becomes `ADJUSTED` and an audited adjustment transaction is posted |

## Reports and analytics

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/reports/statement/{accountNumber}` | Authenticated | Optional `from`, `to`; defaults to last 365 days | Statement with transactions and `totalCredits` |
| GET | `/api/reports/trial-balance` | Ops | None | Same shape as `/api/ledger/trial-balance` |
| GET | `/api/analytics` | Ops | Optional `from`, `to`; defaults to last 365 days | Dashboard totals, ledger sums, account counts, trends, risk and reconciliation status |

## Notifications

| Method | Path | Roles | Body / parameters | Response |
| --- | --- | --- | --- | --- |
| GET | `/api/notifications` | Authenticated | None | Current user's `Notification[]`, newest first |
| POST | `/api/notifications/{id}/read` | Authenticated | UUID path variable | `{"status":"READ"}`; returns `403` for another user's notification |

## Errors

Validation and business errors use:

```json
{
  "timestamp": "2026-01-01T00:00:00Z",
  "status": 400,
  "error": "BAD_REQUEST",
  "message": "Insufficient funds in account 1000000001",
  "validationErrors": {}
}
```

Common statuses: `400` validation/business rule failure, `401` missing or invalid JWT, `403` role or ownership denial, `404` not found, `409` duplicate key/idempotency conflict, `429` rate limited.

## curl examples

Log in and capture the token:

```bash
TOKEN=$(curl -sS -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"Demo@12345"}' | jq -r '.token')
```

List the demo accounts to obtain account numbers:

```bash
curl -sS http://localhost:8080/api/accounts \
  -H "Authorization: Bearer $TOKEN" | jq '.'
```

Initiate a sandbox payment (replace the account numbers with values from the previous response):

```bash
curl -sS -X POST http://localhost:8080/api/payments \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "idempotencyKey": "PAY-DEMO-0001",
    "sourceAccountNumber": "1000000001",
    "targetAccountNumber": "1000000002",
    "amount": 25.00,
    "method": "BANK_TRANSFER",
    "description": "Sandbox vendor payment"
  }' | jq '.'
```

Check ledger balance for the linked transaction reference returned by the payment:

```bash
curl -sS http://localhost:8080/api/ledger/transactions/TX-000001/balance \
  -H "Authorization: Bearer $TOKEN" | jq '.'
```

Use an idempotency key containing `fail` to exercise the simulated decline and automatic reversal path. Replace `$TOKEN` with a `SUPER_ADMIN`, `BANK_ADMIN`, or `FINANCIAL_OFFICER` token for the ledger and admin examples.
