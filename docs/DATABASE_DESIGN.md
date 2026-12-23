# Database Design

## Strategy

- **Engine:** MySQL 8.4 Community Server (`utf8mb4` / `utf8mb4_unicode_ci`, InnoDB).
- **Host / Connection Path:** `127.0.0.1:3306` TCP consistently across `scripts/setup-local-mysql.ps1`, MySQL account host definitions, and Spring Boot JDBC URLs (avoids Windows IPv4/IPv6 `localhost` resolution mismatches).
- **Privilege Separation:**
  - `routevya_app`@`127.0.0.1` (runtime datasource): **DML only** — `SELECT, INSERT, UPDATE, DELETE` on `bus_booking_db.*` (zero DDL).
  - `routevya_migrator`@`127.0.0.1` (Flyway migrations only): `SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES` on `bus_booking_db.*` (no `DROP`, no `TRIGGER`, no global admin privileges).
- **Local Setup Script:** Run `.\scripts\setup-local-mysql.ps1` (uses ACL-protected temporary `--defaults-extra-file` option files deleted in `finally`, never uses deprecated `MYSQL_PWD`, never passes passwords on CLI, and preserves existing passwords unless `-RotatePasswords` is explicitly passed and confirmed).
- **Migrations:** Flyway SQL scripts located at `backend/src/main/resources/db/migration/`.
- **Hibernate Mode:** `spring.jpa.hibernate.ddl-auto=validate` (no implicit schema mutation).

## Phase 1 Baseline Migration (Verified on MySQL 8.4)

`V1__init_baseline.sql` has been applied to local MySQL 8.4 (`bus_booking_db`) via `routevya_migrator` and creates:

| Table | Columns | Purpose |
| --- | --- | --- |
| `platform_metadata` | `meta_key` (PK), `meta_value`, `updated_at` | Verifies Flyway execution and tracks `schema_phase` and `data_mode` (`SAMPLE`) |

## Planned Phase 3 Domain Tables

See the full Phase 3 technical design (ER diagram, constraints, locking, and APIs) in [PHASE_3_DESIGN.md](PHASE_3_DESIGN.md).
