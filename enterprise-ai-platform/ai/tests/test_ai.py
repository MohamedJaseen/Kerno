import io
import unittest
from pathlib import Path
from uuid import uuid4

import httpx
import numpy as np
from PIL import Image, ImageDraw, ImageFont

from nexa.embedding import MiniLM
from nexa.generation import ChatCompletions, CitationValidator, Extractive, Generation
from nexa.parsing import Page, PageChunks, PdfParser, Tesseract, TextParser
from nexa.retrieval import HybridReranker, Passage, evaluate


class Embeddings(unittest.TestCase):
    def test_real_model_vector_contract(self):
        model = MiniLM(Path("models"))
        self.assertEqual(model.encode([]), [])
        vectors = np.array(model.encode(["Annual vacation allowance", "Paid holiday entitlement", "Vehicle engine oil"]))
        self.assertEqual(vectors.shape, (3, 384))
        np.testing.assert_allclose(np.linalg.norm(vectors, axis=1), 1, rtol=1e-6)
        self.assertGreater(vectors[0] @ vectors[1], vectors[0] @ vectors[2])


class Parsing(unittest.TestCase):
    def test_page_boundaries_and_coverage(self):
        chunks = PageChunks().split(TextParser().pages(("header\f" + "abc " * 300).encode()))
        self.assertEqual([p.number for p in chunks], [1, 2, 2])
        self.assertEqual(chunks[1].text[-90:], chunks[2].text[:90])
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


class GenerationContract:
    def test_valid_evidence(self):
        passage = Passage(uuid4(), uuid4(), 7, "The launch is in August.", .7, .2)
        generated = self.generator.generate("When is the launch?", [passage])
        citation, = CitationValidator().validate(generated, [passage])
        self.assertEqual(citation["documentId"], str(passage.document))
        self.assertEqual(citation["page"], 7)
        self.assertIn(citation["quote"], passage.text)


class ExtractiveContract(GenerationContract, unittest.TestCase):
    def setUp(self):
        self.generator = Extractive()


class HostedContract(GenerationContract, unittest.TestCase):
    def setUp(self):
        def respond(request):
            self.assertEqual(request.url.path, "/v1/chat/completions")
            return httpx.Response(200, json={
                "choices": [{"message": {"content": '{"answer":"August","evidence":[{"source":0,"quote":"August"}]}'}}],
                "usage": {"prompt_tokens": 10, "completion_tokens": 2},
            })
        client = httpx.Client(transport=httpx.MockTransport(respond), base_url="https://example.org/v1/")
        self.addCleanup(client.close)
        self.generator = ChatCompletions(client, "test")


class Evidence(unittest.TestCase):
    def test_unsupported_or_invented_sources_are_rejected(self):
        passage = Passage(uuid4(), uuid4(), 3, "Leave is paid.", .02, 0)
        self.assertFalse(HybridReranker().select("snowfall", [passage]))
        for evidence in [[(-1, "paid")], [(0, "unpaid")], [(1, "paid")], [(0, "")]]:
            self.assertEqual(CitationValidator().validate(Generation("claim", evidence, "test"), [passage]), [])

    def test_evaluation(self):
        target, other = uuid4(), uuid4()
        self.assertEqual(evaluate([[other, target]], [{target}]), {"recall": 1.0, "mrr": .5})
