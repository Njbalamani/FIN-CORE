# Deployment

FinCore is a sandbox demonstration system. This guide covers container deployment with Docker Compose. Do not expose it to untrusted users or use it with real financial data.

## Docker Compose production notes

- Pin image versions or digests instead of relying on mutable tags. The Compose file currently uses PostgreSQL 16, Apache Kafka 3.9.0, Redis 7, nginx 1.27, and a locally built backend/front end.
- Build images in CI and deploy immutable tags; avoid rebuilding on every production restart.
- Use `docker compose --env-file .env -f docker-compose.yml up -d --no-build` when images are prebuilt.
- Keep named volumes (`postgres-data`, `kafka-data`, `redis-data`) on persistent storage and include them in backup/restore procedures.
- Run one backend replica per database; the rate limiter is in-process, and account locks are PostgreSQL row locks, not distributed application locks.
- Keep the default `docker compose down` (without `-v`) for routine restarts. `down -v` deletes persisted data.
- Set `DEMO_DATA=false` and remove demo users from any database that has already initialized with demo data.

## Environment hardening

Create `.env` from `.env.example` and set, at minimum:

| Variable | Guidance |
| --- | --- |
| `DB_PASSWORD` | Unique strong password; rotate after initial setup |
| `JWT_SECRET` | Random non-placeholder value of at least 32 bytes; startup rejects short/placeholder values; store outside Git |
| `MAX_FAILED_LOGINS` | `5`, or a stricter policy value |
| `DEMO_DATA` | `false` |
| `CORS_ALLOWED_ORIGINS` | Exact HTTPS origin(s) only |
| `KAFKA_ENABLED` | `true` only if Kafka is deployed and monitored |
| `REDIS_ENABLED` | `true` only when a Redis-backed feature is actually used |
| `FRONTEND_PORT` | Host port behind the reverse proxy |

Use a secret manager (Docker secrets, Kubernetes Secrets, Vault, or cloud parameter store) rather than committing `.env`. Restrict file permissions (for example, `chmod 600 .env`), rotate credentials, and avoid printing secrets in CI logs. Compose overrides `DB_URL` with the internal `postgres` hostname; local JDBC URLs in `.env` do not affect Compose networking.

## TLS and reverse proxy

nginx in the frontend container serves plain HTTP on port 80. Terminate TLS at a trusted reverse proxy (nginx, Traefik, Caddy, cloud load balancer) and forward to the frontend and backend services. Use HSTS only after confirming HTTPS is enforced end to end.

Example exposure policy:

- `/` and `/assets/*` to the frontend service
- `/api/*` to the backend service
- Block or authenticate `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**` (the backend requires `SUPER_ADMIN` or `BANK_ADMIN`)
- Allow `/actuator/health/**` to monitoring networks only
- Restrict `/actuator/info` and `/actuator/metrics` to authenticated internal networks

The backend enables credentialed CORS for the configured origins; wildcard origins are not compatible with that setting.

## Backup and restore

Back up PostgreSQL before upgrades, migrations, or data cleanup.

Create a custom-format dump:

```bash
docker compose exec postgres pg_dump -U fincore -d fincore -Fc -f /tmp/fincore.dump
docker compose cp postgres:/tmp/fincore.dump ./fincore.dump
```

Restore into an empty or intentionally reset database:

```bash
docker compose exec -T postgres pg_restore -U fincore -d fincore --clean --if-exists < fincore.dump
```

Verify after restore:

```bash
curl -fsS http://localhost:8080/actuator/health
docker compose exec postgres psql -U fincore -d fincore -c "SELECT * FROM flyway_schema_history ORDER BY installed_rank;"
```

Store backups off-host, encrypt them, and test restores regularly. Include `postgres-data` volume snapshots only as a complement to logical dumps, not as a replacement.

## Monitoring endpoints

Spring Boot Actuator exposes `health`, `info`, and `metrics`.

| Endpoint | Authentication | Use |
| --- | --- | --- |
| `GET /actuator/health` | Public at application level | Liveness/readiness and basic status |
| `GET /actuator/health/liveness` | Public at application level | Kubernetes/container liveness probe |
| `GET /actuator/health/readiness` | Public at application level | Readiness probe |
| `GET /actuator/info` | `SUPER_ADMIN` or `BANK_ADMIN` | Build/application info |
| `GET /actuator/metrics` | `SUPER_ADMIN` or `BANK_ADMIN` | Metric names |

Container health checks call `/actuator/health`. Protect non-health actuator paths at the reverse proxy. Application logs contain audit context; the sandbox email gateway writes notification content to logs, so treat logs as sensitive.

Useful checks:

```bash
curl -fsS http://localhost:8080/actuator/health
docker compose logs --tail=200 backend
docker compose exec postgres pg_isready -U fincore -d fincore
```

## Upgrade procedure

1. Announce a maintenance window and stop client writes.
2. Back up PostgreSQL and record the current image tags/digests.
3. Pull or build the new images: `docker compose build` or `docker compose pull`.
4. Review new Flyway migrations in `backend/src/main/resources/db/migration`.
5. Start with `DEMO_DATA=false`: `docker compose up -d --no-build`.
6. Watch `docker compose logs -f backend` for Flyway success and the absence of demo-data messages.
7. Verify health, login, ledger integrity (`GET /api/admin/integrity` as an admin), and a small sandbox transaction.
8. If rollback is needed, stop the new containers, redeploy the previous image tag, and restore the backup only if schema changes require it. Do not restore a newer dump into an older schema.

## Disabling demo data

Set `DEMO_DATA=false` before the environment's first startup. If the database was previously initialized with demo data, disabling the flag does not delete the existing demo users or transactions. Remove them explicitly and audit the deletion, for example:

```sql
SELECT id, username FROM users
WHERE username IN ('sysadmin','bankadmin','branchmanager','officer','auditor','alice','bob');
```

Only delete demo records after confirming no real records depend on them, and keep copies of audit logs where retention policy requires it.

## Kafka and Redis operations

Kafka is optional and uses a single-node KRaft broker in Compose. Start it with:

```bash
docker compose --profile kafka up -d kafka
```

Set `KAFKA_ENABLED=true` on the backend and recreate it. Notifications are always stored in PostgreSQL first; Kafka publication to topic `fincore.notifications` is best-effort and failures are logged without rolling back the notification. The consumer group configured in the application is `fincore-notifications`. For production, pre-create the topic with an explicit partition count and replication factor, monitor broker disk and consumer lag, and do not rely on auto-topic creation.

Redis is configured through `REDIS_HOST`/`REDIS_PORT` and the `fincore.redis.enabled` property. The current application does not use Redis for caching, sessions, or idempotency; keep `REDIS_ENABLED=false` unless a future feature requires it. If enabled operationally, start the profile with `docker compose --profile redis up -d redis`, monitor persistence (`appendonly yes`), and restrict network access to the backend.
