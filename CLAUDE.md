# Claude Guide

## Project Purpose

Housing Data is a Bazel-based monorepo for a housing market data application.
The target architecture is a containerized microservice system:

- a Collector ingestor service and Docker container that scrapes sold-property data and persists it in PostgreSQL
- a PostgreSQL container for durable storage
- a BFF container for frontend-facing APIs
- a frontend container that calls only the BFF
- future backend services, each in their own container

The current implementation is a working skeleton with this topology in place.
It proves the service shape, local build workflow, HTTP routing, collector entry
points, PostgreSQL persistence, frontend container boundary, and container packaging.

## Repo Structure

```text
.
├── backend/
│   ├── bff/
│   └── services/
│       └── collector-ingestor/
├── deploy/
│   ├── docker-compose.yml
│   └── postgres/init/
└── frontend/
```

## Build

Use Bazel `8.4.2`:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/bff:bff //backend/services/collector-ingestor:collector_ingestor
```

## Run

Collector ingestor:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/services/collector-ingestor:collector_ingestor
```

BFF:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/bff:bff
```

Docker Compose:

```bash
docker compose -f deploy/docker-compose.yml up
```

## Collector Notes

- The collector uses `COLLECTOR_*` environment variables.
- Keep logs, metrics, and naming focused on `collector`, not the upstream source name.
- The collector persists to PostgreSQL when `DATABASE_URL` is PostgreSQL JDBC.
- `COLLECTOR_START_PAGE` can resume a stopped scrape from a logged page.

## Editing Notes

- Prefer changing existing services in place.
- Keep the frontend boundary through the BFF.
- Do not make the frontend call backend services directly.
- Treat `SoldItemCollector` and `SoldItemRepository` as the main extension points for ingestion and persistence.
