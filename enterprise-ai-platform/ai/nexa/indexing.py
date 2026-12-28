from dataclasses import dataclass
from uuid import UUID
from psycopg.types.json import Jsonb

from .database import scoped
from .parsing import Page


@dataclass(frozen=True)
class Job:
    organizationId: UUID
    documentId: UUID
    jobId: UUID


class JobIndex:
    """One connection owns a job lease until it closes, including after process failure."""
    def __init__(self, db, job: Job):
        self.db = db
        self.job = job

    def transaction(self):
        return scoped(self.db, self.job.organizationId, [self.job.documentId], self.job.jobId)

    def claim(self):
        lock = self.db.execute("SELECT pg_try_advisory_lock(hashtextextended(%s,0)) locked",
                               (str(self.job.jobId),)).fetchone()
        if not lock["locked"]:
            return None
        with self.transaction() as db:
            record = db.execute("""
                SELECT d.object_key,d.mime_type,d.checksum,d.filename,d.version,j.attempt_count
                FROM ingestion_jobs j JOIN documents d ON d.id=j.document_id AND d.organization_id=j.organization_id
                WHERE j.id=%s AND d.id=%s AND j.organization_id=%s
                  AND j.status IN ('PENDING','PROCESSING') AND d.status IN ('UPLOADED','PROCESSING')
                FOR UPDATE OF j,d
                """, (self.job.jobId, self.job.documentId, self.job.organizationId)).fetchone()
            if record:
                db.execute("UPDATE ingestion_jobs SET status='PROCESSING',attempt_count=attempt_count+1,"
                           "updated_at=now() WHERE id=%s", (self.job.jobId,))
                db.execute("UPDATE documents SET status='PROCESSING' WHERE id=%s", (self.job.documentId,))
            return record

    def fail(self, retry: bool):
        with self.transaction() as db:
            db.execute("UPDATE ingestion_jobs SET status=%s,error_message='Processing failed',updated_at=now() WHERE id=%s",
                       ("PENDING" if retry else "FAILED", self.job.jobId))
            db.execute("UPDATE documents SET status=%s WHERE id=%s",
                       ("UPLOADED" if retry else "FAILED", self.job.documentId))

    def finish(self, record, chunks: list[Page], vectors: list[list[float]]):
        with self.transaction() as db:
            if not db.execute("SELECT id FROM documents WHERE id=%s AND status='PROCESSING' FOR UPDATE",
                              (self.job.documentId,)).fetchone():
                return
            db.execute("DELETE FROM document_chunks WHERE document_id=%s", (self.job.documentId,))
            with db.cursor() as cur:
                cur.executemany("""
                    INSERT INTO document_chunks(organization_id,document_id,chunk_index,content,page_number,metadata,embedding)
                    VALUES(%s,%s,%s,%s,%s,%s,%s::vector)
                    """, [(self.job.organizationId, self.job.documentId, i, page.text, page.number,
                           Jsonb({"filename": record["filename"], "version": record["version"], "ocr": page.ocr}),
                           str(vector)) for i, (page, vector) in enumerate(zip(chunks, vectors, strict=True))])
            db.execute("UPDATE ingestion_jobs SET status='COMPLETED',error_message=NULL,updated_at=now() WHERE id=%s",
                       (self.job.jobId,))
            db.execute("UPDATE documents SET status='READY' WHERE id=%s", (self.job.documentId,))
