# Housing Data

Housing Data is a Bazel-based monorepo for experimenting with Swedish housing
market data. The backend is split into small Java services:

- a BFF service that exposes API endpoints for future frontend clients
- a Collector ingestor service that owns sold-property ingestion and data access

The current implementation is a local skeleton. It has working HTTP services,
health checks, PostgreSQL-backed sold-item data, a Collector sold-items scraper, a
frontend container placeholder, and container targets.

Development is expected to happen on feature branches, with pull requests used
for review and merging into `main`.

## Repository Structure

```text
.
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

### `backend/bff`

Java backend-for-frontend service. Frontend clients should call this service
instead of calling lower-level backend data services directly.

Default port: `8080`

Endpoints:

- `GET /health`
- `GET /api/sold-items`

Environment:

- `PORT`, default `8080`
- `COLLECTOR_SERVICE_URL`, default `http://localhost:8081`

### `backend/services/collector-ingestor`

Java service intended to ingest sold-property data from Collector and expose it to
other backend services. It uses PostgreSQL when `DATABASE_URL` points at a
PostgreSQL JDBC URL and scrapes Collector's sold-item search pages.

Default port: `8081`

Endpoints:

- `GET /health`
- `GET /sold-items`
- `POST /ingest`

Environment:

- `PORT`, default `8081`
- `DATABASE_URL`, PostgreSQL JDBC URL
- `DATABASE_USER`, PostgreSQL username
- `DATABASE_PASSWORD`, PostgreSQL password
- `COLLECTOR_SOURCE_URL`, default upstream sold-price search URL
- `COLLECTOR_MIN_SOLD_DATE`, default `2023-01-01`
- `COLLECTOR_START_PAGE`, default `1`
- `COLLECTOR_MAX_PAGES`, default `1200`
- `COLLECTOR_PAGE_DELAY_MILLIS`, fixed page delay fallback, default `2000`
- `COLLECTOR_PAGE_DELAY_MIN_MILLIS` / `COLLECTOR_PAGE_DELAY_MAX_MILLIS`, optional randomized page delay range; Compose uses `2500`-`3000`
- `COLLECTOR_DETAIL_DELAY_MILLIS`, fixed detail delay fallback, default `750`
- `COLLECTOR_DETAIL_DELAY_MIN_MILLIS` / `COLLECTOR_DETAIL_DELAY_MAX_MILLIS`, optional randomized detail delay range; Compose uses `2500`-`3000`

### `deploy`

Local orchestration files. The Docker Compose file starts PostgreSQL, the Collector
ingestor, and the BFF, assuming the service images have already been built and
loaded locally.

### `frontend`

Static frontend container placeholder. It is served by Nginx and proxies
`/api/*` requests to the BFF. The intended frontend contract is to call the BFF
only.

## Prerequisites

- Bazelisk, or Bazel 8.4.2
- JDK 21
- Docker, only if you want to build/load container images or run Docker Compose

This project currently works with Bazel `8.4.2`. If you use Bazelisk, either set
the version per command:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/bff:bff //backend/services/collector-ingestor:collector_ingestor
```

or create a local `.bazelversion` file containing:

```text
8.4.2
```

## Build

Build the runnable Java service binaries:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/bff:bff //backend/services/collector-ingestor:collector_ingestor
```

The broader backend pattern also includes container image targets:

```bash
USE_BAZEL_VERSION=8.4.2 bazel build //backend/...
```

## Run Locally With Bazel

Start the Collector ingestor in one terminal:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/services/collector-ingestor:collector_ingestor
```

Start the BFF in another terminal:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/bff:bff
```

The BFF defaults to `COLLECTOR_SERVICE_URL=http://localhost:8081`, so the ingestor
should be running before calling BFF endpoints that need sold-item data.

Check that both services are alive:

```bash
curl http://localhost:8081/health
curl http://localhost:8080/health
```

Fetch sold items through the public BFF API:

```bash
curl http://localhost:8080/api/sold-items
```

You can also call the ingestor directly while developing it:

```bash
curl http://localhost:8081/sold-items
curl -X POST http://localhost:8081/ingest
```

The default ingest scrapes the upstream paginated sold-price search for apartments in
Innanför tullarna and keeps results sold on or after `2023-01-01`. The search is
sorted newest first, so ingestion stops when it reaches older rows.
The scraper logs page/item progress, skips individual detail-page failures, and
uses separate fixed or randomized delays between search pages and detail pages.
If a long scrape stops, use the last completed page in the logs and restart with
`COLLECTOR_START_PAGE` set to that page or the next page. Duplicate rows are ignored
by `external_id`.

## Run With Docker Compose

Build and load the service images into Docker:

```bash
USE_BAZEL_VERSION=8.4.2 bazel run //backend/services/collector-ingestor:collector_ingestor_image_tarball
USE_BAZEL_VERSION=8.4.2 bazel run //backend/bff:bff_image_tarball
```

Start the local stack:

```bash
docker compose -f deploy/docker-compose.yml up
```

This starts:

- PostgreSQL on `localhost:5432`
- Collector ingestor on `localhost:8081`
- BFF on `localhost:8080`
- Frontend on `localhost:3000`

Stop the stack with:

```bash
docker compose -f deploy/docker-compose.yml down
```

To remove the local PostgreSQL volume too:

```bash
docker compose -f deploy/docker-compose.yml down -v
```

## Development Notes

- `GET /health` endpoints are lightweight process checks for local debugging and
  future container orchestration.
- `GET /api/sold-items` is the frontend-facing endpoint and goes through the
  BFF.
- `GET /sold-items` is the ingestor-owned backend endpoint.
- Docker Compose persists ingestor data in PostgreSQL. The ingestor only falls
  back to in-memory storage when no PostgreSQL `DATABASE_URL` is configured.
- Keep runtime responsibilities split across containers: PostgreSQL, Collector
  ingestor, each BFF, frontend, and any future backend service.
