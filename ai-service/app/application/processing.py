from nexamind_shared.pages import ChunkingStrategy, DocumentParser


class DocumentProcessing:
    """Extract only the bytes supplied by the caller. No storage or database access."""

    def __init__(self, parsers: dict[str, DocumentParser], chunks: ChunkingStrategy, max_bytes: int):
        if not 1 <= max_bytes <= 8 * 1024 * 1024:
            raise ValueError("DOCUMENT_MAX_BYTES must be between 1 and 8388608")
        self.parsers = dict(parsers)
        self.chunks = chunks
        self.max_bytes = max_bytes

    def process(self, media_type: str, data: bytes) -> dict:
        if not data or len(data) > self.max_bytes:
            raise ValueError("Invalid document size")
        pages = self.parsers[media_type].pages(data)
        scans = [p.number for p in pages if p.ocr]
        chunks = [] if scans and not any(p.text for p in pages) else self.chunks.split(pages)
        return {
            "pageCount": len(pages),
            "requiresOcr": bool(scans),
            "ocrPages": scans,
            "chunks": [{"index": i, "page": c.number, "text": c.text, "start": c.start, "end": c.end}
                       for i, c in enumerate(chunks)],
        }
