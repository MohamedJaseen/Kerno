import hashlib
import io
import unittest
from unittest.mock import Mock
from uuid import uuid4

from PIL import Image

from nexa.chunking import PageChunks
from nexa.contracts import ProviderFailure
from nexa.ingestion import Job, Processor
from nexa.parsing import PdfParser, TextParser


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
