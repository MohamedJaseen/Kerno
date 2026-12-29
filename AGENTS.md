# NexaMind development

- Work on the explicitly requested session(s). Keep [SESSION_TRACKER.md](SESSION_TRACKER.md) and the affected API documentation current.
- Use `frontend/`, `backend/`, `ai-service/` and `worker/` for application code. Leave `legacy/` outside active builds. Read the additional frontend instructions before changing Next.js code.
- Route browser business calls through Spring. Enforce membership and document grants before retrieval and after generation. Keep transaction-local tenant scope and explicit identifier predicates.
- Keep controllers thin, domain logic framework-free, and persistence and SDKs in adapters. Reuse shared Python code through `packages/python-shared`. Add contract tests when introducing a provider.
- Add new Flyway migrations for schema changes. Never rewrite an applied migration. Never commit credentials, tokens, original documents, local models or virtual environments.
- Run `mvn clean verify` from `backend`, `npm run lint` and `npm run build` from `frontend`, and the containerized Python tests in [docs/DEMO.md](docs/DEMO.md). Use the live smoke tests for service changes. Preserve named volumes.
