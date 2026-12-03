# Data files

## `messages.jsonl`

~5,000 localization messages, one JSON object per line. Your backend loads these at startup.

| Field | Type | Notes |
|---|---|---|
| `id` | string | `msg-NNNNNN`, unique |
| `tenant` | string | one of `pb`, `mz`, `ng`, `br` |
| `locale` | string | one of `en_IN`, `hi_IN`, `fr_MZ`, `pt_MZ` |
| `module` | string | one of 8 module names (e.g. `hcm-stock`, `pgr`) |
| `code` | string | message key, unique-ish per module |
| `message` | string | the translated text |
| `created_at` | string | ISO-8601 UTC, millisecond precision |
| `updated_at` | string | ISO-8601 UTC; ≥ `created_at` |

Two properties of this dataset are deliberate — look before choosing your ordering key:
- many rows share an **identical `created_at`** (bulk imports),
- some rows were **updated long after creation**, so ordering by `updated_at` differs substantially from ordering by `created_at`.

## `mid-iteration-inserts.jsonl`

~50 additional rows (`msg-ins-NNNN`), same schema. **Do not preload them.** The reviewer ingests these through your documented ingest endpoint *while paging* to test your stated stability guarantee. Their timestamps are deliberately mixed: some fall inside the existing `created_at` range, some after its end.
