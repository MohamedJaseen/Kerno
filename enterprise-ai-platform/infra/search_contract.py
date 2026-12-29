"""Run inside the demo retrieval container, using only the smoke test's shared fixture."""
import sys
from uuid import UUID, uuid4

from nexa.bootstrap import search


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
    org, doc = map(UUID, sys.argv[1:])
    for name in ("keyword", "semantic", "hybrid"):
        check(name, org, doc)
