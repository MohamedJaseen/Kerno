FROM python:3.12-slim-bookworm AS dependencies
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
WORKDIR /service
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr libgomp1 && rm -rf /var/lib/apt/lists/*
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
FROM dependencies AS application
COPY models/ models/
COPY nexa/ nexa/
COPY tests/ tests/
USER 10001
CMD ["uvicorn","nexa.bootstrap:create_app","--factory","--host","0.0.0.0","--port","8000","--no-access-log"]
