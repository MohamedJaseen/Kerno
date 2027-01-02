from dataclasses import replace
import unittest
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

from fastapi.testclient import TestClient

from app.application.answering import CachedAnswers, Pipeline, Query, RateLimited
from app.api.routes import application
from app.citations.validation import ExactQuotes
from nexamind_shared.contracts import ProviderFailure
from app.infrastructure.redis_adapters import RedisAnswerCache
from app.retrieval.strategies import HybridSearch, KeywordSearch, Passage, SemanticSearch


class RetrievalContract:
    def setUp(self):
        self.org, self.document = uuid4(), uuid4()
        self.hit = Passage(uuid4(), self.document, 2, "Annual leave", .7, .4)
        self.repo = Mock()
        self.repo.nearest.return_value = [replace(self.hit, keyword=0)]
        self.repo.matching.return_value = [replace(self.hit, similarity=0)]
        self.encoder = Mock()
        self.encoder.encode.return_value = [[1.] + [0.] * 383]
        self.search = self.build(SemanticSearch(self.repo, self.encoder), KeywordSearch(self.repo))

    def test_empty_scope_makes_no_calls(self):
        self.assertEqual(self.search.retrieve(self.org, (), "leave"), [])
        self.assertFalse(self.repo.mock_calls or self.encoder.mock_calls)

    def test_rejects_blank_query_before_io(self):
        with self.assertRaises(ValueError):
            self.search.retrieve(self.org, (self.document,), " ")
        self.assertFalse(self.repo.mock_calls or self.encoder.mock_calls)

    def test_passes_exact_scope_and_returns_unique_hits(self):
        passage, = self.search.retrieve(self.org, (self.document,), "leave")
        self.assertEqual(passage.chunk, self.hit.chunk)
        self.assertEqual(passage.document, self.document)
        for call in self.repo.mock_calls:
            self.assertEqual(call.args[:2], (self.org, (self.document,)))

    def test_dependency_failure_propagates(self):
        self.repo.nearest.side_effect = self.repo.matching.side_effect = ProviderFailure()
        with self.assertRaises(ProviderFailure):
            self.search.retrieve(self.org, (self.document,), "leave")


class SemanticTest(RetrievalContract, unittest.TestCase):
    def build(self, semantic, lexical):
        return semantic


class KeywordTest(RetrievalContract, unittest.TestCase):
    def build(self, semantic, lexical):
        return lexical

    def test_does_not_embed(self):
        self.search.retrieve(self.org, (self.document,), "leave")
        self.encoder.encode.assert_not_called()


class HybridTest(RetrievalContract, unittest.TestCase):
    def build(self, semantic, lexical):
        return HybridSearch(semantic, lexical)

    def test_merges_scores_without_mixing_identities(self):
        self.assertEqual(self.search.retrieve(self.org, (self.document,), "leave"), [self.hit])
        self.repo.matching.return_value = [replace(self.hit, document=uuid4())]
        with self.assertRaises(ProviderFailure):
            self.search.retrieve(self.org, (self.document,), "leave")


class AnswerTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.query = Query(uuid4(), uuid4(), uuid4(), (uuid4(),), "When?")

    async def test_out_of_scope_or_substituted_passages_never_reach_generation(self):
        allowed = Passage(uuid4(), self.query.documents[0], 1, "Allowed", .8, 0)
        other = replace(allowed, document=uuid4(), text="Private")
        retrieval, ranker, generator = Mock(), Mock(), AsyncMock()
        retrieval.retrieve.return_value = [allowed, other]
        ranker.select.return_value = [other, replace(allowed, text="Substituted")]
        result = await Pipeline(retrieval, ranker, generator, ExactQuotes()).answer(self.query)
        self.assertEqual(ranker.select.call_args.args[1], [allowed])
        self.assertEqual(result["citations"], [])
        generator.generate.assert_not_awaited()

    async def test_cache_hit_is_rate_limited_and_never_rebilled(self):
        pipeline, cache, limiter = AsyncMock(), AsyncMock(), AsyncMock()
        service = CachedAnswers(pipeline, cache, limiter)
        cache.get.return_value = {"answer": "Cached", "inputTokens": 25, "outputTokens": 10}
        limiter.allow.return_value = False
        with self.assertRaises(RateLimited):
            await service.answer(self.query)
        cache.get.assert_not_awaited()
        limiter.allow.return_value = True
        result = await service.answer(self.query)
        self.assertEqual((result["inputTokens"], result["outputTokens"]), (0, 0))
        pipeline.answer.assert_not_awaited()
        cache.put.assert_not_awaited()

    def test_cache_key_covers_identity_versions_question_and_provider(self):
        cache = RedisAnswerCache(Mock(), "hybrid")
        key = cache.key(self.query)
        for field, value in [("organization", uuid4()), ("user", uuid4()), ("base", uuid4()),
                             ("documents", (uuid4(),)), ("question", "New question"), ("previous_question", "Topic")]:
            self.assertNotEqual(key, cache.key(replace(self.query, **{field: value})))
        self.assertNotEqual(key, RedisAnswerCache(Mock(), "keyword").key(self.query))


class HttpBoundaryTest(unittest.TestCase):
    def test_authentication_validation_and_failure_mapping(self):
        service, token = AsyncMock(), "t" * 32
        scope = {k: str(uuid4()) for k in ("organizationId", "knowledgeBaseId", "userId")}
        scope["documentIds"] = [str(uuid4())]
        body = {"scope": scope, "question": "When?"}
        with TestClient(application(service, token, Mock(), Mock())) as client:
            self.assertEqual(client.post("/answer", json=body).status_code, 401)
            client.headers["Authorization"] = "Bearer " + token
            self.assertEqual(client.post("/answer", json={**body, "question": " "}).status_code, 422)
            service.answer.assert_not_awaited()
            for error, status in [(RateLimited(), 429), (ProviderFailure(), 503)]:
                service.answer.side_effect = error
                self.assertEqual(client.post("/answer", json=body).status_code, status)
