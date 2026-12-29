from dataclasses import dataclass
from typing import Protocol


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
