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
| npm | `11.16.0` | Lockfile committed in `frontend/package-lock.json` |
| React / React Router | `19.x` / `7.x` | SPA mode |
| Vite / TypeScript / Tailwind CSS | `6.x` / `5.8.x` / `4.x` | `@tailwindcss/vite` CSS-first config |

## Local Windows PATH Notes

- **npm ordering fix:** During Phase 1 setup, `C:\Program Files\nodejs\` was placed ahead of `C:\Program Files\nodejs\node_modules\npm\bin\` in **User PATH** so `npm` resolves cleanly. Because Windows prepends **Machine PATH** ahead of User PATH, if a new shell still fails when running bare `npm`, run this once in an **Administrator PowerShell** to reorder Machine PATH safely without removing unrelated entries:

```powershell
$p = [Environment]::GetEnvironmentVariable('Path', 'Machine') -split ';' | Where-Object { $_ -ne '' -and $_.TrimEnd('\') -ine 'C:\Program Files\nodejs\node_modules\npm\bin' -and $_.TrimEnd('\') -ine 'C:\Program Files\nodejs' }
$new = @('C:\Program Files\nodejs\') + $p
[Environment]::SetEnvironmentVariable('Path', ($new -join ';'), 'Machine')
```

- **Java 11 coexistence:** Java 11 remains installed and untouched; `JAVA_HOME` points to JDK 17 and `C:\Program Files\Microsoft\jdk-17.0.18.8-hotspot\bin` precedes Java 11 in PATH.
- **GitHub CLI (`gh`):** Installed at `C:\Program Files\GitHub CLI\gh.exe` (`v2.108.0`). Run `gh auth login` in your own terminal before creating or pushing remote repositories.

## Step-by-Step Local Run

### 1. Create the local `.env` file

```powershell
Copy-Item .env.example .env
```

Edit `.env` and replace `<enter locally>` for `DB_PASSWORD`. Do **not** commit `.env`.

### 2. Ensure MySQL database exists

```sql
CREATE DATABASE IF NOT EXISTS bus_booking_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 3. Run the Backend API

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Check: `http://localhost:8080/api/v1/health` and Swagger UI at `http://localhost:8080/swagger-ui.html`.

### 4. Run the Frontend App

```powershell
cd frontend
npm install
npm run dev
```

Open: `http://localhost:5173`.
