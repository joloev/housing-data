# Agent Guide

## Project Purpose

Housing Data is a Bazel-based monorepo for building a housing market data
application. The long-term goal is to collect Swedish sold-property data, store
it, and expose it through backend APIs that a frontend can use for exploration
and analysis.

The target architecture is a containerized microservice system. The Collector
service is its own backend service and Docker container; it scrapes sold-property
data from the upstream source and persists all collected data into PostgreSQL. PostgreSQL runs
in its own database container. Each BFF runs in its own container, the frontend
runs in its own container, and every future backend service should also have a
separate service boundary and container.

The current project is a working backend skeleton with this topology in place.
It proves the service shape, local build workflow, HTTP routing, scraper entry
points, PostgreSQL persistence boundary, frontend container boundary, and
container packaging.

## How The Project Solves It

The system is split into service responsibilities:

- The Collector ingestor owns sold-property scraping, ingestion, and persisted data
  access.
- The BFF owns the frontend-facing API and hides backend service details from
  future frontend clients.
- PostgreSQL owns durable storage and should remain isolated from application
  runtime containers.
- Docker Compose provides a local stack where each runtime responsibility has
  its own container: PostgreSQL, the Collector ingestor, each BFF, the frontend, and
  any future backend service.
- Bazel owns builds, runnable binaries, and container image tarball targets.

The ingestor uses PostgreSQL when `DATABASE_URL` is a PostgreSQL JDBC URL. It
falls back to an in-memory repository only for local runs where no database is
configured.

## Repository Structure

```text
.
├── AGENTS.md
├── README.md
├── MODULE.bazel
├── .bazelrc
├── backend/
│   ├── BUILD.bazel
│   ├── bff/
│   │   ├── BUILD.bazel
│   │   └── src/main/java/com/housingdata/bff/
│   └── services/
│       └── collector-ingestor/
│           ├── BUILD.bazel
│           └── src/main/java/com/housingdata/collector/
├── deploy/
│   ├── docker-compose.yml
│   └── postgres/
│       └── init/
└── frontend/
    ├── Dockerfile
    ├── nginx.conf
    ├── public/
    └── README.md
```

Key areas:

- `backend/bff`: Java backend-for-frontend service. It exposes the public API
  intended for frontend clients.
- `backend/services/collector-ingestor`: Java backend service for sold-property
  scraping, ingestion, and storage access.
- `deploy`: local Docker Compose orchestration. Keep each service in a separate
  container.
- `frontend`: static frontend container placeholder. It proxies `/api/*` to the
  BFF and must not call lower-level backend services directly.

## Bazel Version

Use Bazel `8.4.2` for this project.

With Bazelisk, prefix commands with:

```bash
USE_BAZEL_VERSION=8.4.2
```

or create a local `.bazelversion` file containing:

```text
8.4.2
```

## Build

Build the runnable Java services:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/bff:bff //backend/services/collector-ingestor:collector_ingestor
```

Build all backend targets, including container-related targets:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/...
```

## Run Locally With Bazel

Start the Collector ingestor:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/services/collector-ingestor:collector_ingestor
```

Start the BFF in a separate terminal:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/bff:bff
```

Default local ports:

- Collector ingestor: `http://localhost:8081`
- BFF: `http://localhost:8080`

Useful checks:

```bash
curl http://localhost:8081/health
curl http://localhost:8080/health
curl http://localhost:8080/api/sold-items
```

The BFF defaults to `COLLECTOR_SERVICE_URL=http://localhost:8081`, so start the
ingestor before calling BFF endpoints that depend on sold-item data.

## Run With Docker Compose

Build and load the local service images:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/services/collector-ingestor:collector_ingestor_image_tarball
USE_BAZEL_VERSION=8.4.2 bazel run //backend/bff:bff_image_tarball
```

Start the stack:

```bash
docker compose -f deploy/docker-compose.yml up
```

Stop the stack:

```bash
docker compose -f deploy/docker-compose.yml down
```

Remove the local PostgreSQL volume too:

```bash
docker compose -f deploy/docker-compose.yml down -v
```

## Service API Summary

BFF:

- `GET /health`
- `GET /api/sold-items`
- Environment: `PORT`, `COLLECTOR_SERVICE_URL`

Collector ingestor:

- `GET /health`
- `GET /sold-items`
- `POST /ingest`
- Environment: `PORT`, `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`,
  `COLLECTOR_SOURCE_URL`, `COLLECTOR_MIN_SOLD_DATE`, `COLLECTOR_START_PAGE`,
  `COLLECTOR_MAX_PAGES`, `COLLECTOR_PAGE_DELAY_MILLIS`,
  `COLLECTOR_PAGE_DELAY_MIN_MILLIS`, `COLLECTOR_PAGE_DELAY_MAX_MILLIS`,
  `COLLECTOR_DETAIL_DELAY_MILLIS`, `COLLECTOR_DETAIL_DELAY_MIN_MILLIS`,
  `COLLECTOR_DETAIL_DELAY_MAX_MILLIS`

## Development Notes For Agents

- Prefer changing existing Java services in place before adding new modules.
- Preserve the microservice boundary: one database container, one scraper
  container, one container per BFF, one frontend container, and one separate
  container per future backend service.
- Keep the frontend boundary through the BFF.
- Do not make the frontend call `backend/services/*` directly.
- Treat `SoldItemCollector` and `SoldItemRepository` as the main extension
  points for real ingestion and persistence.
- The Docker Compose path should persist ingestor data in PostgreSQL; in-memory
  storage is only a no-database fallback.
- Keep long Collector scrapes observable and tolerant: log page/item progress, skip
  isolated detail-page failures, use request delays, and use `COLLECTOR_START_PAGE`
  when resuming from a page shown in the logs.
- Health endpoints are process checks; use API endpoints for behavior checks.
