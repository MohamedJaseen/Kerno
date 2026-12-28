from dataclasses import dataclass
from typing import Protocol
import re

import pypdfium2 as pdfium
import pytesseract


@dataclass(frozen=True)
class Page:
    number: int
    text: str
    ocr: bool = False


class DocumentParser(Protocol):
    def pages(self, content: bytes) -> list[Page]: ...


class TextParser:
    def pages(self, content: bytes) -> list[Page]:
        return [Page(i, page) for i, page in enumerate(content.decode("utf-8-sig").split("\f"), 1)]


class Ocr(Protocol):
    def read(self, page: pdfium.PdfPage) -> str: ...


class Tesseract:
    def read(self, page: pdfium.PdfPage) -> str:
        scale = min(2.5, 2300 / max(page.get_size()))
        bitmap = page.render(scale=scale)
        try:
            return pytesseract.image_to_string(bitmap.to_pil(), timeout=15)
        finally:
            bitmap.close()


class PdfParser:
    def __init__(self, ocr: Ocr):
        self.ocr = ocr

    def pages(self, content: bytes) -> list[Page]:
        pages = []
        with pdfium.PdfDocument(content) as doc:
            if len(doc) > 100:
                raise ValueError("Page limit exceeded")
            for i in range(len(doc)):
                page = doc[i]
                try:
                    text = page.get_textpage().get_text_bounded().strip()
                    pages.append(Page(i + 1, text or self.ocr.read(page), not text))
                finally:
                    page.close()
        return pages


class ChunkingStrategy(Protocol):
    def split(self, pages: list[Page]) -> list[Page]: ...


class PageChunks:
    def split(self, pages: list[Page]) -> list[Page]:
        if len(pages) > 100 or sum(len(p.text) for p in pages) > 250_000:
            raise ValueError("Content limit exceeded")
        chunks = []
        for page in pages:
            text = re.sub(r"\s+", " ", page.text.replace("\x00", "")).strip()
            while text:
                end = len(text)
                if end > 760:
                    end = text.rfind(" ", 500, 760)
                    if end < 0:
                        end = 760
                chunks.append(Page(page.number, text[:end], page.ocr))
                if end == len(text):
                    break
                text = text[end - 90:].lstrip()
        if not chunks:
            raise ValueError("No readable passages")
        return chunks
