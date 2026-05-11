# Frontend Container

Placeholder for the future frontend application. The current container serves a
static page through Nginx and proxies `/api/*` requests to the BFF container.

Expected role:

- Make HTTP requests to the BFF.
- Do not call backend data services directly.

Local Docker Compose exposes this container on `http://localhost:3000`.
