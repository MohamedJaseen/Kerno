from contextlib import contextmanager
import os
from uuid import UUID

import psycopg
from psycopg.rows import dict_row


def connect():
    return psycopg.connect(host=os.environ["DB_HOST"], dbname=os.environ["DB_NAME"],
                            user=os.environ["DB_USER"], password=os.environ["DB_PASSWORD"],
                            connect_timeout=5, autocommit=True, row_factory=dict_row,
                            options="-c statement_timeout=15000 -c lock_timeout=5000")


@contextmanager
def scoped(db, org: UUID, docs: list[UUID], job: UUID | None = None, *, base: UUID | None = None):
    with db.transaction():
        db.execute("SELECT set_config('app.current_org_id',%s,true),set_config('app.document_ids',%s,true),"
                   "set_config('app.job_id',%s,true),set_config('app.knowledge_base_id',%s,true)",
                   (str(org), ",".join(map(str, docs)), str(job) if job else "", str(base) if base else ""))
        yield db
