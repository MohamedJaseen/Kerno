from dataclasses import dataclass
from typing import Protocol
from uuid import UUID
import re

from .database import scoped
from .embedding import EmbeddingProvider


@dataclass(frozen=True)
class Passage:
    chunk: UUID
    document: UUID
    page: int
    text: str
    similarity: float
    keyword: float


class RetrievalStrategy(Protocol):
    def retrieve(self, org: UUID, docs: list[UUID], query: str) -> list[Passage]: ...


class PostgresHybrid:
    def __init__(self, connection, encoder: EmbeddingProvider):
        self.connection = connection
        self.encoder = encoder

    def retrieve(self, org, docs, query):
        vector = str(self.encoder.encode([query])[0])
        with self.connection() as db, scoped(db, org, docs):
            params = {"org": org, "docs": docs, "q": query, "v": vector}
            rows = db.execute("""
                WITH semantic AS (
                    SELECT id FROM document_chunks WHERE organization_id=%(org)s
                    AND document_id=ANY(%(docs)s) AND embedding IS NOT NULL
                    ORDER BY embedding <=> %(v)s::vector LIMIT 24
                ), lexical AS (
                    SELECT id FROM document_chunks WHERE organization_id=%(org)s
                    AND document_id=ANY(%(docs)s)
                    AND to_tsvector('english',content) @@ websearch_to_tsquery('english',%(q)s)
                    ORDER BY ts_rank_cd(to_tsvector('english',content),websearch_to_tsquery('english',%(q)s)) DESC
                    LIMIT 24
                )
                SELECT id, document_id, page_number, content, 1-(embedding <=> %(v)s::vector) similarity,
                       ts_rank_cd(to_tsvector('english',content),websearch_to_tsquery('english',%(q)s)) keyword
                FROM document_chunks WHERE organization_id=%(org)s AND document_id=ANY(%(docs)s)
                AND id IN (SELECT id FROM semantic UNION SELECT id FROM lexical)
                """, params).fetchall()
        return [Passage(r["id"], r["document_id"], r["page_number"], r["content"],
                        r["similarity"] or 0, r["keyword"]) for r in rows]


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
