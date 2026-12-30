import hashlib
import io
import unittest
from unittest.mock import Mock
from uuid import uuid4

from PIL import Image, ImageDraw, ImageFont

from nexamind_shared.chunking import PageChunks
from nexamind_shared.contracts import ProviderFailure
from ingestion.application.processor import Job, Processor
from nexamind_shared.parsing import PdfParser, TextParser
from ingestion.infrastructure.ocr import Tesseract
from nexamind_shared.pages import Page


class Parsing(unittest.TestCase):
    def test_page_boundaries_and_coverage(self):
        chunks = PageChunks().split(TextParser().pages(("header\f" + "abc " * 300).encode()))
        self.assertEqual([p.number for p in chunks], [1, 2, 2])
        overlap = chunks[1].end - chunks[2].start
        self.assertAlmostEqual(overlap / len(chunks[1].text), .12, delta=.01)
        self.assertEqual(chunks[1].text[-overlap:], chunks[2].text[:overlap])
        with self.assertRaises(ValueError):
            PageChunks().split([Page(1, " \t")])

    def test_ocr_on_scanned_pdf(self):
        image = Image.new("RGB", (1050, 400), "white")
        ImageDraw.Draw(image).text((40, 100), "The project launch is on August 15.",
                                   font=ImageFont.truetype("DejaVuSans.ttf", 42), fill="black")
        buf = io.BytesIO()
        image.save(buf, "PDF", resolution=140)
        page, = PdfParser(Tesseract()).pages(buf.getvalue())
        self.assertTrue(page.ocr)
        self.assertIn("August 15", page.text)


class ParserContract:
    def test_preserves_page_identity(self):
        pages = self.parser.pages(self.sample)
        self.assertEqual([p.number for p in pages], [1, 2])
        self.assertEqual([p.text.strip() for p in pages], ["First", "Second"])

    def test_rejects_empty_and_malformed_files(self):
        for raw in (b"", b"%PDF-\xff"):
            with self.assertRaises(ValueError):
                self.parser.pages(raw)


class TextTest(ParserContract, unittest.TestCase):
    def setUp(self):
        self.sample = b"First\fSecond"
        self.parser = TextParser()


class PdfTest(ParserContract, unittest.TestCase):
    def setUp(self):
        ocr = Mock()
        ocr.read.side_effect = ["First", "Second"]
        self.parser = PdfParser(ocr)
        image = Image.new("RGB", (100, 100), "white")
        data = io.BytesIO()
        image.save(data, "PDF", save_all=True, append_images=[image.copy()])
        self.sample = data.getvalue()


class ProcessorTest(unittest.TestCase):
    def setUp(self):
        self.lease = Mock(job=Job(uuid4(), uuid4(), uuid4()))
        self.record = {"mime_type": "text/plain", "attempt_count": 0, "object_key": "a",
                       "checksum": hashlib.sha256(b"notes").hexdigest(), "filename": "a.txt", "version": 1}
        self.lease.claim.return_value = self.record
        self.reader, self.encoder = Mock(), Mock()
        self.reader.read.return_value = b"notes"
        self.processor = Processor(self.reader, {"text/plain": TextParser()}, PageChunks(), self.encoder)

    def test_duplicate_skips_storage(self):
        self.lease.claim.return_value = None
        self.assertTrue(self.processor.process(self.lease))
        self.reader.read.assert_not_called()
        self.lease.finish.assert_not_called()

    def test_checksum_mismatch_is_terminal(self):
        self.reader.read.return_value = b"wrong original"
        with self.assertLogs(level="ERROR"):
            self.assertTrue(self.processor.process(self.lease))
        self.encoder.encode.assert_not_called()
        self.lease.fail.assert_called_once_with(False)

    def test_transient_failures_stop_at_attempt_limit(self):
        self.encoder.encode.side_effect = ProviderFailure()
        for attempt in range(3):
            self.record["attempt_count"] = attempt
            with self.assertLogs(level="ERROR"):
                self.assertEqual(self.processor.process(self.lease), attempt == 2)
            self.lease.fail.assert_called_with(attempt < 2)
        self.lease.finish.assert_not_called()

    def test_partial_batch_is_never_persisted(self):
        self.encoder.encode.return_value = []
        with self.assertLogs(level="ERROR"):
            self.assertFalse(self.processor.process(self.lease))
        self.lease.finish.assert_not_called()

    def test_bad_vectors_leave_the_existing_index_untouched(self):
        for vector in ([1.] * 383, [0.] * 384, [2.] * 384, [float("nan")] * 384, [float("inf")] * 384):
            self.encoder.encode.return_value = [vector]
            with self.assertLogs(level="ERROR"):
                self.assertFalse(self.processor.process(self.lease))
            self.lease.fail.assert_called_with(True)
        self.lease.finish.assert_not_called()

    def test_valid_vectors_keep_chunk_order(self):
        self.reader.read.return_value = b"alpha\fbeta"
        self.record["checksum"] = hashlib.sha256(self.reader.read.return_value).hexdigest()
        vectors = [[1.] + [0.] * 383, [0., 1.] + [0.] * 382]
        self.encoder.encode.return_value = vectors
        self.assertTrue(self.processor.process(self.lease))
        self.encoder.encode.assert_called_once_with(["alpha", "beta"])
        _, chunks, stored = self.lease.finish.call_args.args
        self.assertEqual([c.number for c in chunks], [1, 2])
        self.assertEqual(stored, vectors)
