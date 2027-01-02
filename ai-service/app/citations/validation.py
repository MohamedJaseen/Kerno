from typing import Protocol

from app.generation.providers import Generation
from app.retrieval.strategies import Passage


class CitationValidator(Protocol):
    def validate(self, generation: Generation, passages: tuple[Passage, ...]) -> list[dict]: ...


class ExactQuotes:
    def validate(self, generation: Generation, passages: tuple[Passage, ...]) -> list[dict]:
        citations = {}
        if len(generation.evidence) > 4:
            return []
        for index, quote in generation.evidence:
            if type(index) is not int or not 0 <= index < len(passages):
                return []
            passage = passages[index]
            if index in citations or not isinstance(quote, str) or not quote.strip() or quote not in passage.text:
                return []
            citations[index] = {"documentId": str(passage.document), "chunkId": str(passage.chunk),
                                "page": passage.page, "quote": quote, "score": passage.similarity}
        # An authentic citation alone does not make an unrelated model claim safe.
        # Each answer line must be copied from one of the verified quotes.
        quotes = [c["quote"].casefold() for c in citations.values()]
        for line in generation.answer.splitlines():
            claim = line.strip().rstrip(".").casefold()
            if not claim or not any(claim in quote for quote in quotes):
                return []
        return list(citations.values())
