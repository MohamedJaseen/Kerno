# Session tracker

| Session | Delivered |
| --- | --- |
| 1 | JWT verification, tenant onboarding and knowledge-base APIs |
| 2 | Invitation inbox, membership administration and last-admin protection |
| 3 | Private versioned documents, ingestion, retrieval, citations, history, usage and UI |
| 4 | SOLID provider boundaries, shared behavioral contracts and architecture tests |
| 5 | Bounded dispatch, scoped query limits, immutable uploads, batched persistence, startup validation and recovery procedures |
| 6 | Monorepo layout, Java feature packages, shared Python package, separate image targets, CI and operational documentation |

Phases 5 and 6 were requested together. Production OIDC browser sign-in, managed service identities, hosted-provider acceptance testing and production rollout remain open. No later session has started.

## Phase 5–6 verification

- `mvn clean verify`: 48 tests passed, including ArchUnit, provider contracts, dispatch exhaustion and tenant integration tests. Flyway applied V1–V11 in a disposable database and upgraded the existing demo to V11.
- The isolated Docker verification image passed 50 Python tests, including OCR, MiniLM, ingestion event validation, circuit recovery and retrieval isolation. The shared Python wheel built successfully. Hosted chat used a mock HTTP transport.
- Frontend lint and production build passed. The browser smoke test covered sign-in, cited answers, feedback, upload, deletion, draft retention, mobile layout and sign-out.
- The [live workflow](docs/DEMO.md#verify-and-stop) passed through the Next.js proxy, including all three search strategies, document grants and revocation. The outbox replay script was verified with a synthetic event inside a rolled-back transaction.
- Both Compose configurations validated with generated demo settings. The optional host-run core profile needs its own database and Redis credentials and OIDC configuration. The GitHub Actions workflow has only been checked locally.
