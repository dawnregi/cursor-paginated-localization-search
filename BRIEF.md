# Take-Home: Cursor-Paginated Localization Search

Thank you for interviewing with us! This exercise mirrors a real problem from our platform: a localization service stores translated UI messages for many tenants and locales, other services poll it with large list queries, and **rows are inserted and updated continuously while clients are paging through results**.

## The problem

Build a small end-to-end message browser over the provided dataset.

**Backend:**
- Loads `data/messages.jsonl` (~5,000 rows: `id`, `tenant`, `locale`, `module`, `code`, `message`, `created_at`, `updated_at`) at startup.
- Exposes a **search API with cursor-based pagination**. **Offset/limit pagination is explicitly forbidden** — the cursor must be keyset-based.
- Filters: `tenant`, `locale`, `module` (combinable). Page size as a bounded parameter.
- The cursor returned to clients must be **opaque and tamper-evident**: a client cannot read meaningful internals out of it, and a modified cursor must be rejected cleanly (a 4xx with a clear error — not a 500, and not a silently wrong page).
- An **ingest endpoint** (create/update a message) — the reviewer will insert rows *while paging* to test your stability guarantee. Document it in the README.

**The precision requirement** (this is the heart of the exercise): in `spec.md`, state **exactly** what your pagination guarantees when the data changes mid-iteration, separately for:
- rows **inserted** after iteration began (will the pager see them? never twice? can it miss them?), and
- rows **updated** after iteration began (can an update make a row appear twice, or vanish from the iteration?).

State what you guarantee, what you don't, and **why** — tied to your choice of ordering key. We'd rather read an honest, precise limitation than a claim of "fully stable pagination". Your test suite must include a test that **inserts rows mid-iteration and asserts your stated guarantee**.

**Frontend:** a searchable message browser — filter dropdowns (tenant/locale/module), a results table, and a **"Load more"** button driven by the cursor. Plain HTML/JS is fine.

## What to deliver

A git repository (zip or link) containing:

1. **`spec.md`** — problem restated; your ordering-key choice and the precise stability guarantee (the section described above); every assumption; what's out of scope.
2. **`plan.md`** — milestones, data model, API sketch, test strategy, what you'd do with one more day.
3. **Working code** — backend + frontend + tests (including the mid-iteration insert test).
4. **`docker-compose.yml`** at the repo root. `docker compose up` must be the **only command needed**: builds, starts everything, loads the dataset, README names the URL. No undocumented steps.
5. **`README.md`** — how to run, how to run tests, the API (search + ingest) in brief.
6. **`ai-log.md`** — you are **required to build this with an AI coding assistant** (Claude, Copilot, Cursor, etc.). Include your prompts/transcript, plus 3–5 sentences on where the AI was wrong and how you caught it.

## Ground rules

- **Hard cap: 4 hours.** Stop and submit what you have — scoping is part of the test; say in `plan.md` what you cut.
- Any language/framework/database (the dataset fits in memory, but your design should say what changes at 50M rows).
- There is a second data file, `data/mid-iteration-inserts.jsonl` — **don't preload it.** It's the rows the reviewer will push through your ingest endpoint while paging. Your README should show the one-liner to ingest it (loop + curl is fine).
- You may email us **one batch of clarifying questions within 24 h**. Good questions count in your favor.

## Submission checklist

- [ ] `docker compose up` from a clean clone works with no other steps
- [ ] Browser UI: filters + results + "Load more" via cursor
- [ ] Cursor is opaque; a tampered cursor returns a clean 4xx
- [ ] No duplicates within one iteration under your stated guarantee
- [ ] spec.md contains the precise inserted-vs-updated stability guarantee
- [ ] Mid-iteration insert test exists and passes
- [ ] spec.md, plan.md, ai-log.md, README.md present; tests run via one documented command
