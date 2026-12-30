"""Run inside the demo retrieval container, using only the smoke test's shared fixture."""
import os
import sys
from uuid import UUID, uuid4

import httpx

from app.bootstrap import search
from nexamind_shared.database import connect, scoped


def check_processing(organization, document, base):
    # Inspect only the synthetic document for which the smoke reader has a current grant.
    with connect() as db, scoped(db, organization, [document]):
        rows = db.execute("""
            SELECT page_number, chunk_index, content, metadata,
                   vector_dims(embedding) AS dimensions, vector_norm(embedding) AS norm
            FROM document_chunks WHERE organization_id=%s AND document_id=%s
            ORDER BY chunk_index LIMIT 3
            """, (organization, document)).fetchall()
    assert len(rows) == 2
    for index, row in enumerate(rows):
        assert row["page_number"] == index + 1 and row["chunk_index"] == index
        metadata = row["metadata"]
        assert row["dimensions"] == 384 and abs(row["norm"] - 1) < .0001
        assert metadata["embeddingModel"] == "sentence-transformers/all-MiniLM-L6-v2"
        assert metadata["filename"] == "Guide.txt" and metadata["version"] == 1
        assert not metadata["ocr"] and metadata["start"] == 0 and metadata["end"] == len(row["content"])

    with httpx.Client(base_url="http://127.0.0.1:8000", timeout=10, trust_env=False) as client:
        sample = b"Guide\n  title\fSecond page"
        scope = {"organizationId": str(organization), "knowledgeBaseId": str(base),
                 "userId": str(uuid4()), "documentIds": [str(document)]}
        body = {"scope": scope, "query": "How much vacation time do staff get?"}
        assert client.post("/search", json=body).status_code == 401
        assert client.post("/process", content=sample).status_code == 401
        client.headers["Authorization"] = "Bearer " + os.environ["RAG_TOKEN"]
        hit, = client.post("/search", json=body).json()["results"]
        assert set(hit) == {"documentId", "chunkId", "similarity"} and hit["documentId"] == str(document)
        for key in ("organizationId", "knowledgeBaseId", "documentIds"):
            wrong = [str(uuid4())] if key == "documentIds" else str(uuid4())
            denied = client.post("/search", json={**body, "scope": {**scope, key: wrong}})
            assert denied.json() == {"results": []}
        response = client.post("/process", content=sample, headers={"Content-Type": "text/plain"})
        response.raise_for_status()
        assert [(c["page"], c["text"]) for c in response.json()["chunks"]] == [(1, "Guide title"), (2, "Second page")]
    print("Internal authentication, tenant/base/document scope, cleaned pages and stored unit 384-vectors passed.")


def check(mode, organization, document):
    strategy = search(mode)
    query = "annual leave"
    hits = strategy.retrieve(organization, (document,), query)
    assert hits and all(hit.document == document for hit in hits), mode
    assert len(hits) == len({hit.chunk for hit in hits}), mode
    assert any(hit.page == 2 and "27 days" in hit.text for hit in hits), mode
    assert not strategy.retrieve(uuid4(), (document,), query), mode
    assert not strategy.retrieve(organization, (uuid4(),), query), mode
    print(f"{mode}: live search, page evidence and tenant/document scope passed.")


if __name__ == "__main__":
    org, doc, kb = map(UUID, sys.argv[1:])
    check_processing(org, doc, kb)
    for name in ("keyword", "semantic", "hybrid"):
        check(name, org, doc)
