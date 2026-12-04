# BondX PostgreSQL & Flyway Migration Guide

## 1. Configuring PostgreSQL Credentials in PowerShell

Spring Boot reads database settings from environment variables referenced in [`application.yml`](../backend/src/main/resources/application.yml):

- `BONDX_DB_URL` (default fallback: `jdbc:postgresql://localhost:5432/bondx_db`)
- `BONDX_DB_USERNAME` (default fallback: `postgres`)
- `BONDX_DB_PASSWORD` (no default password; must be set for PostgreSQL instances requiring authentication)

Spring Boot **does not automatically load `.env` files**. Export variables directly in your PowerShell session before launching the backend:

```powershell
$env:BONDX_DB_URL = "jdbc:postgresql://localhost:5432/bondx_db"
$env:BONDX_DB_USERNAME = "postgres"
$env:BONDX_DB_PASSWORD = "<your-local-postgres-password>"
```

See [`.env.example`](../.env.example) for non-secret template keys.

---

## 2. Starting the Backend Against PostgreSQL

Verify PostgreSQL 17 is running and `bondx_db` exists, then run:

```powershell
cd d:\Yubi-Bond-Pricing-Engine\backend
.\mvnw.cmd spring-boot:run
```

On startup:
1. HikariCP (`bondx-hikari-pool`) opens a connection pool to `bondx_db` (`UTC` JDBC time zone).
2. Flyway runs pending SQL migrations from `classpath:db/migration` (starting with `V1__initial_schema.sql`).
3. Hibernate validates entity mappings (`spring.jpa.hibernate.ddl-auto: validate`) against the migrated PostgreSQL schema without mutating DDL.

---

## 3. Initial Schema Design (`V1__initial_schema.sql`)

[`V1__initial_schema.sql`](../backend/src/main/resources/db/migration/V1__initial_schema.sql) defines 7 normalized PostgreSQL tables aligned directly with BondX domain records:

- **`bonds`**: Stores `Bond`, `CouponConfiguration`, and `BondTerms` (`NUMERIC(38, 12)` face value, `NUMERIC(20, 12)` coupon rate, enum `CHECK` constraints, `maturity_date > issue_date`).
- **`market_data_snapshots`** & **`market_observations`**: Stores immutable snapshots (`content_hash` unique constraint) and validated quotes (`NUMERIC(24, 16)` yield allowing negative rates, unique `(snapshot_id, observation_id)`).
- **`yield_curves`** & **`yield_curve_points`**: Stores curve definitions linked optionally to source snapshots and maturity-unique `NUMERIC(24, 16)` curve points.
- **`batch_runs`** & **`valuation_records`**: Stores batch metadata (`execution_mode`, concurrency/queue limits, monotonic nanosecond duration) alongside per-item or single-request valuation inputs, `NUMERIC(38, 12)` prices, status/failure invariants, and PostgreSQL partial unique indexes `(batch_id, correlation_id)` / `(batch_id, item_index)`.

Derived contractual `CashFlow` schedules and derived `MarketDataSnapshot.observationDates` sets are omitted intentionally to avoid redundant financial storage.

---

## 4. Inspecting Flyway Migration Status & Handling Failures

### Inspect Applied Migrations (`psql`)
```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -h localhost -p 5432 -U postgres -d bondx_db -c "SELECT installed_rank, version, description, type, script, checksum, installed_on, success FROM flyway_schema_history ORDER BY installed_rank;"
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -h localhost -p 5432 -U postgres -d bondx_db -c "\dt"
```

### Handling Migration Failures Safely
1. **Never edit an already-applied versioned migration** (`V1__...`) after it succeeds in shared environments — Flyway checksum validation will reject checksum mismatches.
2. If a migration fails partway (`success = false` in `flyway_schema_history`): inspect the error, fix the root cause in SQL/database permissions, clean failed state only after verifying clean rollback (PostgreSQL executes transactional DDL atomically for most `CREATE TABLE`/`INDEX` statements), or run Flyway repair (`mvn flyway:repair` with configured datasource credentials), then re-run startup.
3. Add new schema changes strictly via incremental scripts (`V2__...`, `V3__...`).

---

## 5. Test Profile (`test`) vs. PostgreSQL Production Differences

Automated unit/application-context tests use `@ActiveProfiles("test")` (`src/test/resources/application-test.yml`) backed by in-memory **H2 (`MODE=PostgreSQL`)** with `spring.flyway.enabled: false` and `ddl-auto: none` so tests run cleanly without requiring Docker or live PostgreSQL credentials.

**Documented limitations of H2 test mode:**
- H2 is used strictly for repository-independent Spring context/web tests (`BondXApplicationTests`, `HealthControllerTest`) and unit suites.
- H2 **does not execute or validate `V1__initial_schema.sql`** (PostgreSQL-specific constructs such as partial unique indexes `WHERE batch_id IS NOT NULL`, `BIGSERIAL`/`UUID`, and PostgreSQL `NUMERIC` checks require PostgreSQL itself).
- Passing tests under `@ActiveProfiles("test")` must never be treated as proof of PostgreSQL DDL compatibility; always verify migrations directly against PostgreSQL 17.
