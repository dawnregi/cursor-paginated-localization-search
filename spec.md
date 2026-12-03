# Spec — Cursor-Paginated Localization Search

## 1. The problem in my words

A localization service holds translated UI messages for several tenants and locales. Other services
read it with large list queries, page by page, while new messages are being added and existing ones
edited. If pagination is naive, a client paging through the data can see the same row twice, or
silently skip rows, because the data moved underneath it.

I am building a small message browser over the provided dataset:

- a backend that loads `data/messages.jsonl` (5,000 rows) at startup,
- a search API filtered by `tenant`, `locale`, `module`, paginated with an **opaque, tamper-evident,
  keyset cursor** (no offset/limit),
- an ingest API that creates or updates a message, so rows can change while someone is paging,
- a thin React UI with filter dropdowns, a results table and a "Load more" button,
- a precise statement (section 3) of what a pager is guaranteed to see when rows are inserted or
  updated mid-iteration, and a test that proves it.

## 2. What the data told me (measured, not assumed)

| Observation | Consequence |
|---|---|
| 5,000 rows, unique `id`, no nulls, one schema | Load as-is, no cleaning |
| Only 3,153 distinct `created_at`; up to 6 rows share one value | `created_at` alone is not a valid keyset key; it needs a unique tiebreaker |
| 613 rows have `updated_at` > `created_at` (some months later) | `updated_at` ordering would move rows when they're edited |
| Inserts file: 50 rows, **25 with `created_at` inside the existing range**, 25 after it | Under `created_at` ordering, back-dated inserts land *behind* an active cursor |
| Inserts don't collide with existing `id` or `(tenant, locale, module, code)` | All 50 are genuine creates |

## 3. Ordering key and the stability guarantee

### 3.1 Choice: a server-assigned, monotonically increasing sequence number (`seq`)

- At startup, preloaded rows are sorted by `(created_at, id)` and given `seq = 1..5000` in that order,
  so the initial browse order is chronological with a deterministic tiebreak.
- Every **new** row ingested later gets `seq = max + 1`. Assignment happens under the store's write lock,
  so `seq` order equals commit (visibility) order.
- An **update** to an existing row keeps its `seq`. A row never changes position.
- The cursor holds the `seq` of the last row returned. The next page is
  "rows matching the filter with `seq > cursor.seq`, ordered by `seq`, first `limit`".

### 3.2 What a pager is guaranteed — rows INSERTED after iteration began

| Question | Answer |
|---|---|
| Will the pager see them? | **Yes**, if the row matches the pager's filters and is inserted before the pager fetches its final page (the page that returns `nextCursor = null`). |
| Can it see one twice? | **No.** Each row has one `seq`; each page returns strictly increasing `seq` above the cursor. |
| Can it miss one? | Only if it is inserted **after** the pager has received its last page. That is the end of the iteration, not a gap. |
| Where do they appear? | At the **end**, in ingest order, regardless of their `created_at`. A back-dated insert (e.g. `created_at` in July) shows up after rows from August. This is the price of the guarantee. |

**Why:** new rows always get a `seq` larger than any existing row, so larger than any cursor already handed out.
They can only land *ahead* of an active pager, never behind it.

### 3.3 What a pager is guaranteed — rows UPDATED after iteration began

| Question | Answer |
|---|---|
| Can an update make a row appear twice? | **No.** The row keeps its `seq`, so it is either behind the cursor (already returned) or ahead of it (returned once, later). |
| Can an update make a row vanish? | **No**, because the fields used for filtering (`tenant`, `locale`, `module`) cannot be changed by an update (409 Conflict). The row stays in every filter it was in. |
| Which version does the pager see? | Whichever version was current when **that page** was read. If the row was already returned, the pager keeps the old text and is not told about the change. If it is still ahead, the pager sees the new text. |
| Can an older update overwrite a newer one? | **No.** An update whose `updated_at` is older than the stored one is rejected (409 `stale_update`), so out-of-order delivery cannot roll text back. An equal `updated_at` is accepted as a replay. |

**Why:** the ordering key is independent of every mutable field. `updated_at` ordering was rejected
precisely because an update would move the row across the cursor (duplicate if it moves forward, skip
if it moves backward).

### 3.4 What I explicitly do NOT guarantee

- **No snapshot / point-in-time view.** One iteration can contain rows read at different moments.
  The set of rows returned is "everything that existed at start, plus inserts that arrived in time",
  not a consistent snapshot.
- **Results are not sorted by `created_at` once inserts arrive.** Order is `seq` (ingest order).
- **Deletes** are not supported, so their behaviour is not defined.
- Guarantees hold for **one process with an in-memory store**. See 3.6 for what breaks at scale.

### 3.5 Alternatives considered

| Key | Inserts mid-iteration | Updates mid-iteration | Verdict |
|---|---|---|---|
| `(updated_at, id)` | Seen if newer than cursor | Row moves: can be **seen twice** (moved ahead) or **skipped** (moved behind) | Rejected |
| `(created_at, id)` | Never twice; **back-dated inserts are missed** (25 of 50 in the test file) | Stable (`created_at` immutable) | Acceptable and simpler, but weaker for inserts |
| Snapshot (`seq ≤ high-water mark at start`) | **Never** seen (excluded by design) | Stable | Good for exports; wrong for "poll for new rows" |
| **`seq`** | **Never twice, never missed** (before the last page) | Stable | **Chosen** |

### 3.6 At 50M rows

- Store in Postgres; `seq` becomes a `bigint` identity column. Query:
  `WHERE tenant=? AND locale=? AND module=? AND seq > ? ORDER BY seq LIMIT ?` with an index on
  `(tenant, locale, module, seq)` (and partial-filter variants, or `(seq)` alone for unfiltered scans).
  Every page is an index range scan; cost doesn't grow with depth, unlike `OFFSET`.
- **The guarantee weakens:** sequence values are handed out at insert time but become visible at
  commit time. Transaction A takes `seq=100`, B takes `seq=101` and commits first; a pager reads 101,
  moves its cursor past 100, then A commits: **row 100 is missed.** Fixes: only serve rows below a
  "safe" watermark (lowest in-flight `seq`), apply a small read lag, or order by commit LSN /
  transaction id via logical replication.
- Store-level updates are unchanged (key is immutable).

## 4. Cursor

- Contents (internal only, 33 bytes): `version (1) | store generation (8) | last seq (8) | first 16 bytes of SHA-256(tenant|locale|module)`.
- Encrypted with **AES-256-GCM** (random 96-bit IV per cursor) and base64url-encoded as `iv | ciphertext | tag`.
  The same position never yields the same token twice.
  - **Opaque:** ciphertext, so a client cannot read `seq` or filters out of it.
  - **Tamper-evident:** GCM's authentication tag fails on any modified byte.
- The key comes from the `CURSOR_SECRET` environment variable (set in `docker-compose.yml`).
- A cursor is **bound to one lifetime of the store** (the *generation*, random per server start). The
  in-memory store drops ingested rows and re-numbers new ones after a restart, so an old position would
  silently skip rows; instead, a cursor from before a restart is rejected with 400 and the client starts a new
  search. A durable store would keep a constant generation and its cursors would survive restarts.
- A cursor is **bound to its filters**. Reusing it with different `tenant/locale/module` is rejected,
  because silently applying an old position to a new filter would return a wrong page.
- Any invalid cursor (bad base64, wrong length, modified, wrong key, wrong version, other filters,
  issued before a restart, whitespace) returns **`400 {"error":"invalid_cursor", "message": ...}`**, never a 500 and never a page.
  An absent or empty `cursor` means "first page".
- Page size is not bound into the cursor; a client may change `limit` between pages.
- The response field is `next_cursor`; it is `null` on the last page. A page is "last" only when no further
  matching row exists, so a full final page still returns `null` rather than a cursor to an empty page.

## 5. Assumptions and decisions

The open questions behind A3, A4, A5, A8 and the cursor lifetime (A11) were sent to the team as one batch of
clarifying questions on 2026-12-03, each with the assumption below. I continued on these assumptions; any answer
that differs will be recorded here with the resulting change.

| # | Ambiguity | Decision | Reason |
|---|---|---|---|
| A1 | Page size | `limit` default 50, allowed 1–200; outside that range returns **400** (not clamped) | A bounded parameter; failing loudly beats silently returning a different size |
| A2 | `offset`/`page`/any unknown query parameter | Rejected with 400 `unsupported_parameter` | Makes it explicit that offset pagination is not supported, and catches typos instead of silently ignoring them |
| A3 | Ingest identity | Upsert by `id`: unknown id creates (201), known id updates (200) | `id` is the only field documented as unique |
| A4 | Can an update change `tenant`/`locale`/`module`/`code`? | No, returns **409** | Changing a filter field would move a row in or out of filtered iterations (see 3.3). Natural key stays stable |
| A5 | Timestamps on ingest | `created_at` and `updated_at` are accepted from the client (the inserts file carries them). On update, `created_at` is kept from the stored row; `updated_at` is required, must be ≥ `created_at`, and must not be older than the stored `updated_at` (409 `stale_update`). Any ISO-8601 form is accepted (e.g. `+05:30` offsets) and stored normalised to UTC with millisecond precision | Matches the dataset, where timestamps come from the source system; one canonical form keeps output consistent |
| A6 | Filter values | Exact match, case-sensitive; unknown values are allowed and simply return no rows. Ingest accepts new tenant/locale/module values | Closed enums would block legitimate new tenants |
| A7 | Empty filter | Means "any value" for that field | Standard |
| A8 | `data/*.csv` (employee records) | Ignored; unrelated to this brief | They don't match the message schema and the brief doesn't mention them (asked recruiters to confirm) |
| A9 | Persistence | In-memory only; ingested rows are lost on restart | Brief says the dataset fits in memory; restart reloads `messages.jsonl` |
| A10 | Concurrency | Single process; reads and writes serialized through a read/write lock | Enough to make the guarantees in section 3 hold |
| A11 | Cursor key and lifetime | `CURSOR_SECRET` env var, required; `docker-compose.yml` supplies a default for local review. Cursors do not expire but are invalid after a server restart (see §4) | A real deployment would inject the secret; rejecting is safer than silently skipping re-numbered rows |
| A12 | Error format | Every error is JSON `{error, message, details?}` with a stable `error` code | Clients can branch on the code; no stack traces leak |
| A13 | Whitespace in `id`/`tenant`/`locale`/`module`/`code` | Leading or trailing whitespace rejected (400) | `" pb "` would otherwise become a separate tenant and a phantom filter option |
| A14 | A query parameter given twice (`?tenant=pb&tenant=mz`) | Rejected (400 `invalid_parameter`) | The framework would join the values into `"pb,mz"` and silently match nothing |

## 6. Out of scope

Authentication/authorization, tenant isolation, delete, persistence, free-text search on `message`,
sorting options, cursor expiry and key rotation, bulk ingest endpoint, rate limiting, i18n of the UI itself.
