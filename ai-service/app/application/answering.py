import asyncio
from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.citations.validation import CitationValidator
from app.domain.passage import Passage
from app.generation.providers import Generation
from app.reranking.hybrid import Reranker
from app.retrieval.strategies import RetrievalStrategy, rewrite


@dataclass(frozen=True)
class Query:
    organization: UUID
    user: UUID
    base: UUID
    documents: tuple[UUID, ...]
    question: str


class Answerer(Protocol):
    async def answer(self, request: Query) -> dict: ...


class Generator(Protocol):
    async def generate(self, question: str, passages: tuple[Passage, ...], *, timeout: float = 30) -> Generation: ...


class Pipeline:
    def __init__(self, retrieval: RetrievalStrategy, reranker: Reranker, generator: Generator,
                 validator: CitationValidator):
        self.retrieval = retrieval
        self.reranker = reranker
        self.generator = generator
        self.validator = validator

    async def answer(self, request: Query):
        query = rewrite(request.question)
        candidates = await asyncio.to_thread(self.retrieval.retrieve, request.organization, request.documents, query)
        authorized = frozenset(request.documents)
        allowed = tuple(p for p in candidates if p.document in authorized)
        selected = self.reranker.select(query, list(allowed))
        # A ranker may reorder or drop candidates, never substitute text or identities.
        passages = tuple(p for p in selected if p in allowed)
        generation = (await self.generator.generate(request.question, passages)
                      if passages else Generation("", [], "none"))
        evidence = self.validator.validate(generation, passages)
        return {"answer": generation.answer if evidence else "I couldn't find enough evidence in the available documents.",
                "citations": evidence, "model": generation.model,
                "inputTokens": generation.input_tokens, "outputTokens": generation.output_tokens}


class AnswerCache(Protocol):
    async def get(self, request: Query) -> dict | None: ...
    async def put(self, request: Query, result: dict) -> None: ...


class RateLimiter(Protocol):
    async def allow(self, organization: UUID, user: UUID) -> bool: ...


class RateLimited(Exception):
    pass


class CachedAnswers:
    def __init__(self, pipeline: Answerer, cache: AnswerCache, limiter: RateLimiter):
        self.pipeline = pipeline
        self.cache = cache
        self.limiter = limiter

    async def answer(self, request: Query):
        if not await self.limiter.allow(request.organization, request.user):
            raise RateLimited()
        cached = await self.cache.get(request)
        if cached is not None:
            return {**cached, "inputTokens": 0, "outputTokens": 0}
        result = await self.pipeline.answer(request)
        await self.cache.put(request, result)
        return result
