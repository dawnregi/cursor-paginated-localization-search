# Cursor-Paginated Localization Search

A message browser over `data/messages.jsonl`: a Spring Boot API with **opaque, tamper-evident keyset
cursors**, an ingest endpoint, and a React UI with filters and "Load more".

- **What it guarantees when rows change mid-iteration:** [spec.md §3](spec.md#3-ordering-key-and-the-stability-guarantee)
- **How it was planned and built:** [plan.md](plan.md) · **AI usage:** [ai-log.md](ai-log.md)

## Run

```bash
docker compose up
```

Then open **http://localhost:8080**. The first build takes a few minutes (it downloads Node and Maven
dependencies); the dataset is loaded at startup from `./data` (mounted read-only).

That is the only command needed. Port 8080 must be free.

## Run the tests

One command runs every test (66 backend JUnit + 14 frontend Vitest), needs only Docker, and exits non-zero
if any test fails:

```bash
docker compose --profile test up --abort-on-container-failure backend-tests frontend-tests
```

One suite at a time:

```bash
docker compose --profile test run --rm backend-tests
docker compose --profile test run --rm frontend-tests
```

Or with local toolchains (Java 21, Node 22 + pnpm):

```bash
cd backend && ./mvnw test
cd frontend && pnpm install && pnpm test
```

The test that inserts rows mid-iteration and asserts the guarantee is
`backend/src/test/java/com/example/locsearch/controller/PaginationStabilityTest.java`.

## Ingest the mid-iteration rows (while paging)

Page a few times in the UI (or the API), then run from the repo root:

```bash
while IFS= read -r l; do curl -s -X POST localhost:8080/api/messages -H 'Content-Type: application/json' -d "$l"; echo; done < data/mid-iteration-inserts.jsonl
```

Keep paging: each matching inserted row appears exactly once, at the end of the iteration (including the
back-dated ones). See [spec.md §3](spec.md#3-ordering-key-and-the-stability-guarantee) for why.

## API

### `GET /api/messages` — search

| Parameter | Required | Notes |
|---|---|---|
| `tenant`, `locale`, `module` | no | Exact match; combinable; empty = any |
| `limit` | no | 1–200, default 50 |
| `cursor` | no | The previous response's `next_cursor`. Omit for the first page |

Any other parameter (e.g. `offset`, `page`) is rejected: pagination is cursor-only.

```bash
curl 'localhost:8080/api/messages?tenant=pb&locale=en_IN&limit=2'
```

```json
{
  "items": [
    { "id": "msg-004375", "tenant": "pb", "locale": "en_IN", "module": "dashboard",
      "code": "DASHBOARD_QUANTITY_4375", "message": "Facility balance ...",
      "created_at": "2026-06-01T11:40:56.000Z", "updated_at": "2026-06-01T11:40:56.000Z" },
    { "id": "msg-001537", "...": "..." }
  ],
  "next_cursor": "PCZutFM3vr-ImlVq8zjGwq5MzfMic2r5p2UrX3Dc_U3kjwK4ZulD1v6N1uu8BLh2Ui9jYqo",
  "limit": 2
}
```

`next_cursor` is `null` on the last page. A cursor only works with the same filters it was issued for, and
only until the server restarts (the store is in memory); after that, start a new search.

### `POST /api/messages` — ingest (create or update)

Body: one message, same fields as the dataset (all required). Timestamps may use any ISO-8601 offset; they
are stored as UTC with millisecond precision (`2026-07-01T00:00:00.000Z`).

```bash
curl -X POST localhost:8080/api/messages -H 'Content-Type: application/json' -d '{
  "id": "msg-demo-1", "tenant": "pb", "locale": "en_IN", "module": "pgr", "code": "PGR_DEMO",
  "message": "Hello", "created_at": "2026-07-01T00:00:00.000Z", "updated_at": "2026-07-01T00:00:00.000Z"}'
```

| Result | Status |
|---|---|
| New `id` → created (ordered after every existing row) | `201` |
| Known `id` → updated (`message`, `updated_at`; keeps its position and `created_at`) | `200` |
| Update tries to change `tenant`, `locale`, `module` or `code` | `409 immutable_field` |
| Update with an `updated_at` older than the stored one (out of order) | `409 stale_update` |
| Missing field, bad timestamp, `updated_at` < `created_at`, key field with surrounding spaces | `400 validation_failed` |

### `GET /api/facets`

Distinct `tenants`, `locales`, `modules` (used by the UI dropdowns).

### Errors

Always JSON: `{"error": "<code>", "message": "<text>"}`.

| Code | Status | When |
|---|---|---|
| `invalid_cursor` | 400 | Cursor modified, truncated, garbage, from another key, reused with different filters, or issued before a server restart |
| `invalid_limit` / `invalid_parameter` | 400 | `limit` out of range / `limit` not a number, or a parameter given twice |
| `unsupported_parameter` | 400 | Unknown query parameter such as `offset` |
| `validation_failed` / `malformed_json` | 400 | Bad ingest body |
| `immutable_field` | 409 | Update changes a filter field |
| `stale_update` | 409 | Update is older than the stored version |
| `unsupported_media_type` | 415 | Ingest without `Content-Type: application/json` |

## Project layout

```
backend/    Spring Boot 4 (Java 21, Lombok): controller → service → repository, cursor codec, tests
frontend/   React 19 + Vite + Tailwind (pnpm): api/, hooks/, components/, tests
data/       Provided dataset, unmodified
Dockerfile  Multi-stage: build UI → bundle into the Spring Boot jar → JRE image
```

## Local development (without Docker)

```bash
cd backend && CURSOR_SECRET=dev ./mvnw spring-boot:run   # API on :8080
cd frontend && pnpm install && pnpm dev                  # UI on :5173, proxies /api to :8080
```

`CURSOR_SECRET` is required (it keys cursor encryption); Docker Compose sets a default.

## Troubleshooting

- **`port is already allocated` / UI shows `502`:** something else is on port 8080 (e.g. a backend started
  with `./mvnw spring-boot:run`). Stop it, or stop `docker compose` before running the backend locally.
  A `502` in the dev UI means Vite is running but the backend on :8080 is not.
- **Test containers cannot download dependencies** (`Network is unreachable` from Maven): Docker Desktop's DNS
  is returning no IPv4 records on that network. Set `"dns": ["1.1.1.1", "8.8.8.8"]` under
  Docker Desktop → Settings → Docker Engine and restart Docker.
- **IntelliJ reports "JVM target 5":** the Maven import did not run. Use Maven → *Reload All Maven Projects*;
  the wrapper is pinned to Maven 3.9.11 because IntelliJ's importer fails with Maven 3.10.
