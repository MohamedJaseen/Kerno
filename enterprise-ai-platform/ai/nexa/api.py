import hashlib
import hmac
import json
import logging
import os
from pathlib import Path
from uuid import UUID

import httpx
import redis
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

from .database import connect
from .embedding import MiniLM
from .generation import ChatCompletions, CitationValidator, Extractive, Generation, TextGenerator
from .retrieval import HybridReranker, PostgresHybrid, Reranker, RetrievalStrategy, rewrite


class Scope(BaseModel):
    organizationId: UUID
    userId: UUID
    knowledgeBaseId: UUID
    documentIds: list[UUID] = Field(min_length=1, max_length=10000)


class Query(BaseModel):
    scope: Scope
    question: str = Field(min_length=1, max_length=1500)


class Pipeline:
    def __init__(self, retrieval: RetrievalStrategy, reranker: Reranker, generator: TextGenerator,
                 validator: CitationValidator):
        self.retrieval = retrieval
        self.reranker = reranker
        self.generator = generator
        self.validator = validator

    def answer(self, request: Query):
        scope = request.scope
        query = rewrite(request.question)
        candidates = self.retrieval.retrieve(scope.organizationId, scope.documentIds, query)
        passages = self.reranker.select(query, [p for p in candidates if p.document in scope.documentIds])
        generation = self.generator.generate(request.question, passages) if passages else Generation("", [], "none")
        evidence = self.validator.validate(generation, passages)
        return {"answer": generation.answer if evidence else "I couldn't find enough evidence in the available documents.",
                "citations": evidence, "model": generation.model,
                "inputTokens": generation.input_tokens, "outputTokens": generation.output_tokens}


def application(pipeline: Pipeline, cache, token: str, namespace: str):
    if len(token) < 32:
        raise ValueError("Internal credential too short")
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)

    @app.post("/answer")
    def answer(request: Query, authorization: str = Header(default="")):
        if not hmac.compare_digest(authorization.encode(), ("Bearer " + token).encode()):
            raise HTTPException(401)
        scope = request.scope
        rate = f"rate:{scope.organizationId}:{scope.userId}"
        try:
            count, _ = cache.pipeline().incr(rate).expire(rate, 60, nx=True).execute()
            if count > 30:
                raise HTTPException(429)
            # Scope includes the caller and the complete, freshly authorized version set.
            key = "answers:" + namespace + ":" + hashlib.sha256(request.model_dump_json().encode()).hexdigest()
            cached = cache.get(key)
            if cached:
                return {**json.loads(cached), "inputTokens": 0, "outputTokens": 0}
            result = pipeline.answer(request)
            cache.setex(key, 120, json.dumps(result))
            return result
        except HTTPException:
            raise
        except Exception as failure:
            logging.error("Retrieval failed: %s", type(failure).__name__)
            raise HTTPException(503, "Retrieval unavailable") from None

    return app


def create_app():
    model = os.getenv("LLM_MODEL", "")
    if model:
        url = os.environ["LLM_BASE_URL"]
        if not url.startswith(("https://", "http://ollama:")):
            raise ValueError("Require HTTPS or a private Ollama service")
        client = httpx.Client(base_url=url, timeout=30, trust_env=False,
                              headers={"Authorization": "Bearer " + os.environ["LLM_API_KEY"]})
        generator = ChatCompletions(client, model)
    else:
        generator = Extractive()
    cache = redis.Redis(host="redis", password=os.environ["REDIS_PASSWORD"], socket_timeout=3, socket_connect_timeout=3)
    pipeline = Pipeline(PostgresHybrid(connect, MiniLM(Path("models"))), HybridReranker(), generator, CitationValidator())
    return application(pipeline, cache, os.environ["RAG_TOKEN"], model or "extractive")
