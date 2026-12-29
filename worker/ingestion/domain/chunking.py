import re

from ingestion.domain.pages import Page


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
