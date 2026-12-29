from typing import Protocol

import pypdfium2 as pdfium
from nexamind_shared.pages import Page


class TextParser:
    def pages(self, content: bytes) -> list[Page]:
        text = content.decode("utf-8-sig")
        if (not text.strip() or text.lstrip().startswith("%PDF-") or len(text) > 250_000
                or text.count("\f") >= 100 or any(ord(c) < 32 and c not in "\n\r\t\f" for c in text)):
            raise ValueError("Invalid text document")
        return [Page(i, page) for i, page in enumerate(text.split("\f"), 1)]


class Ocr(Protocol):
    def read(self, page: pdfium.PdfPage) -> str: ...


class PdfParser:
    def __init__(self, ocr: Ocr | None = None):
        self.ocr = ocr

    def pages(self, content: bytes) -> list[Page]:
        if not content.startswith(b"%PDF-"):
            raise ValueError("Invalid PDF")
        try:
            return self._read(content)
        except pdfium.PdfiumError as exc:
            raise ValueError("Unreadable PDF") from exc

    def _read(self, content):
        pages = []
        remaining = 250_000
        with pdfium.PdfDocument(content) as doc:
            if not 1 <= len(doc) <= 100:
                raise ValueError("Page limit exceeded")
            for i in range(len(doc)):
                page = doc[i]
                try:
                    layer = page.get_textpage()
                    try:
                        if layer.count_chars() > remaining:
                            raise ValueError("Content limit exceeded")
                        text = layer.get_text_bounded().strip()
                    finally:
                        layer.close()
                    scanned = not text and next(page.get_objects(filter=[pdfium.raw.FPDF_PAGEOBJ_IMAGE]), None) is not None
                    if scanned and self.ocr is not None:
                        text = self.ocr.read(page)
                    remaining -= len(text)
                    if remaining < 0:
                        raise ValueError("Content limit exceeded")
                    pages.append(Page(i + 1, text, scanned))
                finally:
                    page.close()
        return pages
