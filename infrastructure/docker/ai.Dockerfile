ARG EMBEDDING_BACKEND=onnx
FROM python:3.12-slim-bookworm AS dependencies
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
WORKDIR /service
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr libgomp1 && rm -rf /var/lib/apt/lists/*
COPY infrastructure/docker/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

FROM dependencies AS onnx
COPY models/model.onnx models/tokenizer.json models/

FROM dependencies AS sdk-dependencies
RUN pip install --no-cache-dir --index-url https://download.pytorch.org/whl/cpu --no-deps torch==2.10.0+cpu
RUN pip install --no-cache-dir sentence-transformers==5.2.3 transformers==4.57.6

FROM sdk-dependencies AS sentence-transformers
# The numeric runtime UID has no home or passwd entry. Keep model caches on tmpfs.
ENV EMBEDDING_BACKEND=sentence-transformers HF_HUB_OFFLINE=1 HF_HOME=/tmp/huggingface \
    TORCHINDUCTOR_CACHE_DIR=/tmp/torchinductor
COPY models/ models/

FROM ${EMBEDDING_BACKEND} AS common
COPY packages/python-shared/nexamind_shared/ nexamind_shared/
USER 10001

FROM common AS worker
COPY worker/ingestion/ ingestion/
CMD ["python","-m","ingestion.worker"]

FROM common AS verification
COPY contracts/ingestion.schema.json contracts/
COPY ai-service/app/ app/
COPY worker/ingestion/ ingestion/
COPY evaluation/ evaluation/
COPY ai-service/tests/ tests/
COPY worker/tests/ tests/
CMD ["python","-m","unittest","discover","-s","tests","-v"]

FROM common AS rag
COPY ai-service/app/ app/
CMD ["uvicorn","app.bootstrap:create_app","--factory","--host","0.0.0.0","--port","8000","--no-access-log"]
