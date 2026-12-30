import asyncio
from dataclasses import dataclass
import math
from typing import Protocol
from uuid import UUID

from app.application.answering import RateLimited, RateLimiter
from nexamind_shared.contracts import EmbeddingProvider, ProviderFailure, checked_vectors


@dataclass(frozen=True)
class Match:
    chunkId: UUID
    documentId: UUID
    similarity: float


class CosineRepository(Protocol):
    def top_five(self, org: UUID, base: UUID, docs: tuple[UUID, ...], vector: list[float]) -> list[Match]: ...


class DocumentSearch:
    """Pure cosine search. Spring resolves the returned IDs to currently readable text."""
    def __init__(self, repository: CosineRepository, encoder: EmbeddingProvider,
                 limiter: RateLimiter, minimum: float = 0.4):
        if not 0 < minimum <= 1:
            raise ValueError("SEARCH_MIN_SIMILARITY must be greater than zero and at most one")
        self.repository = repository
        self.encoder = encoder
        self.limiter = limiter
        self.minimum = minimum

    async def search(self, org: UUID, user: UUID, base: UUID, docs: tuple[UUID, ...], query: str):
        if not docs:
            return []
        if not await self.limiter.allow(org, user):
            raise RateLimited()
        return await asyncio.to_thread(self._find, org, base, docs, query)

    def _find(self, org, base, docs, query):
        vector, = checked_vectors(self.encoder.encode([query.strip()]), 1)
        hits = self.repository.top_five(org, base, docs, vector)
        if len(hits) > 5 or any(hit.documentId not in docs or not math.isfinite(hit.similarity)
                                or abs(hit.similarity) > 1 for hit in hits):
            raise ProviderFailure("Invalid search result")
        return [hit for hit in hits if hit.similarity >= self.minimum]
