# BondX — High-Precision Bond Pricing Engine

BondX is a modular fixed-income analytics and bond pricing system built with Java 21, Spring Boot, Maven, React, Vite, and TypeScript.

## Repository Structure

```text
bond-pricing-engine/
├── backend/       # Spring Boot Maven application (com.bondx)
├── frontend/      # React + Vite + TypeScript client
├── .gitignore
└── README.md
```

## Prerequisites

- Java JDK 21
- Apache Maven (or the included Maven Wrapper `mvnw.cmd` / `./mvnw` inside `backend/`)
- PostgreSQL 17 (required for live backend persistence; see [PostgreSQL & Flyway Migration Guide](docs/postgresql-and-migrations.md))
- Node.js LTS & npm

## Running the Backend

Automated tests run under the isolated `test` profile (H2 in-memory, no live PostgreSQL required). Running the application directly requires PostgreSQL credentials in PowerShell:

```powershell
$env:BONDX_DB_URL = "jdbc:postgresql://localhost:5432/bondx_db"
$env:BONDX_DB_USERNAME = "postgres"
$env:BONDX_DB_PASSWORD = "<your-local-postgres-password>"
cd backend
.\mvnw.cmd clean test
.\mvnw.cmd spring-boot:run
```

On macOS/Linux:

```bash
cd backend
./mvnw clean test
./mvnw spring-boot:run
```

Verify the health endpoint once running:

```powershell
curl http://localhost:8080/api/v1/health
```

Expected response:

```json
{
  "status": "UP",
  "application": "bond-pricing-engine"
}
```

## Running the Frontend

From the `frontend/` directory:

```powershell
cd frontend
npm install
npm run build
npm run dev
```

- Copy `frontend/.env.example` to `frontend/.env` if you need to override the backend URL (`VITE_API_BASE_URL=http://localhost:8080`).
- Development server runs at `http://localhost:5173`.
