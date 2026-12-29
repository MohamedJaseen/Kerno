from collections.abc import Callable
from dataclasses import dataclass

from nexamind_shared.pages import Chunk, Page


@dataclass(frozen=True)
class PageChunks:
    size: int = 700
    overlap_percent: int = 12
    model_limit: Callable[[str], int] = len

    def __post_init__(self):
        if not 160 <= self.size <= 760:
            raise ValueError("CHUNK_SIZE_CHARS must be between 160 and 760")
        if not 0 <= self.overlap_percent <= 25:
            raise ValueError("CHUNK_OVERLAP_PERCENT must be between 0 and 25")

    def split(self, pages: list[Page]) -> list[Chunk]:
        if len(pages) > 100 or sum(len(p.text) for p in pages) > 250_000:
            raise ValueError("Content limit exceeded")
        chunks = []
        for page in pages:
            text = " ".join(page.text.replace("\x00", "").split())
            start = 0
            while start < len(text):
                window = text[start:start + self.size]
                length = self.model_limit(window)
                if not 0 < length <= len(window):
                    raise ValueError("Invalid token boundary")
                end = start + length
                if end < len(text):
                    # Prefer a word boundary near the end. Long words still make progress.
                    space = text.rfind(" ", start + length * 9 // 10, end)
                    if space > start:
                        end = space
                chunks.append(Chunk(page.number, text[start:end], page.ocr, start, end))
                if end == len(text):
                    break
                overlap = (end - start) * self.overlap_percent // 100
                start = end - overlap
                if text[start] == " ":
                    start += 1
        if not chunks:
            raise ValueError("No readable passages")
        return chunks
