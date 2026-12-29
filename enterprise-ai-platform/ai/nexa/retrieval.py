from dataclasses import dataclass, replace
from typing import Protocol
from uuid import UUID
import re

from .contracts import EmbeddingProvider, ProviderFailure


@dataclass(frozen=True)
class Passage:
    chunk: UUID
    document: UUID
    page: int
    text: str
    similarity: float
    keyword: float


class RetrievalStrategy(Protocol):
    def retrieve(self, org: UUID, docs: tuple[UUID, ...], query: str) -> list[Passage]:
        """Unique scoped passages; empty scope returns [] without provider calls."""
        ...


class VectorRepository(Protocol):
    def nearest(self, org: UUID, docs: tuple[UUID, ...], vector: list[float]) -> list[Passage]: ...


class KeywordSearchRepository(Protocol):
    def matching(self, org: UUID, docs: tuple[UUID, ...], query: str) -> list[Passage]: ...


class SemanticSearch:
    def __init__(self, repository: VectorRepository, encoder: EmbeddingProvider):
        self.repository = repository
        self.encoder = encoder

    def retrieve(self, org, docs, query):
        if not docs:
            return []
        if not query.strip():
            raise ValueError("Blank query")
        vector, = self.encoder.encode([query])
        return self.repository.nearest(org, docs, vector)


class KeywordSearch:
    def __init__(self, repository: KeywordSearchRepository):
        self.repository = repository

    def retrieve(self, org, docs, query):
        if not docs:
            return []
        if not query.strip():
            raise ValueError("Blank query")
        return self.repository.matching(org, docs, query)


class HybridSearch:
    def __init__(self, semantic: RetrievalStrategy, lexical: RetrievalStrategy):
        self.semantic = semantic
        self.lexical = lexical

    def retrieve(self, org, docs, query):
        if not docs:
            return []
        hits = {p.chunk: p for p in self.semantic.retrieve(org, docs, query)}
        for passage in self.lexical.retrieve(org, docs, query):
            match = hits.get(passage.chunk)
            if match and (match.document, match.page, match.text) != (passage.document, passage.page, passage.text):
                raise ProviderFailure("Inconsistent passage identity")
            hits[passage.chunk] = replace(match, keyword=passage.keyword) if match else passage
        return list(hits.values())


def rewrite(question: str) -> str:
    normalized = " ".join(question.split())
    return re.sub(r"^(?:please |could you |can you )?(?:tell me about |explain |what is |what are )",
                  "", normalized, flags=re.I).strip(" ?") or normalized


def terms(text: str) -> set[str]:
    ignored = {"this", "that", "these", "what", "when", "which", "where", "with", "does", "from", "about", "have"}
    return set(re.findall(r"\b\w{4,}\b", text.casefold())) - ignored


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


def evaluate(results: list[list[UUID]], expected: list[set[UUID]]) -> dict[str, float]:
    """Mean recall and reciprocal rank at the supplied cutoff on labeled queries."""
    if not expected or any(not ids for ids in expected):
        raise ValueError("Each query needs relevance labels")
    recall = reciprocal = 0.0
    for hits, labels in zip(results, expected, strict=True):
        recall += len(set(hits) & labels) / len(labels)
        reciprocal += next((1 / rank for rank, hit in enumerate(hits, 1) if hit in labels), 0)
    return {"recall": recall / len(expected), "mrr": reciprocal / len(expected)}
