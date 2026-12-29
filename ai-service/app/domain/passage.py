from dataclasses import dataclass
from uuid import UUID


@dataclass(frozen=True)
class Passage:
    chunk: UUID
    document: UUID
    page: int
    text: str
    similarity: float
    keyword: float
