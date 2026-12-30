import io
from pathlib import Path
import unittest
from unittest.mock import Mock

from fastapi.testclient import TestClient
from PIL import Image
from tokenizers import Tokenizer

from app.api.routes import application
from app.application.processing import DocumentProcessing
from nexamind_shared.chunking import PageChunks
from nexamind_shared.embedding import configured_chunks
from nexamind_shared.pages import Page
from nexamind_shared.parsing import PdfParser, TextParser


def text_pdf():
    """Generate a tiny PDF with two real text layers and a valid cross-reference table."""
    objects = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Kids [4 0 R 6 0 R] /Count 2 >>",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    for label in ("First page", "Second page"):
        stream = f"BT /F1 12 Tf 40 100 Td ({label}) Tj ET\n"
        objects.extend([
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Resources "
            f"<< /Font << /F1 3 0 R >> >> /Contents {len(objects) + 2} 0 R >>",
            f"<< /Length {len(stream)} >>\nstream\n{stream}endstream",
        ])
    data = "%PDF-1.4\n"
    offsets = []
    for i, obj in enumerate(objects, 1):
        offsets.append(len(data))
        data += f"{i} 0 obj\n{obj}\nendobj\n"
    start = len(data)
    data += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n"
    data += "".join(f"{offset:010d} 00000 n \n" for offset in offsets)
    data += f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n"
    return data.encode("ascii")


class ProcessingTest(unittest.TestCase):
    def setUp(self):
        self.processor = DocumentProcessing({"application/pdf": PdfParser(), "text/plain": TextParser()},
                                            PageChunks(), 8192)
        self.client = TestClient(application(Mock(), "x" * 32, self.processor, Mock()))
        self.addCleanup(self.client.close)

    def post(self, data, media_type="text/plain"):
        return self.client.post("/process", content=data, headers={
            "Authorization": "Bearer " + "x" * 32, "Content-Type": media_type})

    def test_authentication_content_type_limits_and_invalid_input(self):
        self.assertEqual(self.client.post("/process", content=b"x").status_code, 401)
        self.assertEqual(self.post(b"notes", "application/json").status_code, 415)
        self.assertEqual(self.post(b"a" * 8193).status_code, 413)
        for data in (b"", b" \n ", b"\xff", b"a\0", b"\f" * 100 + b"x", b"%PDF-1.7"):
            self.assertEqual(self.post(data).status_code, 422)
        self.assertEqual(self.post(b"%PDF-1.7\nbad", "application/pdf").status_code, 422)

    def test_pdf_page_numbers_come_from_text_layers(self):
        result = self.post(text_pdf(), "application/pdf").json()
        self.assertEqual(result["pageCount"], 2)
        self.assertFalse(result["requiresOcr"])
        self.assertEqual([(c["index"], c["page"], c["text"]) for c in result["chunks"]],
                         [(0, 1, "First page"), (1, 2, "Second page")])

    def test_scanned_pdf_reports_ocr_without_inventing_text(self):
        buffer = io.BytesIO()
        Image.new("RGB", (50, 50), "gray").save(buffer, format="PDF")
        result = self.post(buffer.getvalue(), "application/pdf").json()
        self.assertEqual(result, {"pageCount": 1, "requiresOcr": True, "ocrPages": [1], "chunks": []})

    def test_cleaned_offsets_and_blank_pages(self):
        result = self.post("  hello \n \t world \f \f next page".encode()).json()
        self.assertEqual(result["pageCount"], 3)
        self.assertEqual(result["chunks"], [
            {"index": 0, "page": 1, "text": "hello world", "start": 0, "end": 11},
            {"index": 1, "page": 3, "text": "next page", "start": 0, "end": 9},
        ])


class ChunkingTest(unittest.TestCase):
    def test_configured_overlap_and_offsets_cover_the_whole_page(self):
        text = "abcd" * 125
        chunks = PageChunks(200, 15).split([Page(4, text)])
        self.assertEqual([(c.start, c.end) for c in chunks], [(0, 200), (170, 370), (340, 500)])
        for chunk in chunks:
            self.assertEqual(chunk.text, text[chunk.start:chunk.end])
            self.assertEqual(chunk.number, 4)

    def test_invalid_settings_and_content_limits(self):
        for size, percent in [(0, 12), (761, 12), (700, -1), (700, 100)]:
            with self.assertRaises(ValueError):
                PageChunks(size, percent)
        for pages in [[Page(1, "a" * 250001)], [Page(1, "a")] * 101, []]:
            with self.assertRaises(ValueError):
                PageChunks().split(pages)

    def test_dense_passages_fit_the_actual_embedding_tokenizer(self):
        chunks = configured_chunks(Path("models"), {"CHUNK_SIZE_CHARS": "700", "CHUNK_OVERLAP_PERCENT": "12"})
        tokenizer = Tokenizer.from_file("models/tokenizer.json")
        tokenizer.no_truncation()
        tokenizer.no_padding()
        text = "!" * 690
        pieces = chunks.split([Page(1, text)])
        self.assertGreater(len(pieces), 1)
        self.assertEqual(pieces[-1].end, len(text))
        for chunk in pieces:
            self.assertLessEqual(len(tokenizer.encode(chunk.text).ids), 256)
