# Security boundaries

Report issues privately to the repository maintainers. Include the affected version, component and a synthetic reproduction. Exclude credentials, tenant data, documents and raw production logs.

* Spring validates bearer identity and checks current organization membership. Roles come from PostgreSQL. Only administrators can mutate documents. New versions are private until explicitly shared.
* Use the effective tenant, user, knowledge base and version set for retrieval, caching, message visibility and citation validation. The API rechecks access before persisting an answer. Revocation cannot retract content already downloaded or copied.
* Use separate PostgreSQL runtime roles without superuser or RLS bypass. The worker receives job identifiers and checks them in a transaction. FastAPI reads scoped chunks. Restrict access to these internal services even on private networks.
* `.demo/` contains signing material, temporary user tokens and service credentials. Never publish this folder or use the demo issuer for a production deployment. Preserve secrets with their volumes. Refreshing a demo token leaves older tokens valid until expiry.
* The demo uses loopback HTTP for browser access, private Docker networking, shared MinIO and broker logins, and a static service bearer. Production requires TLS, separate storage and queue identities, rotated service credentials, a separate migration job and an approved OIDC flow. Keep management endpoints private.
* Hosted generation sends authorized excerpts to the configured vendor. Obtain approval before enabling it. Treat uploaded text as untrusted. Exact quote checks establish provenance; generated conclusions still require review.

See [operations](docs/OPERATIONS.md) and [contracts](contracts/README.md) for failure handling and data limits.
