"""Provider-independent values and boundaries shared by indexing and retrieval."""
import math
from typing import Protocol


class ProviderFailure(Exception):
    """Unavailable dependency or malformed provider response. Never expose raw input."""


class EmbeddingProvider(Protocol):
    def encode(self, texts: list[str]) -> list[list[float]]:
        """One finite normalized 384-vector per input in order; [] for an empty batch."""
        ...


def checked_vectors(vectors: list[list[float]], expected: int) -> list[list[float]]:
    """Validate the complete batch before any index replacement or query."""
    if len(vectors) != expected:
        raise ProviderFailure("Incomplete embedding batch")
    for vector in vectors:
        if len(vector) != 384 or not all(math.isfinite(v) for v in vector):
            raise ProviderFailure("Expected 384 finite embedding values")
        if not math.isclose(math.hypot(*vector), 1.0, abs_tol=1e-4):
            raise ProviderFailure("Expected a normalized embedding")
    return vectors
