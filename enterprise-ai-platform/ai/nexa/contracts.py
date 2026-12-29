"""Provider-independent values and boundaries shared by indexing and retrieval."""
from dataclasses import dataclass
from typing import Protocol


class ProviderFailure(Exception):
    """Unavailable dependency or malformed provider response. Never expose raw input."""


class EmbeddingProvider(Protocol):
    def encode(self, texts: list[str]) -> list[list[float]]:
        """One finite normalized 384-vector per input in order; [] for an empty batch."""
        ...


@dataclass(frozen=True)
class Page:
    number: int
    text: str
    ocr: bool = False


class DocumentParser(Protocol):
    def pages(self, content: bytes) -> list[Page]:
        """Ordered one-based pages. Invalid documents raise ValueError."""
        ...


class ChunkingStrategy(Protocol):
    def split(self, pages: list[Page]) -> list[Page]:
        """Nonempty passages with original page and OCR provenance or ValueError."""
        ...
