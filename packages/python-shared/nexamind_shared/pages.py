from dataclasses import dataclass
from typing import Protocol


@dataclass(frozen=True)
class Page:
    number: int
    text: str
    ocr: bool = False


@dataclass(frozen=True)
class Chunk:
    number: int  # One-based source page.
    text: str
    ocr: bool
    start: int   # Offsets in the cleaned page, with an exclusive end.
    end: int


class DocumentParser(Protocol):
    def pages(self, content: bytes) -> list[Page]:
        """Ordered one-based pages. Invalid documents raise ValueError."""
        ...


class ChunkingStrategy(Protocol):
    def split(self, pages: list[Page]) -> list[Chunk]:
        """Nonempty passages with original page and OCR provenance or ValueError."""
        ...
