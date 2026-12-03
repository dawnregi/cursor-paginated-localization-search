# Plan — Cursor-Paginated Localization Search

Time cap: 4 hours. The ordering key and the stability guarantee were decided first (spec.md §3), because
every other choice (cursor contents, ingest semantics, tests) follows from them.

## 1. Milestones

| # | Milestone | Done when | Actual |
|---|---|---|---|
| M0 | Read brief, profile the data, write clarifying questions | Data facts measured (ties, back-dated inserts, unrelated CSVs) | 10:22–10:40 |
| M1 | Repo + spec draft | Ordering key and both guarantees written down before any code | 10:40–10:43 |
| M2 | Backend core | Search, cursor codec, ingest, uniform JSON errors; checked with curl | 10:43–11:10 |
| M3 | Backend tests | Mid-iteration insert/update tests pass against the real data files | 11:10–11:14 |
| M4 | Frontend | Filters, table, Load more, error/empty states, component tests | 11:14–11:18, refined to 12:07 |
| M5 | Docker | Multi-stage image, compose with read-only data, test profiles | 11:41–11:49 |
| M6 | Docs | README, plan, spec updated to match the code, ai-log | 12:14–12:25 |
| M7 | Hardening | Lombok; `docker compose up` verified from a fresh clone, incl. both test profiles | 12:25–12:45 |

Detours (recorded honestly): ~25 min on an IntelliJ import failure (Maven 3.10 wrapper incompatible with
IntelliJ's importer, see ai-log.md); ~30 min on structure changes requested during review (layered packages,
`Service`/`ServiceImpl`, frontend folders, pnpm, Tailwind); ~10 min installing Docker and working around this
machine's Docker DNS (no IPv4 records) for the test containers.

Dependencies were kept deliberately small. Lombok is used for constructor injection and loggers only (records
need nothing from it). ModelMapper, JPA, messaging and cloud SDKs were considered and left out because the brief
does not need them; see ai-log.md, Step 12.

## 2. Data model

```
Message (API + storage)                     Internal only
--------------------------------------      -------------------------------
id          string  unique, upsert key      seq   long  ordering key,
tenant      string  filter, immutable              assigned on first insert,
locale      string  filter, immutable              never changes
module      string  filter, immutable
code        string  immutable
message     string  mutable
created_at  ISO-8601 string, kept from first insert
updated_at  ISO-8601 string, ≥ created_at
```

In-memory store (`InMemoryMessageRepository`):
- `TreeMap<Long seq, Message>` for ordered range scans (`tailMap(afterSeq)`),
- `HashMap<String id, Long seq>` for upserts,
- one `ReentrantReadWriteLock`: `seq` is assigned under the write lock, so seq order = visibility order.

Startup: rows sorted by `(created_at, id)` and given `seq = 1..5000`, so the initial order is chronological
with a deterministic tiebreak.

**At 50M rows** (details in spec.md §3.6): Postgres table with `seq bigint generated always as identity`,
index `(tenant, locale, module, seq)` plus single-column variants or `(seq)` for partial filters; every page is
an index range scan. The guarantee then needs a visibility watermark, because sequences are not commit-ordered.

## 3. API sketch

```
GET  /api/messages?tenant=&locale=&module=&limit=&cursor=
     200 { items: Message[], next_cursor: string|null, limit: int }
     400 invalid_cursor | invalid_limit | invalid_parameter | unsupported_parameter

POST /api/messages            body: Message
     201 created | 200 updated
     400 validation_failed | malformed_json   409 immutable_field | stale_update   415 unsupported_media_type

GET  /api/facets              200 { tenants: [], locales: [], modules: [] }
```

Cursor = base64url(AES-256-GCM(version | store generation | last seq | filter fingerprint)). Full rules in spec.md §4.

Backend layout: `controller` (HTTP only) → `service` (`MessageService` / `impl.MessageServiceImpl`: limits,
cursor, timestamps) → `repository` (`MessageRepository` / `impl.InMemoryMessageRepository`), plus
`pagination.CursorCodec`, `dto`, `model`, `exception.GlobalExceptionHandler`, `bootstrap.DataLoader`.

Frontend layout: `api/` (fetch wrapper, endpoints) · `hooks/useMessageSearch` (filters, cursor, abort of stale
requests) · `components/<Name>/` · `constants/`.

## 4. Test strategy

The guarantee is a claim about behaviour under concurrent change, so it is tested **through the HTTP API with
the real data files**, not only at unit level.

| Level | What | Where |
|---|---|---|
| Stability (the core) | Insert all 50 rows of `mid-iteration-inserts.jsonl` after page 1 → every row exactly once, including the 25 back-dated; filtered variant; inserts between every page; insert after the last page is not seen; updates behind/ahead of the cursor never duplicate or vanish; concurrent writer thread | `PaginationStabilityTest` (6) |
| Correctness | Full iteration equals a brute-force filter over the file, 7 filter combinations, odd page size (37) | `MessageApiTest` |
| Cursor security | Every single-byte flip rejected; truncation, garbage, other key, other filters, earlier store generation → `InvalidCursorException`; token does not reveal seq or filters | `CursorCodecTest` (10) |
| API contract | Limit bounds, offset and repeated parameters rejected, all cursor errors (incl. pre-restart cursors) are 400 JSON (never 500), ingest 201/200/409/400/415, stale updates rejected, timestamps normalised, padded key fields rejected | `MessageApiTest` (41) |
| Store rules | Ties, update keeps position, back-dated insert goes last, full last page has no cursor, older update rejected, new generation per instance | `InMemoryMessageRepositoryTest` (8) |
| UI | Load more sends cursor and appends; filter change resets; rejected cursor shows error + restart; empty state; API client query building and error mapping | Vitest + Testing Library (12) |
| Manual | Packaged jar run like the container; README curl one-liner during paging → 5,050 unique rows | Recorded in ai-log.md |

Each stability test gets a fresh Spring context (`@DirtiesContext`) so writes never leak between tests.

## 5. What I cut (and why)

- **Persistence** — in-memory per the brief; restart reloads the file and drops ingested rows.
- **Free-text search on `message`** — not asked for; would need an index to stay keyset-friendly.
- **Ingest form in the UI** — the brief specifies the UI as filters + table + Load more and ingest via curl.
- **Cursor expiry and key rotation** — documented as out of scope.
- **Delete** — not asked for; its interaction with the guarantee is undefined.
- **End-to-end browser test** (Playwright) — covered instead by component tests plus a manual run.
- **Container healthcheck** — the JRE image has no curl; `docker compose up` was instead verified end to end
  from a fresh clone: build, startup, UI, tampered cursor (400), read-only data mount, the README ingest
  one-liner while paging (5,050 unique rows; filtered `tenant=ng`: 1,296), and both test profiles.

## 6. With one more day

1. **Postgres repository** behind the existing `MessageRepository` interface, with the keyset index and a
   commit-order watermark; rerun the same stability tests against it (Testcontainers).
2. **Snapshot mode** as an option: cursor carries the high-water `seq` at iteration start, for exports that
   want a consistent view.
3. **Cursor expiry + key rotation** (key id in the token, accept previous key for a grace period).
4. **Bulk ingest** endpoint (`POST /api/messages:batch`, NDJSON) and a small ingest panel in the UI.
5. **Playwright test** for the full reviewer flow: page in the browser, ingest, keep paging.
6. **Load test** of deep pagination vs offset to show constant per-page cost.
