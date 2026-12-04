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
npm test
npm run build
npm run dev
```

- Copy `frontend/.env.example` to `frontend/.env` to configure `VITE_API_BASE_URL` (defaults to `http://localhost:8080`).
- Development server runs at `http://localhost:5173`.
- Type-checking only: `npm run typecheck` (`tsc --noEmit`).
- Production preview of built bundle: `npm run preview`.

### Main Frontend Features (`frontend/src`)

- **Dashboard (`#/dashboard`):** Live backend health status (`/api/v1/health`), catalog bond & market-data snapshot totals, recent snapshots table, live session execution log, and quick navigation.
- **Bond Catalog (`#/bonds`):** Paginated bond search with currency/issuer filters, detail inspector, create bond form, and confirmation-guarded bond term updates.
- **Market Data (`#/market-data`):** Dual multipart CSV file upload and JSON CSV content import, snapshot browser, SHA-256 content hashes, observation inspector, and per-row backend CSV error reporting.
- **Bond Valuation (`#/pricing`):** Catalog bond + direct yield or snapshot observation valuation, distinct Clean Price, Accrued Interest, Dirty Price cards, cash-flow present-value contribution SVG chart, and full unrounded trace table.
- **Yield Sensitivity (`#/sensitivity`):** Analytical Macaulay duration, modified duration, DV01, convexity, and metric comparison chart.
- **Price Elasticity (`#/elasticity`):** Constant-elasticity demand calculator supporting both explicit proposed price (`P`) and valuation-derived dirty price modes, regime classification (`ELASTIC` / `UNIT_ELASTIC` / `INELASTIC`), and percentage change outputs.
- **Batch Valuation (`#/batches`):** Multi-item `PARALLEL` / `SEQUENTIAL` batch builder preserving original input order with isolated per-item `SUCCESS` / `FAILURE` diagnostics and expandable trace inspection.

### Frontend Dependencies (`frontend/package.json`)

- **Runtime:** `react` (`19.3.1`), `react-dom` (`19.3.1`), `axios` (`1.22.0`)
- **Tooling & Testing (`devDependencies`):** `vite` (`8.4.1`), `@vitejs/plugin-react` (`6.3.1`), `typescript` (`7.0.2`), `vitest` (`5.1.2`), `@testing-library/react` (`16.3.3`), `@testing-library/jest-dom` (`8.0.0`), `@testing-library/user-event` (`14.6.14`), `jsdom` (`31.0.1`), `@types/react` (`19.3.3`), `@types/react-dom` (`19.3.0`)
