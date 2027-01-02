# Change log

## Unreleased — Sessions 11 and 12

- Added a private local llama.cpp option, bounded RAG context, checks for instruction overrides, and verified extractive answers. Insufficient evidence, including an empty readable corpus, now returns the requested fallback with HTTP 200.
- Added private conversations, history pagination, saved source excerpts and chat deletion. Flyway V13 preserves the previous default threads and adds revision checks. Existing question and history routes continue to use the default thread.

## Unreleased — Sessions 9 and 10

- Added a native Sentence Transformers option for MiniLM, startup and batch validation, and model names in new chunk metadata. Flyway V12 guards new embeddings and restricts the retrieval role's document reads.
- Added semantic search in the workspace and at `POST /api/v1/knowledge-bases/{base}/search`. It returns up to five passages with cosine scores and rechecks access before reading text.

## Unreleased — Sessions 7 and 8

- Public document status `READY` is now `COMPLETED`. Updated the workspace and smoke tests. Existing database rows and policies are unchanged.
- Added configurable upload limits, stronger PDF, text and filename checks, and expandable file metadata.
- Added authenticated FastAPI `POST /process` for extraction, chunk previews and scanned-page reporting. The worker and service share a configurable splitter with a MiniLM token limit. New chunk metadata includes page-relative offsets.

## Unreleased — engineering and layout

- Moved `my-app` to `frontend` and promoted the active platform to the Git root. Renamed the Java namespace to `com.nexamind` and the Spring artifact to `backend/target/nexamind-api.jar`.
- Moved local credentials to `.demo/` and `.env` at the root. Run `node scripts/demo.mjs` to renew tokens. Existing named demo volumes are reusable.
- Split FastAPI and ingestion into independent runtime targets, sharing `packages/python-shared`. Moved labeled retrieval metrics into `evaluation`.
- Added migration V11 for exhausted outbox records, bounded retrieval and frontend pagination, and set-based citation and revocation writes. See [recovery instructions](docs/OPERATIONS.md).
- Hosted chat now requires an HTTPS endpoint, model and API key together. A circuit breaker limits repeated provider failures. Spring replaces unsupported answers with an abstention. Keyword, semantic and hybrid modes remain available. The default answer engine is extractive.
- Removed generated virtual environments and bytecode from version control. Original starter projects are archived under `legacy`.
