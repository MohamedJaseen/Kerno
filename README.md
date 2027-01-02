# NexaMind AI

## Run NexaMind

Follow the [local demo guide](docs/DEMO.md) for the complete upload-to-answer workflow. After setup, open [the workspace](http://127.0.0.1:3000). Refresh the two-hour demo tokens and copy the administrator token from the repository root in PowerShell:

```powershell
node scripts/demo.mjs
Get-Content -Raw .demo/admin.token | Set-Clipboard
```

The Git root is the monorepo. The [project context](PROJECT_CONTEXT.md), [session tracker](SESSION_TRACKER.md), [security guide](SECURITY.md) and [change log](CHANGELOG.md) describe its current state. The original design proposal is preserved in `docs/original-proposal.md`.

| Location | Responsibility |
| --- | --- |
| `frontend/src`, `frontend/tests` | Next.js client and browser checks |
| `backend/src/main/java/com/nexamind` | Spring Boot feature modules; Flyway migrations in `backend/src/main/resources/db/migration` |
| `ai-service/app`, `worker/ingestion` | FastAPI retrieval and asynchronous ingestion, separate image targets |
| `packages/python-shared` | Shared embedding implementation, provider contracts, database scope and configuration validation |
| `contracts`, `evaluation` | Internal wire contracts and retrieval metrics |
| `infrastructure`, `scripts` | Compose overlay, container builds, outbox monitoring, recovery and smoke tests |
| `.github/workflows/verify.yml` | Java integration tests, Next.js lint and build, Compose validation and offline Python tests |

## Provider boundaries

The four application components use focused interfaces for document access, indexing, retrieval and generation. [Architecture and provider contracts](ARCHITECTURE.md#provider-contracts) describes how to add an implementation and verify it. The [demo](docs/DEMO.md#verify-and-stop) can exercise keyword, semantic and hybrid retrieval against the same shared document.

## Private documents and question answering

Use **Ask NexaMind** to start or resume a private chat. Expand a filename and page to check the source excerpt. The [local LLM guide](docs/DEMO.md#llm-and-private-conversations) covers CPU inference and hosted credentials. See [Session 11: grounded answers](docs/sessions/11-rag.md) and [Session 12: conversations and citations](docs/sessions/12-conversations.md) for the design and interview questions.

Use **Search documents by meaning** in a knowledge base or send `POST /api/v1/knowledge-bases/{base}/search` with `{"query":"How much vacation time do staff get?"}` and the usual bearer and organization headers. Search returns up to five authorized passages, each with its filename, page when available, and cosine similarity. See [Session 9: embeddings and pgvector](docs/sessions/09-embeddings.md) and [Session 10: semantic search](docs/sessions/10-search.md).

See [Session 7: upload and management](docs/sessions/07-documents.md) and [Session 8: extraction and chunking](docs/sessions/08-processing.md) for the implementation flow, database fields, examples and interview questions. Check [NEXT_SESSION.md](NEXT_SESSION.md) before continuing the roadmap.

Document responses use `UPLOADED`, `PROCESSING`, `COMPLETED` and `FAILED`. Clients that used `READY` should switch to `COMPLETED`. Set `DOCUMENT_MAX_BYTES`, `CHUNK_SIZE_CHARS` and `CHUNK_OVERLAP_PERCENT` as described in [the demo configuration](docs/DEMO.md#document-settings).

The [local demo](docs/DEMO.md) connects the Next.js workspace, Spring Boot API, Python ingestion worker and FastAPI retrieval service. It includes private object storage, asynchronous indexing, page-level evidence, role-based sharing and revocation. The default answer mode extracts an exact passage. A compatible chat model can be enabled explicitly.

## Organizations, membership and knowledge bases

This Spring Boot service registers organizations, manages invitations and members, and organizes knowledge bases. It uses Java 21, Spring Security, Spring Data JPA, Flyway and PostgreSQL 16 with pgvector. An external OIDC provider authenticates people. The API stores organization roles in PostgreSQL.

See [Architecture and module boundaries](ARCHITECTURE.md) for component ownership, security boundaries, current implementation status and provider contracts.

### Run the isolated end-to-end tests

Start Docker and run these commands from the repository root with JDK 21 and Maven installed:

```sh
cd backend
mvn verify
```

No `.env`, hosted identity provider or existing database is required. Testcontainers starts a disposable pgvector database, creates the runtime role, and runs migrations V1–V13. `TenantApiTest` starts the real HTTP server and uses a temporary signing key and loopback JWKS endpoint. It checks token validation, onboarding and rollback, pagination, role and status changes, cross-organization requests, audit events, deletion rules and database row security on a reused connection. It also exercises conversation ownership and citations, vector constraints, dispatch exhaustion, concurrent invitation acceptance and simultaneous administrator removals.

### Run the core API against a persistent development database

This profile has `PIPELINE_ENABLED=false` by default. For document APIs use the separate stack described in [DEMO.md](docs/DEMO.md). Its service roles must exist before V9 runs.

1. From the repository root, copy `.env.example` to `.env` **only if the file does not already exist**. For an existing installation preserve its database settings and add the missing variables. Set distinct random `POSTGRES_PASSWORD`, `API_DB_PASSWORD`, `REDIS_PASSWORD` and `RABBITMQ_PASSWORD` values. Keep `.env` private. Use simple unquoted values compatible with both Compose and Java properties.
2. Configure `OIDC_ISSUER` (exact issuer URL), `OIDC_JWKS_URI` (the provider's public signing key endpoint) and `OIDC_AUDIENCE` (a dedicated API audience, default `nexamind-api`). Use HTTPS. Configure the provider to issue RS256 JWT **access tokens** with `iss`, `aud`, `sub` and `exp`. The invitation inbox and acceptance require `email` and boolean `email_verified: true`. First-time registration through organization creation or invitation acceptance also requires `name`. The application never handles user passwords.
3. Run `docker compose config --quiet` and then `docker compose up -d --wait postgres`. For a development installation moved from `enterprise-ai-platform/`, use `COMPOSE_PROJECT_NAME=enterprise-ai-platform` in `.env` to reuse the original named volumes. The default host port is `5433`; the container listens on `5432`. `DB_URL` overrides the derived JDBC URL if present.
4. **Only for a database volume initialized before session 1:** back up the database first. The container runs init scripts only on a fresh volume. After recreating the container with the updated Compose settings, run the following once if the `nexamind_api` role does not exist:

   ```sh
   docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/01-create-api-role.sql'
   ```

   V7 leaves earlier `users` rows without an issuer. Verify these identities with the provider before assigning `identity_issuer` to existing subjects. Email alone cannot claim an account.
5. In `backend`, run `mvn spring-boot:run`. Flyway connects as `POSTGRES_USER` for migrations; application queries run as `nexamind_api`, a separate role without superuser or `BYPASSRLS` privileges. The API listens on `SERVER_PORT` (default `8080`). Health is available only on loopback at `GET http://127.0.0.1:8081/actuator/health`; keep `MANAGEMENT_PORT` distinct from the API port. In production run migrations separately, set `SPRING_FLYWAY_ENABLED=false` on the API and keep migration credentials out of its environment.

Redis and RabbitMQ are optional for the current API. To run them use `docker compose up -d --wait redis rabbitmq` from the repository root. They are accessible only on the internal Compose network. Redis requires `REDIS_PASSWORD`. Verify it with `docker compose exec redis redis-cli ping`. After changes to port bindings or credentials use `docker compose up` to recreate affected containers; `docker start` reuses the old configuration. Preserve the named data volumes.

### Try the API

Set `TOKEN` in your shell to a current access token from the configured provider. These examples use a POSIX shell.

```sh
API=http://127.0.0.1:8080/api/v1
curl -i "$API/organizations" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"Northwind","slug":"northwind"}'

# Use the id from the 201 response.
ORG_ID='<organization UUID>'
curl -i "$API/knowledge-bases" -H "Authorization: Bearer $TOKEN" \
  -H "X-Organization-Id: $ORG_ID" -H 'Content-Type: application/json' \
  -d '{"name":"Engineering","description":"Internal guides"}'

curl -i "$API/knowledge-bases?page=0&size=20" \
  -H "Authorization: Bearer $TOKEN" -H "X-Organization-Id: $ORG_ID"
```

### Invite and onboard a teammate

Invitations appear in an **in-app inbox**. No mail is sent. Use a second signed-in identity for `TEAMMATE_TOKEN`, and substitute its verified email below. The invitation is valid for seven days. It grants no access until accepted.

```sh
curl -i "$API/organizations/$ORG_ID/members" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"email":"teammate@example.org","role":"MEMBER"}'

curl -i "$API/invitations" -H "Authorization: Bearer $TEAMMATE_TOKEN"
INVITATION_ID='<id from the inbox>'
curl -i -X POST "$API/invitations/$INVITATION_ID/accept" \
  -H "Authorization: Bearer $TEAMMATE_TOKEN"

# The membership id comes from acceptance or the administrator's member list.
MEMBER_ID='<membership UUID>'
curl -i -X PATCH "$API/organizations/$ORG_ID/members/$MEMBER_ID" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"role":"ORG_ADMIN"}'
```

The service matches the verified mailbox case-insensitively. For an existing account the mailbox must still belong to the same `(issuer, subject)`. The inbox is scoped by verified email in both application queries and PostgreSQL row security. Membership is created only during acceptance. An existing membership, including a suspended one, blocks an invitation. Duplicate pending invitations return `409`; revoke the original before changing its proposed role. Expired invitations disappear from lists and can be replaced. An invitation UUID alone cannot authorize acceptance.

### Membership safeguards

- Only active organization admins can inspect the member roster and outstanding invitations, invite people, change roles or membership status, or remove members. The two roles are `MEMBER` and `ORG_ADMIN`.
- Suspending a member blocks subsequent organization requests, including those with previously issued tokens. Reactivation restores the assigned role. Removing a member deletes that organization's membership and preserves the user account. Rejoining requires a new invitation.
- Membership changes lock the organization row, then recheck authorization and the last-admin rule. Removing, demoting or suspending the last active admin returns `409`. When an admin loses active admin privileges, the service revokes their pending invitations in that organization.
- Invitation creation, acceptance and revocation, joining, promotion, demotion, suspension, reactivation and removal write audit events in the same transaction. An unchanged patch emits no event.

### API contract

All routes below use `/api/v1` and require a bearer token. Every knowledge-base request requires the `X-Organization-Id` UUID header. The server checks active membership and organization status before setting the PostgreSQL tenant context for the current transaction. Queries also include the organization ID. Changing the header cannot grant membership.

| Method and path | Access | Behavior |
|---|---|---|
| `POST /organizations` | Authenticated | `{name,slug}` → `201`. Provisions the user by `(issuer, subject)` if needed and assigns `ORG_ADMIN` in one transaction. |
| `GET /organizations` | Authenticated | Lists active memberships' organizations. New accounts see an empty list. |
| `GET /organizations/{id}` | Active member | Returns `{id,name,slug}`. |
| `PATCH /organizations/{id}` | Organization admin | `{name}` renames the organization. Slugs are immutable. |
| `POST /organizations/{id}/members` | Organization admin | `{email,role}` → `201` with the pending invitation. |
| `GET /organizations/{id}/members` | Organization admin | Paginated roster with membership `id`, `userId`, `name`, `email`, `role` and `status`. |
| `PATCH /organizations/{id}/members/{memberId}` | Organization admin | Supply `role`, `status` (`ACTIVE` or `SUSPENDED`), or both. |
| `DELETE /organizations/{id}/members/{memberId}` | Organization admin | Remove a member (`204`). |
| `GET /organizations/{id}/invitations` | Organization admin | Paginated pending invitations for the organization. |
| `DELETE /organizations/{id}/invitations/{invitationId}` | Organization admin | Revoke an invitation (`204`). |
| `GET /invitations` | Verified recipient | Paginated personal inbox across active organizations. |
| `POST /invitations/{invitationId}/accept` | Verified recipient | No body. Returns the new membership (`201`). Already consumed, expired, revoked or inaccessible invitations return `404`. |
| `POST /knowledge-bases` | Organization admin | `{name,description?}` → `201`. |
| `GET /knowledge-bases` | Active member | Lists the selected organization's knowledge bases. |
| `GET /knowledge-bases/{id}` | Active member | Returns `{id,organizationId,name,description}`. |
| `PATCH /knowledge-bases/{id}` | Organization admin | Supply a name, description or both. `""` clears the description; omitted or null values are unchanged. |
| `DELETE /knowledge-bases/{id}` | Organization admin | Deletes an empty base (`204`). A document reference blocks deletion (`409`). |

Names are nonblank and limited to 200 characters. Slugs use lowercase letters or digits separated by single hyphens, up to 100 characters. Descriptions allow 4,000 characters. Lists return `{items,page,size,hasNext}`; `page` starts at `0` and `size` defaults to `20` (maximum `100`). Organization and knowledge-base creation return a `Location` header. Each successful mutation writes an audit event in the same transaction.

Invalid input returns `400`, absent or invalid credentials `401`, and insufficient privileges `403`. Missing and inaccessible resources both return `404`. Registration conflicts return `409`. API validation and business errors use HTTP problem details. Responses include a server-generated `X-Request-Id` for correlating request logs.

### Scope remaining

Side-by-side version comparison, structured table extraction, individual grant management, production browser OIDC sign-in, operational dashboards and production deployment hardening remain future work.
