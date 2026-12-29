"""Provider-independent values and boundaries shared by indexing and retrieval."""
from typing import Protocol


class ProviderFailure(Exception):
    """Unavailable dependency or malformed provider response. Never expose raw input."""


class EmbeddingProvider(Protocol):
    def encode(self, texts: list[str]) -> list[list[float]]:
        """One finite normalized 384-vector per input in order; [] for an empty batch."""
        ...
