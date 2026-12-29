from typing import Protocol

from app.generation.providers import Generation
from app.retrieval.strategies import Passage


class CitationValidator(Protocol):
    def validate(self, generation: Generation, passages: tuple[Passage, ...]) -> list[dict]: ...


class ExactQuotes:
    def validate(self, generation: Generation, passages: tuple[Passage, ...]) -> list[dict]:
        citations = {}
        for index, quote in generation.evidence:
            if type(index) is not int or not 0 <= index < len(passages):
                return []
            passage = passages[index]
            if not isinstance(quote, str) or not quote.strip() or quote not in passage.text:
                return []
            citations[index] = {"documentId": str(passage.document), "chunkId": str(passage.chunk),
                                "page": passage.page, "quote": quote, "score": passage.similarity}
        return list(citations.values())
