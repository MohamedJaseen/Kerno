# NexaMind AI architecture

## Application boundaries

The [document pipeline demo](docs/DEMO.md) runs all four components. The base Compose file also supports a smaller core API profile. The table defines ownership, including responsibilities that will expand as features are added.

| Component | Owns | Communication |
| --- | --- | --- |
| Next.js | User workflows and presentation | Calls Spring Boot for all business data. The demo accepts a pasted bearer token. |
| Spring Boot modular monolith | Public REST API, identity integration, users, organizations, roles, document and knowledge-base lifecycle, permissions, conversations, usage, audit, administration, job creation and retrieval authorization | Validates the user and resource scope before invoking an internal operation. Owns schema migrations. |
| FastAPI | In-memory text extraction and chunking, query embeddings, cosine search, question retrieval, generation, citation validation and evaluation | `/search` and `/answer` use the scope authorized by Spring. `/process` accepts only caller-supplied bytes. All routes require internal authentication. |
| Python worker | File parsing, OCR, metadata and text extraction, chunking, document embeddings, authorized indexing and ingestion status updates | Consumes ingestion events from RabbitMQ and acts within a specific organization, document version and job. |

Keep feature modules in one Spring Boot deployment. Add separate deployments only when the ownership, transaction and operational requirements justify them.

The [internal processor](contracts/README.md#internal-document-processing) and worker share `nexamind_shared.parsing` and `nexamind_shared.chunking`. Only the worker reads originals for an ingestion job and writes chunks. It runs the shared code locally, avoiding a second upload or a new service credential. The internal endpoint performs no database reads or writes. Existing document row policies continue to use `READY`; the Spring metadata projection exposes `COMPLETED`.

## Spring Boot implementation

- `identity` verifies JWT signature, issuer, audience, expiry and subject. It translates the authenticated request into an `IdentityProvider.Identity` and resolves the local account by issuer and subject through the `CurrentUser` use case. The mailbox check for invitations does not link accounts.
- `authorization` implements `AuthorizationPolicy` and `FoundingMembership`. Only this module writes memberships. Organization creation and founder assignment share a transaction. `RosterAccess` locks the organization before a membership mutation and rechecks authority. `MembershipState` holds the role and status rules without Spring, HTTP or database dependencies.
- `InvitationController` and `MembershipController` translate HTTP input into separate application use cases. `InvitationService` coordinates acceptance and revocation; `MembershipService` coordinates role and status changes. The JDBC invitation adapter implements `InvitationRepository`. `PostgresTenantContext` applies transaction-local row-security settings after authorization.
- `organization`, `knowledgebase` and `document` consume `AuthorizationPolicy`. A successful membership check establishes tenant and actor scope in the current transaction. Queries must still include the tenant identifier. Document read policies additionally require an active admin or a matching permission. The `conversation` module uses `AuthorizedCorpus` twice, before retrieval and before saving the response. It verifies all quoted passages in a single database statement.
- `audit` supplies `AuditLogPort`. `JdbcAuditLog` requires a caller transaction so that both the mutation and audit event commit or roll back together. Revoking an administrator's outstanding invitations writes all revocation audits in the same SQL statement. `shared.presentation` translates application failures into HTTP problem details. An inaccessible resource and a missing resource both return `404`.

Within `com.nexamind`, HTTP controllers in `presentation` call `application.port.in` use cases. Application services coordinate `domain` rules and `application.port.out` dependencies. Spring Data interfaces, JPA entities and JDBC adapters stay in `infrastructure`. Ports expose immutable projections. Small integration modules use only the layers they need. Membership administration belongs to `authorization`; conversational feedback shares the message visibility predicate in `conversation`.

## Infrastructure and trust boundaries

The public ingress may route only the frontend and the Spring Boot business API. Keep `/actuator`, internal AI endpoints, broker and store ports, and administration consoles off public ingress. The development database binds to loopback for host-run Maven. Redis and RabbitMQ have no host bindings. Use separate service credentials and network restrictions in deployment.

Deployment requirements:

1. Use authenticated service identities for every internal call, with TLS, short-lived audience-restricted tokens or mutual TLS, and least-privilege database, broker and storage permissions. Reject missing or stale authorization. Network location alone grants no access.
2. Spring Boot validates uploads, writes originals to private MinIO/S3 through an object storage port and creates versioned ingestion jobs. The job and an outbox event commit together. The dispatcher uses RabbitMQ publisher confirms. The consumer takes a PostgreSQL advisory lock, checks job, tenant and immutable document identifiers, verifies the original checksum, and atomically replaces chunks before marking the version ready. Failed jobs can be retried manually after bounded processing attempts.
3. PostgreSQL stores relational data, vectors, full-text indexes and tenant-aware constraints. Apply transaction-local row restrictions and scoped queries to each indexing and retrieval operation. Use separate runtime roles without `BYPASSRLS`. Never give internal components the migration credentials.
4. FastAPI uses the full authorized version set, organization, user, base, model and question in its cache key. A changed scope makes prior cache entries unreachable; the TTL is 120 seconds. Redis limits each actor to 30 queries per minute per tenant. PostgreSQL vector and lexical candidates are fused and reranked. The generator sees only selected passages. The citation validator requires exact quotes, and Spring verifies their IDs, page numbers and text before committing.

## Provider contracts

The following are the extension points for Session 4. Register new implementations where the application assembles its dependencies. Keep the application services and domain rules independent of SDKs, HTTP clients and SQL.

| Boundary | Contract and wiring |
| --- | --- |
| Browser | `frontend/src/services/client.ts` binds organization and knowledge base once and returns a typed API for each view. Components use those operations without building paths or receiving credentials. `useDocuments` cancels stale reads and clears the library on refresh failure. |
| Documents | `DocumentQueries` reads through `DocumentReader` and `OriginalReader`; `DocumentLibrary` coordinates mutations through `DocumentWriter`. `OriginalUpload` registers rollback cleanup. `DocumentConfiguration` creates the S3 and RabbitMQ adapters. A new storage bean implements `ObjectStoragePort`, returns exact bytes, supports idempotent delete and maps provider failures to `DependencyUnavailable`. `nexamind.storage` and `nexamind.publisher` default to `s3` and `rabbit`. Selecting another name requires a corresponding bean. |
| Outbox | `OutboxRepository` locks one due row for a transaction. `DocumentOutbox` chooses between `EventPublisher` and `OriginalDeletion`. A successful publication means broker confirmation. Unknown delivery outcomes can result in duplicate deliveries. After eight failures the operator can [review and replay](docs/OPERATIONS.md) the retained event. |
| Questions | `QuestionConfiguration` wires `RetrievalPort` (`nexamind.retrieval=fastapi` by default). `QuestionService` verifies membership, grants and conversation ownership before inference. It reauthorizes, checks the thread revision, then saves both messages, validated citations and usage in one transaction. `JdbcConversationStore` checks the exact quote, chunk, page, document, tenant and base and resolves the filename from PostgreSQL. |
| History | V13 keeps the existing default chat and adds private named threads. History requires the owner, organization and base. Assistant messages require continued access to the original source set. A short follow-up may reuse up to 400 characters of the previous question for retrieval when its evidence remains visible. Past answers never become sources. |
| Ingestion | `ingestion.worker` assembles the parser map, OCR reader, chunking strategy, encoder, object reader and database lease. `Processor` accepts a `JobLease` and returns whether the broker should acknowledge. Invalid input is terminal. Transient failures receive up to three attempts. Cancellation or process loss before acknowledgement allows broker redelivery. |
| Index and search | The shared `configured_encoder` selects ONNX or native Sentence Transformers and checks a real MiniLM embedding at startup. Each batch must contain one finite unit vector of dimension 384 per nonblank input in order. Reindex before changing the model. A different dimension also requires a schema migration. PostgreSQL queries establish transaction-local scope and filter by tenant and authorized versions. |
| Semantic search | `DocumentSearchService` authorizes the base, asks `SemanticRanking` for up to five IDs and scores, then reauthorizes and resolves each pair through `PassageReader` in one transaction. `PostgresSearch.top_five` computes exact cosine similarity for the authorized set, joining ready documents by organization, base and version. V12 grants the retrieval role access to four document columns under a restrictive policy. Search bypasses the answer pipeline. |
| Ranking | `app.bootstrap.search` selects a `RetrievalStrategy`. Hybrid search merges up to 24 hits per channel by chunk ID. Each channel contributes scores only for its own hits; a missing score is zero. `HybridReranker` uses reciprocal rank fusion and term coverage. `Pipeline` limits the ranker to authorized candidates and rejects substitutions before generation. |
| Answers | `ChatCompletions` sends a structured, bounded prompt to a hosted endpoint or local llama.cpp. `Pipeline` drops obvious instruction overrides and accepts up to four authorized passages. `ExactQuotes` checks every source index and exact excerpt and requires each answer line to occur in the evidence. Unsupported replies receive the fixed fallback. With no LLM configured, `Extractive` selects a source sentence locally. |
| Caching | `CachedAnswers` receives an `AnswerCache` and `RateLimiter`. Cache hits consume quota and return zero billable tokens. Redis keys include strategy, model, endpoint, context budget, user, organization, base, authorized versions, current question and previous question. The 120-second cache stores answer data separately from chat history. |

### Timeouts and failures

The browser request timeout is 55 seconds. Spring uses a 3-second connection and 45-second read timeout for retrieval. FastAPI imposes a 42-second request deadline and cancels the answer task on disconnect. Both generators accept a 30-second default deadline and propagate task cancellation. `ValueError` represents bad input; `ProviderFailure` represents a failed dependency or malformed reply. The HTTP boundary returns `429` for throttling and a sanitized `503` for provider errors. Cancellation stops further answer processing. Synchronous retrieval already running in a worker thread may finish in the background; PostgreSQL enforces a 15-second statement timeout. OCR has a 15-second limit per page.

Spring storage calls have a 30-second total budget and a 12-second attempt limit. Publishing uses a five-second broker confirmation timeout. Both adapters reject pre-interrupted calls. An interrupted write can have an uncertain remote outcome; the outbox and rollback cleanup account for retries.

The hosted chat client has a per-process circuit breaker. Three consecutive provider failures open it for 30 seconds. A single recovery call is admitted when that interval expires. Success closes the circuit; another provider failure restarts the interval. Client cancellation and input errors do not count as provider outages. The extractive generator runs locally and does not use the breaker.

### Verification

`mvn verify` checks module cycles, framework-free domain rules, constructor dependencies, repository visibility and controller boundaries. `AuditLogContract` checks transaction participation. `ObjectStorageContract` checks byte preservation, isolation, deletion and cancellation. `EventPublisherContract` exercises delivery confirmation, timeouts and interruption. `RetrievalContract` checks evidence, usage, throttling, invalid responses, timeout and cancellation. The unit fixtures simulate external dependencies; the demo exercises MinIO, RabbitMQ and FastAPI.

Run the [Python and live suites](docs/DEMO.md#verify-and-stop) after rebuilding the image. Reuse `GenerationContract`, `EmbeddingContract`, `ParserContract` and `RetrievalContract` for new implementations. The Python architecture test checks imports in core modules. Hosted generation uses a mock HTTP transport in tests. The live search contract uses the demo reader's authorized fixture and checks negative organization and document scopes for each strategy.

HTTP integration tests use a disposable PostgreSQL database under a restricted runtime role. ArchUnit also rejects direct dependencies from controllers and input ports to output ports or infrastructure adapters.
