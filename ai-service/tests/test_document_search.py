import unittest
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

from fastapi.testclient import TestClient

from app.api.routes import application
from app.application.search import DocumentSearch, Match
from nexamind_shared.contracts import ProviderFailure


class DocumentSearchTest(unittest.TestCase):
    def setUp(self):
        self.repo, self.encoder, self.limiter = Mock(), Mock(), AsyncMock()
        self.limiter.allow.return_value = True
        self.vector = [1.] + [0.] * 383
        self.encoder.encode.return_value = [self.vector]
        self.org, self.user, self.base, self.doc = uuid4(), uuid4(), uuid4(), uuid4()
        self.scope = {"organizationId": str(self.org), "userId": str(self.user),
                      "knowledgeBaseId": str(self.base), "documentIds": [str(self.doc)]}
        self.search = DocumentSearch(self.repo, self.encoder, self.limiter)
        self.client = TestClient(application(Mock(), "t" * 32, Mock(), self.search))
        self.addCleanup(self.client.close)

    def post(self, query="vacation time"):
        return self.client.post("/search", json={"scope": self.scope, "query": query},
                                headers={"Authorization": "Bearer " + "t" * 32})

    def test_cosine_only_returns_ids_and_scores_above_or_at_threshold(self):
        chunk = uuid4()
        self.repo.top_five.return_value = [Match(chunk, self.doc, .4), Match(uuid4(), self.doc, .399)]
        self.assertEqual(self.post(" vacation time ").json(), {"results": [
            {"chunkId": str(chunk), "documentId": str(self.doc), "similarity": .4}]})
        self.limiter.allow.assert_awaited_once_with(self.org, self.user)
        self.encoder.encode.assert_called_once_with(["vacation time"])
        self.repo.top_five.assert_called_once_with(self.org, self.base, (self.doc,), self.vector)
        self.repo.matching.assert_not_called()
        self.repo.top_five.return_value = [Match(chunk, self.doc, -.1)]
        self.assertEqual(self.post().json(), {"results": []})

    def test_authentication_validation_and_limits_run_before_inference(self):
        self.assertEqual(self.client.post("/search", json={"scope": self.scope, "query": "x"}).status_code, 401)
        for query in ["", "  ", "x" * 513]:
            self.assertEqual(self.post(query).status_code, 422)
        self.limiter.allow.return_value = False
        self.assertEqual(self.post().status_code, 429)
        self.encoder.encode.assert_not_called()

    def test_malformed_or_unavailable_embeddings_fail_closed(self):
        self.encoder.encode.return_value = [[1.]]
        with self.assertLogs(level="ERROR"):
            self.assertEqual(self.post().status_code, 503)
            self.encoder.encode.side_effect = ProviderFailure("sensitive detail")
            response = self.post()
        self.assertEqual(response.status_code, 503)
        self.assertNotIn("sensitive", response.text)
        self.repo.top_five.assert_not_called()

    def test_invalid_matches_fail_closed(self):
        with self.assertLogs(level="ERROR"):
            for hits in [[Match(uuid4(), uuid4(), .5)], [Match(uuid4(), self.doc, float("nan"))],
                         [Match(uuid4(), self.doc, .8) for _ in range(6)]]:
                self.repo.top_five.return_value = hits
                self.assertEqual(self.post().status_code, 503)

    def test_invalid_threshold_rejected_at_startup(self):
        for minimum in [0, -1, 1.1, float("nan")]:
            with self.assertRaises(ValueError):
                DocumentSearch(self.repo, self.encoder, self.limiter, minimum)
