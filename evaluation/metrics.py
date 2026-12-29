from uuid import UUID


def evaluate(results: list[list[UUID]], expected: list[set[UUID]]) -> dict[str, float]:
    """Mean recall and reciprocal rank at the supplied cutoff on labeled queries."""
    if not expected or any(not ids for ids in expected):
        raise ValueError("Each query needs relevance labels")
    recall = reciprocal = 0.0
    for hits, labels in zip(results, expected, strict=True):
        recall += len(set(hits) & labels) / len(labels)
        reciprocal += next((1 / rank for rank, hit in enumerate(hits, 1) if hit in labels), 0)
    return {"recall": recall / len(expected), "mrr": reciprocal / len(expected)}
