from dataclasses import replace
from typing import Protocol
from uuid import UUID
import re

from app.domain.passage import Passage
from nexamind_shared.contracts import EmbeddingProvider, ProviderFailure, checked_vectors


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
        vector, = checked_vectors(self.encoder.encode([query]), 1)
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
