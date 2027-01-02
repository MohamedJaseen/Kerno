"""Composition root for the internal HTTP service. Each app owns its clients."""
from contextlib import asynccontextmanager
import json
import os
from pathlib import Path

import httpx
from redis.asyncio import Redis

from app.application.answering import CachedAnswers, Pipeline
from app.application.processing import DocumentProcessing
from app.application.search import DocumentSearch
from app.api.routes import application
from app.infrastructure.chat import ChatCompletions
from app.infrastructure.circuit import HostedCircuit
from app.citations.validation import ExactQuotes
from nexamind_shared.database import connect
from nexamind_shared.embedding import configured_chunks, configured_encoder
from nexamind_shared.parsing import PdfParser, TextParser
from nexamind_shared.settings import require, validate_database, validate_endpoint
from app.generation.providers import Extractive
from app.generation.prompts import grounded_prompt
from app.infrastructure.redis_adapters import RedisAnswerCache, RedisRateLimiter
from app.reranking.hybrid import HybridReranker
from app.retrieval.strategies import HybridSearch, KeywordSearch, SemanticSearch
from app.infrastructure.search_postgres import PostgresSearch


def search(mode: str, repository=None, encoder=None):
    repository = repository or PostgresSearch(connect)
    if mode == "keyword":
        return KeywordSearch(repository)
    if mode not in {"semantic", "hybrid"}:
        raise ValueError("Unknown retrieval strategy")
    semantic = SemanticSearch(repository, encoder or configured_encoder(Path("models"), os.environ))
    if mode == "semantic":
        return semantic
    return HybridSearch(semantic, KeywordSearch(repository))


def create_app():
    validate_database(os.environ, "nexamind_rag")
    require(os.environ, "REDIS_HOST", "REDIS_PASSWORD", "RAG_TOKEN")
    mode = os.getenv("RETRIEVAL_STRATEGY", "hybrid")
    timeout = float(os.getenv("LLM_TIMEOUT_SECONDS", "30"))
    context_chars = int(os.getenv("RAG_CONTEXT_CHARS", "3040"))
    model = os.getenv("LLM_MODEL", "").strip()
    if model or os.getenv("LLM_BASE_URL") or os.getenv("LLM_API_KEY"):
        require(os.environ, "LLM_MODEL", "LLM_BASE_URL", "LLM_API_KEY")
        url = os.environ["LLM_BASE_URL"]
        validate_endpoint(url, allow_http=url == "http://local-llm:8080/v1/")
        if any(c.isspace() for c in os.environ["LLM_API_KEY"]):
            raise ValueError("Invalid LLM_API_KEY")
    processing = DocumentProcessing({"application/pdf": PdfParser(), "text/plain": TextParser()},
                                    configured_chunks(Path("models"), os.environ),
                                    int(os.getenv("DOCUMENT_MAX_BYTES", "8388608")))
    repository = PostgresSearch(connect)
    encoder = configured_encoder(Path("models"), os.environ)
    retrieval = search(mode, repository, encoder)
    client = None
    if model:
        client = httpx.AsyncClient(base_url=url, timeout=timeout, trust_env=False,
                                   headers={"Authorization": "Bearer " + os.environ["LLM_API_KEY"]})
        generator = HostedCircuit(ChatCompletions(client, model, grounded_prompt))
    else:
        generator = Extractive()
    redis = Redis(host=os.environ["REDIS_HOST"], password=os.environ["REDIS_PASSWORD"],
                  socket_timeout=3, socket_connect_timeout=3)
    namespace = json.dumps(["v3", mode, model, context_chars, os.getenv("LLM_BASE_URL", "") if model else ""])
    pipeline = Pipeline(retrieval, HybridReranker(), generator, ExactQuotes(),
                        context_chars=context_chars, timeout=timeout)
    limiter = RedisRateLimiter(redis)
    service = CachedAnswers(pipeline, RedisAnswerCache(redis, namespace), limiter)
    documents = DocumentSearch(repository, encoder, limiter, float(os.getenv("SEARCH_MIN_SIMILARITY", "0.40")))

    @asynccontextmanager
    async def lifespan(app):
        try:
            yield
        finally:
            try:
                await redis.aclose()
            finally:
                if client is not None:
                    await client.aclose()

    return application(service, os.environ["RAG_TOKEN"], processing, documents, lifespan)
