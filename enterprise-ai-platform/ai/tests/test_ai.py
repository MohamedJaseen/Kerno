import asyncio
import io
import unittest
from pathlib import Path
from uuid import uuid4

import httpx
import numpy as np
from PIL import Image, ImageDraw, ImageFont

from nexa.chat import ChatCompletions
from nexa.chunking import PageChunks
from nexa.citations import ExactQuotes
from nexa.contracts import Page, ProviderFailure
from nexa.embedding import MiniLM
from nexa.generation import Extractive, Generation
from nexa.parsing import PdfParser, Tesseract, TextParser
from nexa.prompts import grounded_prompt
from nexa.retrieval import HybridReranker, Passage, evaluate


class EmbeddingContract:
    def test_vector_contract(self):
        model = self.model
        self.assertEqual(model.encode([]), [])
        with self.assertRaises(ValueError):
            model.encode([" "])
        vectors = np.array(model.encode(["Annual vacation allowance", "Paid holiday entitlement", "Vehicle engine oil"]))
        self.assertEqual(vectors.shape, (3, 384))
        np.testing.assert_allclose(np.linalg.norm(vectors, axis=1), 1, rtol=1e-6)
        self.assertGreater(vectors[0] @ vectors[1], vectors[0] @ vectors[2])


class MiniLMTest(EmbeddingContract, unittest.TestCase):
    def setUp(self):
        self.model = MiniLM(Path("models"))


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
    async def test_valid_evidence(self):
        passage = Passage(uuid4(), uuid4(), 7, "The launch is in August.", .7, .2)
        generated = await self.generator.generate("When is the launch?", (passage,))
        citation, = ExactQuotes().validate(generated, (passage,))
        self.assertEqual(citation["documentId"], str(passage.document))
        self.assertEqual(citation["page"], 7)
        self.assertIn(citation["quote"], passage.text)
        self.assertIn("August", generated.answer)
        self.assertGreaterEqual(generated.input_tokens, 0)
        self.assertGreaterEqual(generated.output_tokens, 0)

    async def test_invalid_inputs(self):
        p = Passage(uuid4(), uuid4(), 7, "August", .7, .2)
        for question, passages in [(" ", (p,)), ("x" * 1501, (p,)), ("when", ())]:
            with self.assertRaises(ValueError):
                await self.generator.generate(question, passages)

    async def test_expired_deadline(self):
        p = Passage(uuid4(), uuid4(), 7, "August", .7, .2)
        with self.assertRaises(ProviderFailure) as error:
            await self.generator.generate("When?", (p,), timeout=0)
        self.assertIsInstance(error.exception.__cause__, TimeoutError)

    async def test_cancellation_propagates(self):
        p = Passage(uuid4(), uuid4(), 7, "August", .7, .2)
        task = asyncio.create_task(self.generator.generate("When?", (p,)))
        await asyncio.sleep(0)
        task.cancel()
        with self.assertRaises(asyncio.CancelledError):
            await task


class ExtractiveContract(GenerationContract, unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.generator = Extractive()


class HostedContract(GenerationContract, unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        def respond(request):
            self.assertEqual(request.url.path, "/v1/chat/completions")
            return httpx.Response(200, json={
                "choices": [{"message": {"content": '{"answer":"August","evidence":[{"source":0,"quote":"August"}]}'}}],
                "usage": {"prompt_tokens": 10, "completion_tokens": 2},
            })
        self.generator = self.provider(respond)

    def provider(self, respond):
        client = httpx.AsyncClient(transport=httpx.MockTransport(respond), base_url="https://example.org/v1/")
        self.addAsyncCleanup(client.aclose)
        return ChatCompletions(client, "test", grounded_prompt)

    async def test_invalid_and_unavailable_providers_fail_closed(self):
        p = Passage(uuid4(), uuid4(), 7, "August", .7, .2)
        for response in [httpx.Response(503), httpx.Response(200, json={"choices": []}),
                         httpx.Response(200, text="invalid")]:
            with self.assertRaises(ProviderFailure):
                await self.provider(lambda r: response).generate("When?", (p,))

    async def test_inflight_timeout_cancels_http_request(self):
        stopped = asyncio.Event()

        async def blocked(request):
            try:
                await asyncio.Event().wait()
            finally:
                stopped.set()

        p = Passage(uuid4(), uuid4(), 7, "August", .7, .2)
        with self.assertRaises(ProviderFailure):
            await self.provider(blocked).generate("When?", (p,), timeout=.1)
        self.assertTrue(stopped.is_set())


class Evidence(unittest.TestCase):
    def test_unsupported_or_invented_sources_are_rejected(self):
        passage = Passage(uuid4(), uuid4(), 3, "Leave is paid.", .02, 0)
        self.assertFalse(HybridReranker().select("snowfall", [passage]))
        for evidence in [[(-1, "paid")], [(0, "unpaid")], [(1, "paid")], [(0, "")]]:
            self.assertEqual(ExactQuotes().validate(Generation("claim", evidence, "test"), (passage,)), [])

    def test_evaluation(self):
        target, other = uuid4(), uuid4()
        self.assertEqual(evaluate([[other, target]], [{target}]), {"recall": 1.0, "mrr": .5})
