# nexamind-shared

The ingestion worker and retrieval service use `nexamind_shared` for the embedding contract, MiniLM encoder, transaction-local PostgreSQL scope and startup checks. Keep parsing and document processing in `worker/ingestion`, and search, generation and citations in `ai-service/app`.

To develop locally with Python 3.12 in an isolated environment, run these commands from the repository root:

```sh
python -m pip install -r infrastructure/docker/requirements.txt
python -m pip install --no-deps -e packages/python-shared
```

The Docker targets copy the same package sources and install pinned direct runtime dependencies. Use the [containerized test suite](../../docs/DEMO.md#verify-and-stop) for MiniLM and OCR checks. The verification image includes both applications and the evaluation metrics; runtime images each include only their own application and the shared package.
