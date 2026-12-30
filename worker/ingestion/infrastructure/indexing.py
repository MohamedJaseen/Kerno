from psycopg.types.json import Jsonb

from nexamind_shared.database import scoped
from nexamind_shared.embedding import MODEL_NAME
from nexamind_shared.pages import Chunk
from ingestion.application.processor import Job


class JobIndex:
    """One connection owns a job lease until it closes, including after process failure."""
    def __init__(self, db, job: Job):
        self.db = db
        self.job = job
        self._document = (job.organizationId, job.documentId)
        self._lease = (*self._document, job.jobId)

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
                WHERE j.organization_id=%s AND d.id=%s AND j.id=%s
                  AND j.status IN ('PENDING','PROCESSING') AND d.status IN ('UPLOADED','PROCESSING')
                FOR UPDATE OF j,d
                """, self._lease).fetchone()
            if record:
                db.execute("UPDATE ingestion_jobs SET status='PROCESSING',attempt_count=attempt_count+1,"
                           "updated_at=now() WHERE organization_id=%s AND document_id=%s AND id=%s", self._lease)
                db.execute("UPDATE documents SET status='PROCESSING' WHERE organization_id=%s AND id=%s", self._document)
            return record

    def fail(self, retry: bool):
        with self.transaction() as db:
            changed = db.execute("UPDATE ingestion_jobs SET status=%s,error_message='Processing failed',updated_at=now() "
                                 "WHERE organization_id=%s AND document_id=%s AND id=%s AND status='PROCESSING'",
                                 ("PENDING" if retry else "FAILED", *self._lease))
            if changed.rowcount == 1:
                db.execute("UPDATE documents SET status=%s WHERE organization_id=%s AND id=%s AND status='PROCESSING'",
                           ("UPLOADED" if retry else "FAILED", *self._document))

    def finish(self, record, chunks: list[Chunk], vectors: list[list[float]]):
        with self.transaction() as db:
            if not db.execute("""
                SELECT d.id FROM documents d JOIN ingestion_jobs j
                  ON j.document_id=d.id AND j.organization_id=d.organization_id
                WHERE d.organization_id=%s AND d.id=%s AND j.id=%s
                  AND d.status='PROCESSING' AND j.status='PROCESSING' FOR UPDATE OF j,d
                """, self._lease).fetchone():
                return
            db.execute("DELETE FROM document_chunks WHERE organization_id=%s AND document_id=%s", self._document)
            with db.cursor() as cur:
                cur.executemany("""
                    INSERT INTO document_chunks(organization_id,document_id,chunk_index,content,page_number,metadata,embedding)
                    VALUES(%s,%s,%s,%s,%s,%s,%s::vector)
                    """, [(self.job.organizationId, self.job.documentId, i, chunk.text, chunk.number,
                           Jsonb({"filename": record["filename"], "version": record["version"], "ocr": chunk.ocr,
                                  "start": chunk.start, "end": chunk.end, "embeddingModel": MODEL_NAME}),
                           str(vector)) for i, (chunk, vector) in enumerate(zip(chunks, vectors, strict=True))])
            db.execute("UPDATE ingestion_jobs SET status='COMPLETED',error_message=NULL,updated_at=now() "
                       "WHERE organization_id=%s AND document_id=%s AND id=%s", self._lease)
            db.execute("UPDATE documents SET status='READY' WHERE organization_id=%s AND id=%s", self._document)
