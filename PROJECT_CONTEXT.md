# NexaMind AI

The Git root contains a Next.js browser client, a Spring Boot modular monolith, a private FastAPI retrieval service, and a RabbitMQ ingestion worker. Start with [the demo](docs/DEMO.md). [Architecture](ARCHITECTURE.md) covers provider boundaries. [Session history](SESSION_TRACKER.md) records the implemented scope.

Spring owns authentication, authorization, persistent business state, migrations and job creation. It computes readable versions from current membership and grants. The worker processes one immutable version per job; the reader uses only the authorized version set. Both Python processes import `nexamind_shared` from `packages/python-shared`. They share parsing, chunking, the tokenizer, embedding implementation, database scoping and startup validation. Their runtime images contain separate application packages.

The active demo project is `nexamind-demo`. Keep its `.demo` folder and Docker volumes together. Previously provisioned core volumes can be selected using `docker compose -p enterprise-ai-platform` with the original `.env`. The root Compose file runs only the core dependencies. The pipeline overlay adds the internal services and API.

`legacy/` contains archived starter examples excluded from builds. `docs/original-proposal.md` preserves the initial proposal. Follow the root README for current paths, capabilities and commands.
