# NexaMind AI architecture

## Application boundaries

The [document pipeline demo](DEMO.md) runs all four components. The base Compose file also supports a smaller core API profile. The table defines ownership, including responsibilities that will expand as features are added.

| Component | Owns | Communication |
| --- | --- | --- |
| Next.js | User workflows and presentation | Calls Spring Boot for all business data. Uses the configured identity provider for sign-in. |
| Spring Boot modular monolith | Public REST API, identity integration, users, organizations, roles, document and knowledge-base lifecycle, permissions, conversations, usage, audit, administration, job creation and retrieval authorization | Validates the user and resource scope before invoking an internal operation. Owns schema migrations. |
| FastAPI | Query processing and rewriting, query embeddings, semantic and keyword retrieval, fusion, reranking, context construction, model calls, citation generation and validation, evaluation | Accepts authenticated internal retrieval requests within the scope authorized by Spring Boot. |
| Python worker | File parsing, OCR, metadata and text extraction, chunking, document embeddings, authorized indexing and ingestion status updates | Consumes ingestion events from RabbitMQ and acts within a specific organization, document version and job. |

Keep feature modules in one Spring Boot deployment. Add separate deployments only when the ownership, transaction and operational requirements justify them.

## Spring Boot implementation

- `security` verifies JWT signature, issuer, audience, expiry and subject. `user` translates the authenticated request into an `IdentityProvider.Identity` and resolves the local account by issuer and subject. The mailbox check for invitations does not link accounts.
- `membership` implements `AuthorizationPolicy` and `FoundingMembership`. Only this module writes memberships. Organization creation and founder assignment share a transaction. `RosterAccess` locks the organization before a membership mutation and rechecks authority. `MembershipState` holds the role and status rules without Spring, HTTP or database dependencies.
- `InvitationController` and `MembershipController` translate HTTP input into separate application use cases. `InvitationService` coordinates acceptance and revocation; `MembershipService` coordinates role and status changes. The JDBC invitation adapter implements `InvitationRepository`. `PostgresTenantContext` applies transaction-local row-security settings after authorization.
- `organization`, `knowledge` and `document` consume `AuthorizationPolicy`. A successful membership check establishes tenant and actor scope in the current transaction. Queries must still include the tenant identifier. Document read policies additionally require an active admin or a matching permission. The `question` module uses `AuthorizedCorpus` twice, before retrieval and before saving the response. It checks quoted passages against readable chunks.
- `audit` supplies `AuditLogPort`. `JdbcAuditLog` requires a caller transaction so that both the mutation and audit event commit or roll back together. `api` translates application failures into HTTP problem details. An inaccessible resource and a missing resource both return `404`.

Repository interfaces are package-private. The Spring Data interfaces and JDBC adapters retain the database queries. The monolith currently uses cross-module read joins for membership, organization status and user profile projections. If a module is extracted, replace those joins with an authorized read model and explicitly define consistency guarantees first.

## Infrastructure and trust boundaries

The public ingress may route only the frontend and the Spring Boot business API. Keep `/actuator`, internal AI endpoints, broker and store ports, and administration consoles off public ingress. The development database binds to loopback for host-run Maven. Redis and RabbitMQ have no host bindings. Use separate service credentials and network restrictions in deployment.

Deployment requirements:

1. Use authenticated service identities for every internal call, with TLS, short-lived audience-restricted tokens or mutual TLS, and least-privilege database, broker and storage permissions. Reject missing or stale authorization. Network location alone grants no access.
2. Spring Boot validates uploads, writes originals to private MinIO/S3 through an object storage port and creates versioned ingestion jobs. The job and an outbox event commit together. The dispatcher uses RabbitMQ publisher confirms. The consumer takes a PostgreSQL advisory lock, checks job, tenant and immutable document identifiers, verifies the original checksum, and atomically replaces chunks before marking the version ready. Failed jobs can be retried manually after bounded processing attempts.
3. PostgreSQL stores relational data, vectors, full-text indexes and tenant-aware constraints. Apply transaction-local row restrictions and scoped queries to each indexing and retrieval operation. Use separate runtime roles without `BYPASSRLS`. Never give internal components the migration credentials.
4. FastAPI uses the full authorized version set, organization, user, base, model and question in its cache key. A changed scope makes prior cache entries unreachable; the TTL is 120 seconds. Redis limits each actor to 30 queries per minute per tenant. PostgreSQL vector and lexical candidates are fused and reranked. The generator sees only selected passages. The citation validator requires exact quotes, and Spring verifies their IDs, page numbers and text before committing.

## Extension and verification rules

Introduce a port at a real infrastructure or provider boundary. Implementations receive clients through constructor injection in Java or explicit Python dependency injection with `Protocol` or an abstract class. Keep parsing, chunking, embedding, retrieval, reranking, prompt construction, generation, citation checks and notification delivery independently replaceable.

Define input validation, output structure, authorization scope, failure categories, deadlines, cancellation and retry semantics before adding a provider. Separate streaming from non-streaming generation. Every adapter must pass the same contract tests; add provider-specific tests for operational behavior.

`mvn verify` runs ArchUnit checks for package cycles, framework-free domain logic, application dependencies, repository visibility and controller boundaries. `AuditLogContract` exercises transaction participation, rollback and exact event persistence. HTTP tests run against a disposable PostgreSQL database under a restricted runtime role.
