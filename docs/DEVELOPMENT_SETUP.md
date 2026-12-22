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

### 1. Configure Local MySQL (`routevya_app`) & `.env`

Do **not** run the application as MySQL `root`. Run the interactive setup helper locally (masked password prompt, generates a random password for `routevya_app`, writes UTF-8-without-BOM `.env` without printing secrets):

```powershell
.\scripts\setup-local-mysql.ps1
```

Or copy `.env.example` to `.env` manually and fill `DB_USERNAME=routevya_app` and `DB_PASSWORD=<your local app password>`. Never commit `.env`.

### 2. Ensure MySQL database exists (manual fallback)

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
