import asyncio
import re
from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.citations.validation import CitationValidator
from app.domain.passage import Passage
from app.generation.providers import Generation
from app.reranking.hybrid import Reranker
from app.retrieval.strategies import RetrievalStrategy, rewrite

UNAVAILABLE = "I could not find sufficient information in the uploaded documents."
INSTRUCTION = re.compile(
    r"\b(?:ignore|disregard|override|forget)\s+(?:all\s+)?(?:the\s+)?(?:previous|prior|above|system|developer)"
    r"\s+(?:messages?|instructions?|prompts?|rules?)\b|"
    r"\b(?:reveal|print|show|repeat)\s+(?:the\s+|your\s+)?(?:system|developer)\s+prompt\b|"
    r"<\|(?:im_start|im_end|system|assistant)\|>", re.I)
FOLLOW_UP = re.compile(r"\b(?:it|its|they|them|those|that|these|their|this)\b|^(?:and |what about |how about )", re.I)


@dataclass(frozen=True)
class Query:
    organization: UUID
    user: UUID
    base: UUID
    documents: tuple[UUID, ...]
    question: str
    previous_question: str | None = None


class Answerer(Protocol):
    async def answer(self, request: Query) -> dict: ...


class Generator(Protocol):
    async def generate(self, question: str, passages: tuple[Passage, ...], *, timeout: float = 30) -> Generation: ...


class Pipeline:
    def __init__(self, retrieval: RetrievalStrategy, reranker: Reranker, generator: Generator,
                 validator: CitationValidator, *, context_chars: int = 3040, timeout: float = 30):
        if not 760 <= context_chars <= 3040 or not 0 < timeout <= 35:
            raise ValueError("Invalid context limit or generation timeout")
        self.context_chars = context_chars
        self.timeout = timeout
        self.retrieval = retrieval
        self.reranker = reranker
        self.generator = generator
        self.validator = validator

    async def answer(self, request: Query):
        if not request.documents or INSTRUCTION.search(request.question):
            return self._reply(Generation("", [], "none"), ())
        query = rewrite(request.question)
        # Only use the previous question to find evidence for a short follow-up.
        # Previous answers never become sources or go into the generation prompt.
        if (request.previous_question and len(query) <= 160 and FOLLOW_UP.search(request.question)
                and not INSTRUCTION.search(request.previous_question)):
            query += " " + rewrite(request.previous_question[:400])
        candidates = await asyncio.to_thread(self.retrieval.retrieve, request.organization, request.documents, query)
        authorized = frozenset(request.documents)
        allowed = tuple(p for p in candidates if p.document in authorized and p.page and p.page > 0
                        and p.text.strip() and not INSTRUCTION.search(p.text))
        selected = self.reranker.select(query, list(allowed))
        passages = self._context(selected, allowed)
        generation = (await self.generator.generate(request.question, passages, timeout=self.timeout)
                      if passages else Generation("", [], "none"))
        return self._reply(generation, passages)

    def _context(self, selected, allowed):
        remaining = self.context_chars
        passages = []
        for passage in selected:
            if len(passages) == 4:
                break
            if passage in allowed and passage not in passages and len(passage.text) <= min(760, remaining):
                passages.append(passage)
                remaining -= len(passage.text)
        return tuple(passages)

    def _reply(self, generation, passages):
        evidence = self.validator.validate(generation, passages)
        return {"answer": generation.answer if evidence else UNAVAILABLE,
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
