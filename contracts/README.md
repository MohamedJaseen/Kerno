# Wire contracts

The public API is documented in the [core reference](../README.md) and [document reference](../docs/DEMO.md#api-and-behavior). All public routes require an access token. Resource lists accept `page` (zero-based) and `size` (1–100) and return `items`, `page`, `size`, `hasNext`. The browser stops after 100 pages and reports an explicit error. Retrieval refuses more than 10,000 readable ready filenames with `409`. Missing or inaccessible resources return `404`; insufficient privileges return `403`.

## Ingestion

The durable queue `nexamind.ingest` carries UTF-8 JSON of at most 1,024 bytes matching [ingestion.schema.json](ingestion.schema.json). The tuple identifies a tenant, immutable document version and job. The worker rejects malformed events and extra fields before opening a database lease. It resolves storage metadata from that lease. Deliveries may repeat. Acknowledge only after completion, terminal failure or an already claimed/completed job. An original with a checksum mismatch fails permanently.

## Internal retrieval

`POST /answer` on FastAPI requires the internal bearer secret. Spring sends a nonblank `question` (maximum 1,500 characters) and `scope` containing UUIDs `organizationId`, `userId`, `knowledgeBaseId`, and `documentIds` (1–10,000 UUIDs). Unknown fields are rejected. Only Spring can grant this scope.

Success is JSON with `answer`, `model`, nonnegative `inputTokens` and `outputTokens`, and `citations` (0–4). Each citation carries `documentId`, `chunkId`, `page` (one-based), a verbatim `quote` of at most 760 characters and a finite `score`. An empty evidence list produces an abstention. Cached responses report zero generation tokens. A malformed scope returns `422`, failed authentication `401`, throttling `429` and unavailable providers `503`. The browser never calls this endpoint.
