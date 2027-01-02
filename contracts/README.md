# Wire contracts

The public API is documented in the [core reference](../README.md) and [document reference](../docs/DEMO.md#api-and-behavior). All public routes require an access token. Resource lists accept `page` (zero-based) and `size` (1–100) and return `items`, `page`, `size`, `hasNext`. The browser stops after 100 pages and reports an explicit error. Retrieval refuses more than 10,000 readable ready filenames with `409`. Missing or inaccessible resources return `404`; insufficient privileges return `403`.

## Ingestion

The durable queue `nexamind.ingest` carries UTF-8 JSON of at most 1,024 bytes matching [ingestion.schema.json](ingestion.schema.json). The tuple identifies a tenant, immutable document version and job. The worker rejects malformed events and extra fields before opening a database lease. It resolves storage metadata from that lease. Deliveries may repeat. Acknowledge only after completion, terminal failure or an already claimed/completed job. An original with a checksum mismatch fails permanently.

## Internal document processing

`POST /process` is private to FastAPI. Supply the same service bearer as `/answer` and a raw body of type `application/pdf` or `text/plain` (UTF-8). The endpoint handles only the bytes supplied in that request. It accepts no storage key, tenant ID, document ID or URL. It does not save, retrieve or index documents. Browsers upload through Spring; the worker uses the same parser and chunker locally to index authorized jobs.

Example response for `Hello   team`:

```json
{
  "pageCount": 1,
  "requiresOcr": false,
  "ocrPages": [],
  "chunks": [{"index": 0, "page": 1, "text": "Hello team", "start": 0, "end": 10}]
}
```

Page numbers start at 1. Chunk indexes start at 0. `start` is inclusive and `end` exclusive, in Unicode code points within the whitespace-normalized page. Image-only pages appear in `ocrPages`; a fully scanned file returns `requiresOcr: true` with an empty chunk list. Mixed documents include the text-layer chunks. Treat results with `requiresOcr: true` as incomplete.

Failure responses: `401` for failed service authentication, `408` for an upload exceeding 15 seconds, `413` above the configured byte limit, `415` for an unsupported media type, `422` for empty, unreadable or over-limit content, and `429` when the processor is busy. One request at a time may use the PDF parser in each process.

## Semantic search

Public `POST /api/v1/knowledge-bases/{base}/search` requires the user bearer and `X-Organization-Id`. Send `{"query":"vacation time"}`. A blank or oversized query (over 512 characters) returns `400`. Spring derives the scope and calls the private `POST /search` with the service bearer, `query` and the same `scope` structure as `/answer` below.

FastAPI returns `{"results":[{"chunkId":"…","documentId":"…","similarity":0.54}]}` in descending similarity order, breaking ties by chunk UUID. At most five distinct chunks meet the configured minimum. Only IDs and scores cross this internal boundary. Spring checks membership and document visibility again, then adds `documentName`, `page` (one-based or null) and `text` from the database to each result. Clients never supply the authorized document list.

An empty readable set or no sufficiently similar passage yields `200 {"results":[]}`. A missing or inaccessible base returns `404`; changed access during retrieval can return `409`. Rate limits return `429`; unavailable providers or malformed provider results return `503`. No question, history or usage entry is created.

## Conversations

All paths are under `/api/v1/knowledge-bases/{base}` with an authenticated user and `X-Organization-Id`. `POST /conversations` accepts an optional `title` (up to 120 characters) and returns `201` with `id`, `title`, `createdAt`, `updatedAt`. `GET /conversations` lists owned threads. `GET /conversations/{id}/messages` returns `id`, `role`, `content`, `createdAt`, `helpful` and `citations` per message. Both lists are newest first and paginated. `DELETE /conversations/{id}` returns `204`. A missing, foreign or inaccessible thread returns `404`.

Both lists accept zero-based `page` (default 0) and `size` (1–100, default 20 conversations or 50 messages). They return `items`, `page`, `size` and `hasNext`.

`POST /conversations/{id}/questions` accepts `{"question":"…"}` and returns `conversationId`, `messageId` (the assistant message) and `result` as below. The public API adds the database `documentName` to each citation. A stale turn or authorization change can return `409`. The original `/questions` and `/messages` paths address the default conversation. Use the explicit conversation ID for follow-up context and revision checks. Older citations without stored excerpts display the original verified chunk.

## Internal retrieval

`POST /answer` on FastAPI requires the internal bearer secret. Spring sends a nonblank `question` (maximum 1,500 characters) and `scope` containing UUIDs `organizationId`, `userId`, `knowledgeBaseId`, and `documentIds` (1–10,000 UUIDs). The optional `previousQuestion` (up to 400 characters) comes from the owned thread and is used only to retrieve passages for short follow-ups. Unknown fields are rejected. Only Spring can grant this scope.

Success is JSON with `answer`, `model`, nonnegative `inputTokens` and `outputTokens`, and `citations` (0–4). Each citation carries `documentId`, `chunkId`, `page` (one-based), a verbatim `quote` of at most 760 characters and a finite `score`. Unsupported answers return `I could not find sufficient information in the uploaded documents.` and `citations: []`. Cached responses report zero generation tokens. A malformed scope returns `422`, failed authentication `401`, throttling `429` and unavailable providers `503`. The browser never calls this endpoint.
