# NexaMind AI

## Session 1 · Organization and knowledge-base API

This Spring Boot service registers organizations and manages knowledge bases. It uses Java 21, Spring Security, Spring Data JPA, Flyway and PostgreSQL 16 with pgvector. An external OIDC provider authenticates people. The API stores organization roles in PostgreSQL.

### Run the isolated end-to-end tests

Start Docker and run these commands from `enterprise-ai-platform` with JDK 21 and Maven installed:

```sh
cd backend
mvn verify
```

No `.env`, hosted identity provider or existing database is required. Testcontainers starts a disposable pgvector database, creates the runtime role, and runs migrations V1–V7. `TenantApiTest` starts the real HTTP server and uses a temporary signing key and loopback JWKS endpoint. It checks token validation, onboarding and rollback, pagination, role and status changes, cross-organization requests, audit events, deletion rules and database row security on a reused connection. Docker is required for these checks.

### Run against a persistent development database

1. From `enterprise-ai-platform`, copy `.env.example` to `.env` **only if the file does not already exist**. For an existing installation preserve its database settings and add the missing variables. Set distinct random `POSTGRES_PASSWORD`, `API_DB_PASSWORD` and `RABBITMQ_PASSWORD` values. Compose validates all three even if you start only PostgreSQL. Keep `.env` private. Use simple unquoted values compatible with both Compose and Java properties.
2. Configure `OIDC_ISSUER` (exact issuer URL), `OIDC_JWKS_URI` (the provider's public signing key endpoint) and `OIDC_AUDIENCE` (a dedicated API audience, default `nexamind-api`). Use HTTPS. Configure the provider to issue RS256 JWT **access tokens** with `iss`, `aud`, `sub` and `exp`. The initial organization registration also requires `email`, boolean `email_verified: true` and `name`. The application never handles user passwords.
3. Run `docker compose up -d --wait postgres`. The default host port is `5433`; the container listens on `5432`. `DB_URL` overrides the derived JDBC URL if present.
4. **Only for a database volume initialized before session 1:** back up the database first. The container runs init scripts only on a fresh volume. After recreating the container with the updated Compose settings, run the following once if the `nexamind_api` role does not exist:

   ```sh
   docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/01-create-api-role.sql'
   ```

   V7 leaves earlier `users` rows without an issuer. Verify these identities with the provider before assigning `identity_issuer` to existing subjects. Email alone cannot claim an account.
5. In `backend`, run `mvn spring-boot:run`. Flyway connects as `POSTGRES_USER` for migrations; application queries run as `nexamind_api`, a separate role without superuser or `BYPASSRLS` privileges. Check `GET http://127.0.0.1:8080/actuator/health`. In production run migrations separately, set `SPRING_FLYWAY_ENABLED=false` on the API and keep migration credentials out of its environment.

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

### API contract

All routes below use `/api/v1` and require a bearer token. Every knowledge-base request requires the `X-Organization-Id` UUID header. The server checks active membership and organization status before setting the PostgreSQL tenant context for the current transaction. Queries also include the organization ID. Changing the header cannot grant membership.

| Method and path | Access | Behavior |
|---|---|---|
| `POST /organizations` | Authenticated | `{name,slug}` → `201`. Provisions the user by `(issuer, subject)` if needed and assigns `ORG_ADMIN` in one transaction. |
| `GET /organizations` | Authenticated | Lists active memberships' organizations. New accounts see an empty list. |
| `GET /organizations/{id}` | Active member | Returns `{id,name,slug}`. |
| `PATCH /organizations/{id}` | Organization admin | `{name}` renames the organization. Slugs are immutable. |
| `POST /knowledge-bases` | Organization admin | `{name,description?}` → `201`. |
| `GET /knowledge-bases` | Active member | Lists the selected organization's knowledge bases. |
| `GET /knowledge-bases/{id}` | Active member | Returns `{id,organizationId,name,description}`. |
| `PATCH /knowledge-bases/{id}` | Organization admin | Supply a name, description or both. `""` clears the description; omitted or null values are unchanged. |
| `DELETE /knowledge-bases/{id}` | Organization admin | Deletes an empty base (`204`). A document reference blocks deletion (`409`). |

Names are nonblank and limited to 200 characters. Slugs use lowercase letters or digits separated by single hyphens, up to 100 characters. Descriptions allow 4,000 characters. Lists return `{items,page,size,hasNext}`; `page` starts at `0` and `size` defaults to `20` (maximum `100`). Creation returns a `Location` header. Each successful mutation writes an audit event in the same transaction.

Invalid input returns `400`, absent or invalid credentials `401`, and insufficient privileges `403`. Missing and inaccessible resources both return `404`. Registration conflicts return `409`. API validation and business errors use HTTP problem details. Responses include a server-generated `X-Request-Id` for correlating request logs.

### Next session

The next suggested increment is invitation acceptance and member administration, including last-admin safeguards and audit events. There are no public document or RAG endpoints yet. Before exposing documents, add document-level authorization and explicit runtime grants. The existing document membership check alone is insufficient. Ingestion, retrieval, AI answers, usage reporting and the UI remain future work.
