# nexamind-shared

The ingestion worker and FastAPI use `nexamind_shared` for PDF/TXT parsing, page and chunk types, configurable splitting, MiniLM embeddings, transaction-local PostgreSQL scope and startup checks. Keep OCR, job leases and indexing in `worker/ingestion`, and HTTP processing, search, generation and citations in `ai-service/app`.

To develop locally with Python 3.12 in an isolated environment, run these commands from the repository root:

```sh
python -m pip install -r infrastructure/docker/requirements.txt
python -m pip install --no-deps -e packages/python-shared
```

The Docker targets copy the same package sources and install pinned direct runtime dependencies. Use the [containerized test suite](../../docs/DEMO.md#verify-and-stop) for MiniLM and OCR checks. The verification image includes both applications and the evaluation metrics; runtime images each include only their own application and the shared package.

`configured_encoder` supports the default ONNX export and an optional native Sentence Transformers installation. Both use local, checksum-verified MiniLM files and must pass the same embedding contract. See [model setup and testing](../../docs/DEMO.md#embeddings-and-semantic-search) for the CPU images.
