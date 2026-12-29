# Semantic OSI smoke

1. Apply `backend/wisedata-server/src/main/resources/db/schema-migrations-v1.0.sql`（含 semantic-osi 小节）。
2. `POST /api/semantic/derived-datasets` — create draft with `definition_json`.
3. `POST /api/semantic/model/validate` body `{"scope":"all"}`.
4. `POST /api/semantic/metrics/query` body `{"metrics":["your_metric"],"dryRun":true}`.
5. `POST /api/semantic/model/verify` body `{"derivedDatasetCode":"...","mode":"LAYER"}`.
6. `POST /api/semantic/attribution/metrics` with metricCode and date range.
7. UI: `/semantic/derived-datasets`, metrics compose/window fields.

Pharma: run `QUESTIONS.md` after publishing metrics from bootstrap or ETL extract.