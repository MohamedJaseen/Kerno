import hashlib
import logging
from dataclasses import dataclass
from typing import Protocol, TypedDict
from uuid import UUID

from nexamind_shared.pages import Chunk, ChunkingStrategy, DocumentParser
from nexamind_shared.contracts import EmbeddingProvider, ProviderFailure


@dataclass(frozen=True)
class Job:
    organizationId: UUID
    documentId: UUID
    jobId: UUID


class Original(TypedDict):
    object_key: str
    checksum: str
    mime_type: str
    filename: str
    version: int
    attempt_count: int


class JobLease(Protocol):
    job: Job

    def claim(self) -> Original | None: ...
    def finish(self, record: Original, chunks: list[Chunk], vectors: list[list[float]]) -> None: ...
    def fail(self, retry: bool) -> None: ...


class OriginalReader(Protocol):
    def read(self, key: str) -> bytes: ...


class Processor:
    def __init__(self, originals: OriginalReader, parsers: dict[str, DocumentParser],
                 chunks: ChunkingStrategy, encoder: EmbeddingProvider):
        self.originals = originals
        self.parsers = dict(parsers)
        self.chunks = chunks
        self.encoder = encoder

    def process(self, index: JobLease) -> bool:
        """Acknowledge completed, duplicate and terminal jobs. Requeue transient failures."""
        record = index.claim()
        if not record:
            return True
        try:
            if record["attempt_count"] >= 3:
                raise ValueError("Attempt limit")
            parser = self.parsers.get(record["mime_type"])
            if parser is None:
                raise ValueError("Unsupported format")
            raw = self.originals.read(record["object_key"])
            if hashlib.sha256(raw).hexdigest() != record["checksum"]:
                raise ValueError("Object integrity check failed")
            chunks = self.chunks.split(parser.pages(raw))
            vectors = self.encoder.encode([c.text for c in chunks])
            if len(chunks) != len(vectors):
                raise ProviderFailure("Incomplete embedding batch")
            index.finish(record, chunks, vectors)
            return True
        except Exception as error:
            logging.error("job=%s failure=%s", index.job.jobId, type(error).__name__)
            retry = record["attempt_count"] < 2 and not isinstance(error, ValueError)
            index.fail(retry)
            return not retry
