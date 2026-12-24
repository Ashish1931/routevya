# Development Setup

## Selected Versions (Verified)

| Tool / Library | Version | Notes |
| --- | --- | --- |
| Java (JDK) | `17.0.18+8 LTS` (Microsoft OpenJDK) | Required baseline (`maven.compiler.release=17`) |
| Spring Boot | `4.2.1` | Actively supported OSS line, Java 17 compatible |
| Maven (system / wrapper) | `3.9.15` (via `backend/mvnw.cmd`) | Wrapper ensures consistent builds |
| MySQL | `8.4.0` Community Server | Local service `MySQL84` on port `3306` |
| Flyway | Managed by Spring Boot `4.2.1` | Plus `org.flywaydb:flyway-mysql` |
| SpringDoc OpenAPI | `3.0.3` | Compatible with Spring Boot 4.x |
| Node.js | `v24.18.0` | Local runtime |
| npm | `11.16.0` | Lockfile committed in `frontend/package-lock.json` (`routevya-web`) |
| React / React Router | `19.3.1` / `7.18.8` | SPA mode (`react-router-dom`) |
| Vite / `@vitejs/plugin-react` | `8.4.5` / `6.3.1` | Upgraded & verified with `npm ci` |
| TypeScript / Tailwind CSS | `7.1.2` / `4.3.5` | `@tailwindcss/vite` CSS-first config |
| Icons | `lucide-react 1.94.0` | MIT License |

## Local Windows PATH Notes (Verified)

- **npm ordering fix:** Both Machine PATH and User PATH no longer contain `C:\Program Files\nodejs\node_modules\npm\bin\`. `C:\Program Files\nodejs\` is now the first Node/npm entry, and bare `node --version` (`v24.18.0`) and `npm --version` (`11.16.0`) work in a fresh PowerShell session.
- **Java 11 coexistence:** Java 11 remains installed and untouched; `JAVA_HOME` points to JDK 17 and `C:\Program Files\Microsoft\jdk-17.0.18.8-hotspot\bin` precedes Java 11 in PATH.
- **GitHub CLI (`gh`):** Installed at `C:\Program Files\GitHub CLI\gh.exe` (`v2.108.0`), available directly as `gh` in fresh PowerShell sessions, and authenticated as **`Ashish1931`**.

## Step-by-Step Local Run

### 1. Configure Local MySQL (`routevya_app` + `routevya_migrator`) & `.env`

Do **not** run the application as MySQL `root`. Run the secure, idempotent setup script locally:

```powershell
.\scripts\setup-local-mysql.ps1
```

How it protects credentials:
- Prompts for your local `root` password via hidden `Read-Host -AsSecureString`.
- Writes credentials to a temporary MySQL option file (`--defaults-extra-file`) restricted via Windows ACL to your current user only, then zero-overwrites and deletes it in a `finally` block (never uses `MYSQL_PWD` and never passes passwords as CLI arguments).
- Creates `bus_booking_db` (`utf8mb4`), DML-only runtime user `routevya_app`@`127.0.0.1`, and Flyway DDL user `routevya_migrator`@`127.0.0.1`, storing their random passwords directly in Git-ignored `.env` (UTF-8 without BOM).
- Safe to rerun: existing account passwords are preserved unless you pass `-RotatePasswords` and type `YES`.

*(Alternative: if you prefer a persistent encrypted login path for manual admin CLI work, MySQL 8.4 also ships `mysql_config_editor.exe`.)*

### 2. Start & Verify Backend Against MySQL 8.4

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

For local demos with future sample schedules across `PNQ→BOM`, `BOM→PNQ`, `PNQ→GOI`, and `PNQ→BLR`, activate the `dev` profile (never enable `dev` in production):

```powershell
Set-Location .\backend
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

With `SPRING_PROFILES_ACTIVE=dev`, Flyway loads the static sample catalog (`db/seed/R__seed_dev_sample_data.sql`) and `DevSampleScheduleRefresher` (`app.sample-seed.refresh-enabled=true`, `days-ahead=3`) runs **once at application startup** to idempotently insert future `is_sample = TRUE` schedules using `Asia/Kolkata` service dates and UTC `DATETIME(3)` timestamps. There is no background scheduler; restart a long-running development instance to roll forward its future schedule window.

Verify (confirmed passing locally on 2026-12-23):
1. Flyway migrates `V1__init_baseline.sql` using `routevya_migrator` and creates `flyway_schema_history`.
2. `http://localhost:8080/api/v1/health` returns HTTP `200` with `status: "UP"`, `database.status: "UP"`, and `database.product: "MySQL"`.
3. No database credentials appear in responses or logs.

### 4. Run the Frontend App

```powershell
cd frontend
npm install
npm run dev
```

Open: `http://localhost:5173`.
