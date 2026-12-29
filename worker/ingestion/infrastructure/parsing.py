from typing import Protocol

import pypdfium2 as pdfium
import pytesseract


from ingestion.domain.pages import Page
from nexamind_shared.contracts import ProviderFailure


class TextParser:
    def pages(self, content: bytes) -> list[Page]:
        text = content.decode("utf-8-sig")
        if not text.strip() or "\x00" in text or text.count("\f") >= 100:
            raise ValueError("Invalid text document")
        return [Page(i, page) for i, page in enumerate(text.split("\f"), 1)]


class Ocr(Protocol):
    def read(self, page: pdfium.PdfPage) -> str: ...


class Tesseract:
    def read(self, page: pdfium.PdfPage) -> str:
        scale = min(2.5, 2300 / max(page.get_size()))
        bitmap = page.render(scale=scale)
        try:
            return pytesseract.image_to_string(bitmap.to_pil(), timeout=15)
        except (OSError, RuntimeError) as exc:
            raise ProviderFailure("OCR failed") from exc
        finally:
            bitmap.close()


class PdfParser:
    def __init__(self, ocr: Ocr):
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
        with pdfium.PdfDocument(content) as doc:
            if not 1 <= len(doc) <= 100:
                raise ValueError("Page limit exceeded")
            for i in range(len(doc)):
                page = doc[i]
                try:
                    text = page.get_textpage().get_text_bounded().strip()
                    pages.append(Page(i + 1, text or self.ocr.read(page), not text))
                finally:
                    page.close()
        return pages
