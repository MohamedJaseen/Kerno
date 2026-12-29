# Document pipeline demo

Use a fresh Docker Compose project for this profile. It keeps demo credentials and volumes separate from the existing `.env` and development database. Requirements: Docker Desktop with Linux containers and Compose 2.24+, JDK 21, Maven, Python 3.12+, Node 22+ and npm. Use a CPU with AVX2. The first build downloads dependencies, the pinned MiniLM model and container images.

## Start

From the repository root:

```sh
python scripts/fetch_model.py
cd backend
mvn clean verify
cd ..
node scripts/demo.mjs --up
node scripts/smoke.mjs
cd frontend
npm ci
npm run build
npm run start -- --hostname 127.0.0.1
```

The default object store image is `quay.io/minio/minio:RELEASE.2025-09-07T16-13-09Z`. Set `MINIO_IMAGE` before the first `demo.mjs` run to use an existing compatible image. For a different API port, set `SERVER_PORT` before generating the demo and `NEXAMIND_API_ORIGIN` before the Next.js build. Set `API_ORIGIN` to the matching loopback URL for the smoke test.

The demo uses first-tier JVM compilation to reduce startup work on developer machines. Compose allows up to eight minutes for a cold start and returns as soon as the health checks pass. Reassess JVM settings for production throughput.

Open **http://127.0.0.1:3000**. Copy the contents of `.demo/admin.token` into the access token field. On Windows, from a second terminal at the repository root:

```powershell
Get-Content -Raw .demo/admin.token | Set-Clipboard
```

The smoke test creates a new Northstar Labs organization, People handbook base and a two-page text file. Ask **How many days of paid annual leave do employees receive?** The answer should include 27 days and a page 2 citation. The test leaves the original restricted to admins. Share it to grant active organization members access. Try `.demo/reader.token` in a separate tab, then restrict the file and try a new question.

The local fixture generates a private RSA key, random service credentials and three signed identities. No private key is mounted in the API. Tokens expire in two hours. Run `node scripts/demo.mjs` again to refresh them. Keep `.demo/` private and out of source control. In a real deployment use a trusted OIDC issuer and omit `DEMO_PUBLIC_KEY`.

The frontend keeps a bearer token in tab memory and routes `/api/v1/*` to Spring Boot. Refreshing signs out. Sign-in via authorization code and PKCE is still required for a production browser client.

## API and behavior

All paths below start with `/api/v1`. Supply `Authorization: Bearer …` and `X-Organization-Id: …`. Administrators can upload, change sharing, delete or retry. Active readers see only permitted versions.

| Request | Result |
| --- | --- |
| `POST /knowledge-bases/{base}/documents` | Multipart `file`; returns `202`. UTF-8 TXT/MD or PDF, 8 MiB max. Each upload is private. Reusing the same filename creates a new version. |
| `GET /knowledge-bases/{base}/documents` | Paginated visible versions and ingestion states. |
| `GET /documents/{id}` or `GET /documents/{id}/download` | Metadata or an attachment. Storage keys are never returned. |
| `PATCH /documents/{id}/permissions` | `{"shared":true}` grants read access to the member role for this version. `false` removes that grant. Older shared versions keep their own grants. |
| `POST /documents/{id}/retry` | Requeue a failed ingestion. |
| `DELETE /documents/{id}` | Delete metadata, chunks and jobs immediately; queue object deletion durably. |
| `POST /knowledge-bases/{base}/questions` | `{"question":"…"}` (1–1,500 characters) returns an answer, message ID and verified page excerpts. Only the latest readable ready version of each filename participates. An answer without citations is replaced with an abstention. |
| `GET /knowledge-bases/{base}/messages` | Personal history, latest 50 messages. Answers are withheld if their original authorized version set is no longer readable. |
| `POST /knowledge-bases/{base}/messages/{id}/feedback` | `{"helpful":true}` or `false` for a visible answer. |
| `GET /knowledge-bases/{base}/usage` | Personal organization totals for questions, generation tokens and estimated costs. |

The retrieval scope supports up to 10,000 distinct readable ready filenames per base. An oversized scope returns `409` for operations that use it. Asking with no ready documents or changing the authorized scope during generation also returns `409`. Throttling returns `429`; provider outages return `503`. See [wire contracts](../contracts/README.md) and [delivery recovery](OPERATIONS.md).

The worker supports up to 100 pages and 250,000 extracted characters. Form-feed characters separate text pages. PDF pages with no text layer use English Tesseract OCR. Semantic retrieval uses the CPU-quantized `sentence-transformers/all-MiniLM-L6-v2` model (Apache-2.0). The default local answer is an extracted sentence and uses no chat tokens. There is no hosted inference charge by default.

For generative answers configure `LLM_MODEL`, `LLM_BASE_URL` (HTTPS OpenAI-compatible endpoint ending in `/v1/`), `LLM_API_KEY`, `INPUT_USD_PER_MILLION` and `OUTPUT_USD_PER_MILLION` in the private stack environment. Recreate the affected services. Enabling this sends the question and selected private passages to the configured provider. Obtain data-processing approval first. Exact citation matching checks provenance; it cannot guarantee that every generated claim is entailed.

## Verify and stop

`RETRIEVAL_STRATEGY` defaults to `hybrid`. Set it to `semantic` or `keyword` in `.demo/stack.env` and rerun `node scripts/demo.mjs --up` to change the retrieval service. Keyword search skips query embedding. Ingestion continues to index vectors in all modes. The `--search-contract` flag below exercises all three strategies in the running demo container without changing its settings.

Each API smoke run creates an independent organization. For a browser check, run `node frontend/tests/browser-smoke.mjs` after seeding the demo and starting Next.js. It requires Playwright with Chromium installed; set `PLAYWRIGHT_PATH` to the absolute Playwright package directory if installed outside this project. It uses the first demo organization and deletes the temporary file it uploads.

```sh
docker build --target verification -f infrastructure/docker/ai.Dockerfile -t nexamind-tests:local .
docker run --rm --network none --read-only --tmpfs /tmp:size=128m nexamind-tests:local
node scripts/smoke.mjs --search-contract
docker compose -p nexamind-demo --env-file .demo/stack.env -f docker-compose.yml -f infrastructure/docker/compose.pipeline.yml down
```

Stop the Next.js process separately. Named volumes survive `down`. Preserve the matching `stack.env` and key. To rebuild the API first stop its container, rebuild the JAR, and run `node scripts/demo.mjs --up`. Do not attach this profile to a pre-migrated database without provisioning the Python roles and corresponding grants.

## Deployment limits

The overlay is a **local demonstration**. Internal calls use authenticated credentials on isolated Docker networks. The demo shares MinIO credentials between the API and worker and uses a single broker login. For production, issue separate least-privilege service credentials, enforce encrypted transport, keep migration secrets outside the API, replace the static internal bearer secret with short-lived service identity, sandbox untrusted file parsing, and add storage reconciliation for interrupted uploads. Only the API binds to a host port in the overlay, on loopback. No model, queue, database, storage or management endpoint is published.
