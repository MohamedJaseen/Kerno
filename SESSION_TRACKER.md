# Session tracker

| Session | Delivered |
| --- | --- |
| 1 | JWT verification, tenant onboarding and knowledge-base APIs |
| 2 | Invitation inbox, membership administration and last-admin protection |
| 3 | Private versioned documents, ingestion, retrieval, citations, history, usage and UI |
| 4 | SOLID provider boundaries, shared behavioral contracts and architecture tests |
| 5 | Bounded dispatch, scoped query limits, immutable uploads, batched persistence, startup validation and recovery procedures |
| 6 | Monorepo layout, Java feature packages, shared Python package, separate image targets, CI and operational documentation |
| [7](docs/sessions/07-documents.md) | Secure PDF/TXT management, configurable upload limits, file validation, document details and the four public processing statuses |
| [8](docs/sessions/08-processing.md) | Shared page extraction and configurable overlapping chunks, MiniLM token checks, stored offsets and authenticated FastAPI processing with scan reporting |
| [9](docs/sessions/09-embeddings.md) | MiniLM via ONNX or native Sentence Transformers, embedding validation, model metadata and Flyway V12 storage guards |
| [10](docs/sessions/10-search.md) | Authorized semantic search API and workspace search, top-five cosine matches, source pages and relevance threshold |

Sessions 9 and 10 were requested together. Session 11 has not started. See [the handoff](NEXT_SESSION.md). Production OIDC browser sign-in, managed service identities, hosted-provider acceptance testing and production rollout remain open.

## Session 9–10 verification

- Measured five normalized vectors of length 384 before adding V12. The existing 24 demo chunks matched `vector(384)`. Flyway applied V12 to the demo without changing their embeddings.
- `mvn clean verify`: 58 tests passed. Frontend lint and production build, Compose validation and the shared Python wheel build passed.
- The same 64 Python tests passed offline on both ONNX and native Sentence Transformers. The latter ran under the demo's 1,100 MiB memory limit.
- Live API checks through Next.js verified 384-dimensional unit vectors, five distinct results in cosine order, unrelated queries, tenant and base isolation, private documents, grant revocation, PDF citations and failed uploads. The vacation paraphrase found the annual leave passage on page 2 at 0.555. The browser test passed search, no matches, the question and document flows, and mobile layout.
- In a rollback-only worker test on the synthetic handbook, a rejected vector write preserved the original chunks. Replacing the index kept exactly two chunk positions, a duplicate delivery was skipped and the test restored the original IDs.

## Session 7–8 verification

- `mvn clean verify`: 53 tests passed. The isolated Python suite passed 57 tests. Frontend lint and production build, the shared Python wheel build and Compose validation passed.
- The live smoke test ran through the Next.js proxy with `--search-contract --pdf --size-limit`. It checked tenant isolation, private downloads, sharing and revocation, unsafe names, oversized uploads, a two-page PDF citation, failed processing, stored chunk metadata and all three search strategies. The internal processor rejected unauthenticated calls.
- The browser test passed upload, document details, byte-for-byte download, deletion, question answering, feedback, sign-out and mobile layout. An additional check verified 300-character chunks with 15% overlap.
- No database migration was necessary. The API exposes `COMPLETED` for database value `READY`. The existing JSON metadata field now includes cleaned-page offsets for new chunks.

## Phase 5–6 verification

- `mvn clean verify`: 48 tests passed, including ArchUnit, provider contracts, dispatch exhaustion and tenant integration tests. Flyway applied V1–V11 in a disposable database and upgraded the existing demo to V11.
- The isolated Docker verification image passed 50 Python tests, including OCR, MiniLM, ingestion event validation, circuit recovery and retrieval isolation. The shared Python wheel built successfully. Hosted chat used a mock HTTP transport.
- Frontend lint and production build passed. The browser smoke test covered sign-in, cited answers, feedback, upload, deletion, draft retention, mobile layout and sign-out.
- The [live workflow](docs/DEMO.md#verify-and-stop) passed through the Next.js proxy, including all three search strategies, document grants and revocation. The outbox replay script was verified with a synthetic event inside a rolled-back transaction.
- Both Compose configurations validated with generated demo settings. The optional host-run core profile needs its own database and Redis credentials and OIDC configuration. The GitHub Actions workflow has only been checked locally.
