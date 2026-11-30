# Installation

## Prerequisites

| Component | Version | Notes |
| --- | --- | --- |
| Docker Engine | 24+ | Compose v2 plugin (`docker compose`) |
| JDK | 21+ | The project targets Java 21; JDK 26 can compile it |
| Maven | 3.9+ | Only needed for local backend runs/tests |
| Node.js | 20+ | Only needed for local front-end runs |
| PostgreSQL | 16 | Only needed for local backend runs |

The React front end is expected under `frontend/` with a `package.json` and a Vite build that emits `frontend/dist`. The provided `frontend/Dockerfile` and `npm` instructions assume that source is present.

## Docker path

```bash
cd FinCore
cp .env.example .env
docker compose up -d --build
```

This starts PostgreSQL, the backend on port 8080, and nginx-served front end on `FRONTEND_PORT` (default 5173). Flyway runs at backend startup; wait for `docker compose ps` to show the backend as healthy before using the API.

To include optional services:

```bash
docker compose --profile kafka --profile redis up -d --build
```

Then edit `.env` to set `KAFKA_ENABLED=true` and/or `REDIS_ENABLED=true`, and recreate the backend:

```bash
docker compose up -d --force-recreate backend
```

Compose reads defaults from `.env.example` through `env_file`. Values in a root `.env` (or exported shell environment) are used for Compose interpolation and override the important runtime variables through the `environment:` block. `DB_URL` is always rewritten to the Compose DNS name `postgres`; local runs use the JDBC URL from the environment.

To stop without deleting data:

```bash
docker compose down
```

## Manual path

1. Create a database and role (run as a PostgreSQL superuser):

```bash
psql -U postgres -c "CREATE ROLE fincore LOGIN PASSWORD 'fincore';"
createdb -U postgres -O fincore fincore
```

2. Export environment variables. In PowerShell:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/fincore"
$env:DB_USER = "fincore"
$env:DB_PASSWORD = "fincore"
$env:JWT_SECRET = -join (((48..57) + (97..102)) | Get-Random -Count 48)
$env:DEMO_DATA = "true"
```

In bash or macOS/Linux shells, use `export` with the same values.

3. Start the backend from `backend/`:

```bash
mvn spring-boot:run
```

If a Maven wrapper is present in your checkout, use `./mvnw spring-boot:run` (Windows: `mvnw.cmd spring-boot:run`). This repository currently relies on an installed Maven.

4. Start the front end from `frontend/` in another terminal:

```bash
npm install
npm run dev
```

Open `http://localhost:5173` for the SPA. Swagger UI at `http://localhost:8080/swagger-ui.html` requires an admin JWT.

## Flyway behavior

- Flyway is enabled with location `classpath:db/migration` and `baseline-on-migrate: true`.
- Hibernate uses `ddl-auto: validate`, so the schema must come from Flyway.
- `V1__initial_schema.sql` creates all 14 physical tables and constraints; `AccountType` is an enum stored as a constrained column.
- `V2__ledger_seed_and_views.sql` seeds the core general-ledger accounts and creates `v_ledger_trial_balance` and `v_daily_transaction_volume`.
- Flyway runs before the demo initializer. `DEMO_DATA=false` does not skip Flyway or the seeded ledger accounts; it only skips demo users, customers, accounts, transactions, payments, and reconciliations.
- Do not hand-edit migration checksums or applied migration rows. Add a new `V<n>__*.sql` file for schema changes.

## Demo data toggle

The backend defaults to `DEMO_DATA=false`; Docker Compose opts into `DEMO_DATA=true`. Demo mode creates users `sysadmin`, `bankadmin`, `branchmanager`, `officer`, `auditor`, `alice`, and `bob` with password `Demo@12345`, plus synthetic activity. Existing users with the same usernames are left unchanged. Set `DEMO_DATA=false` for clean environments and production-like deployments.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Backend exits with connection refused | PostgreSQL is not ready; check `docker compose logs postgres` and the `DB_URL`/`DB_USER`/`DB_PASSWORD` values |
| `hibernate` validation error at startup | The database schema does not match Flyway migrations; restore a clean database or add a corrective migration |
| Port 8080 or 5173 already in use | Change the host port in `docker-compose.yml` or set `FRONTEND_PORT` in `.env` |
| 401 on protected endpoints | Send `Authorization: Bearer <token>` from `POST /api/auth/login` |
| 401 for previously valid credentials | The account may be locked after repeated failures; an admin can unlock it through Administration or `POST /api/admin/users/{id}/unlock` |
| 403 for a valid token | The role lacks endpoint access; see `docs/api/API.md` |
| CORS error in the browser | Add the exact browser origin to `CORS_ALLOWED_ORIGINS` and recreate the backend |
| Kafka warnings with `KAFKA_ENABLED=true` | Start the profile with `--profile kafka` and verify `KAFKA_BOOTSTRAP_SERVERS=kafka:9092`; notification events are non-fatal and logged on failure |
| Frontend image build fails | Ensure `frontend/package.json` and Vite source are present; the build runs `npm run build` and copies `frontend/dist` |
| Demo users missing | `DEMO_DATA=false` is set, or users with those usernames already existed before the current startup |
