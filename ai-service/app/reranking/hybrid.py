from typing import Protocol
from uuid import UUID

from app.retrieval.strategies import Passage, terms


def fuse(passages: list[Passage]) -> dict[UUID, float]:
    scores = {p.chunk: 0.0 for p in passages}
    for field in ("similarity", "keyword"):
        ranked = sorted(passages, key=lambda p: getattr(p, field), reverse=True)
        for rank, passage in enumerate(ranked, 1):
            if getattr(passage, field) > 0:
                scores[passage.chunk] += 1 / (60 + rank)
    return scores


class Reranker(Protocol):
    def select(self, query: str, passages: list[Passage]) -> list[Passage]: ...


class HybridReranker:
    def select(self, query, passages):
        scores = fuse(passages)
        keywords = terms(query)

        def score(p):
            coverage = len(terms(p.text) & keywords) / max(1, len(keywords))
            return scores[p.chunk] * 10 + p.similarity + coverage * 0.25

        relevant = [p for p in passages if p.similarity >= 0.32 or p.keyword > 0]
        return sorted(relevant, key=score, reverse=True)[:4]
