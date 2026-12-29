"""Composition root for the internal HTTP service. Each app owns its clients."""
from contextlib import asynccontextmanager
import json
import os
from pathlib import Path

import httpx
from redis.asyncio import Redis

from .answering import CachedAnswers, Pipeline
from .api import application
from .chat import ChatCompletions
from .citations import ExactQuotes
from .database import connect
from .embedding import MiniLM
from .generation import Extractive
from .prompts import grounded_prompt
from .redis_adapters import RedisAnswerCache, RedisRateLimiter
from .retrieval import HybridReranker, HybridSearch, KeywordSearch, SemanticSearch
from .search_postgres import PostgresSearch


def search(mode: str):
    repository = PostgresSearch(connect)
    if mode == "keyword":
        return KeywordSearch(repository)
    if mode not in {"semantic", "hybrid"}:
        raise ValueError("Unknown retrieval strategy")
    semantic = SemanticSearch(repository, MiniLM(Path("models")))
    if mode == "semantic":
        return semantic
    return HybridSearch(semantic, KeywordSearch(repository))


def create_app():
    mode = os.getenv("RETRIEVAL_STRATEGY", "hybrid")
    retrieval = search(mode)
    model = os.getenv("LLM_MODEL", "")
    client = None
    if model:
        url = os.environ["LLM_BASE_URL"]
        if not url.startswith(("https://", "http://ollama:")):
            raise ValueError("Require HTTPS or a private Ollama service")
        client = httpx.AsyncClient(base_url=url, timeout=30, trust_env=False,
                                   headers={"Authorization": "Bearer " + os.environ["LLM_API_KEY"]})
        generator = ChatCompletions(client, model, grounded_prompt)
    else:
        generator = Extractive()
    redis = Redis(host="redis", password=os.environ["REDIS_PASSWORD"], socket_timeout=3, socket_connect_timeout=3)
    namespace = json.dumps(["v2", mode, model, os.getenv("LLM_BASE_URL", "") if model else ""])
    pipeline = Pipeline(retrieval, HybridReranker(), generator, ExactQuotes())
    service = CachedAnswers(pipeline, RedisAnswerCache(redis, namespace), RedisRateLimiter(redis))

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

    return application(service, os.environ["RAG_TOKEN"], lifespan)
