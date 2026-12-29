from psycopg import Error

from nexamind_shared.contracts import ProviderFailure
from nexamind_shared.database import scoped
from app.retrieval.strategies import Passage


class PostgresSearch:
    """Both read ports share the same transaction-local RLS and explicit predicates."""
    def __init__(self, connection):
        self.connection = connection

    def _rows(self, org, docs, sql, value):
        documents = list(docs)
        try:
            with self.connection() as db, scoped(db, org, documents):
                rows = db.execute(sql, {"org": org, "docs": documents, "value": value}).fetchall()
        except Error as exc:
            raise ProviderFailure("Search unavailable") from exc
        return [Passage(r["id"], r["document_id"], r["page_number"], r["content"],
                        r["similarity"], r["keyword"]) for r in rows]

    def nearest(self, org, docs, vector):
        return self._rows(org, docs, """
            SELECT id, document_id, page_number, content, 1-(embedding <=> %(value)s::vector) similarity,
                   0::real keyword
            FROM document_chunks WHERE organization_id=%(org)s AND document_id=ANY(%(docs)s)
            AND embedding IS NOT NULL ORDER BY embedding <=> %(value)s::vector, id LIMIT 24
            """, str(vector))

    def matching(self, org, docs, query):
        return self._rows(org, docs, """
            SELECT id, document_id, page_number, content, 0::real similarity,
                   ts_rank_cd(to_tsvector('english',content),websearch_to_tsquery('english',%(value)s)) keyword
            FROM document_chunks WHERE organization_id=%(org)s AND document_id=ANY(%(docs)s)
            AND to_tsvector('english',content) @@ websearch_to_tsquery('english',%(value)s)
            ORDER BY keyword DESC, id LIMIT 24
            """, query)
