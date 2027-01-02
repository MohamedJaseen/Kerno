import asyncio
import logging
from uuid import UUID

from fastapi import Depends, FastAPI, HTTPException, Request
from pydantic import BaseModel, Field, field_validator
from starlette.concurrency import run_in_threadpool

from app.application.answering import Answerer, Query, RateLimited
from app.application.processing import DocumentProcessing
from app.application.search import DocumentSearch
from app.security.internal import internal_authentication


class Scope(BaseModel, extra="forbid", frozen=True):
    organizationId: UUID
    userId: UUID
    knowledgeBaseId: UUID
    documentIds: tuple[UUID, ...] = Field(min_length=1, max_length=10000)


class SearchRequest(BaseModel, extra="forbid", frozen=True):
    scope: Scope
    query: str = Field(min_length=1, max_length=512, pattern=r"\S")


class AnswerRequest(BaseModel, extra="forbid", frozen=True):
    scope: Scope
    question: str = Field(min_length=1, max_length=1500)
    previousQuestion: str | None = Field(default=None, max_length=400)

    @field_validator("question")
    @classmethod
    def nonblank(cls, value):
        if not value.strip():
            raise ValueError("Question required")
        return value

    def query(self) -> Query:
        s = self.scope
        return Query(s.organizationId, s.userId, s.knowledgeBaseId, s.documentIds, self.question, self.previousQuestion)


async def cancel_on_disconnect(request: Request, task: asyncio.Task):
    while True:
        if (await request.receive())["type"] == "http.disconnect":
            task.cancel()
            return


def application(service: Answerer, token: str, processing: DocumentProcessing,
                documents: DocumentSearch, lifespan=None):
    authenticate = internal_authentication(token)
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)
    # PDFium can process only one document at a time within a process.
    processing_lock = asyncio.Lock()

    @app.post("/process", dependencies=[Depends(authenticate)])
    async def process(request: Request):
        media_type = request.headers.get("content-type", "").split(";")[0].strip().lower()
        if media_type not in processing.parsers:
            raise HTTPException(415, "Expected application/pdf or text/plain")
        if processing_lock.locked():
            raise HTTPException(429, "Document processor busy")
        async with processing_lock:
            content = bytearray()
            try:
                async with asyncio.timeout(15):
                    async for part in request.stream():
                        if len(content) + len(part) > processing.max_bytes:
                            raise HTTPException(413, "Document too large")
                        content.extend(part)
                return await run_in_threadpool(processing.process, media_type, bytes(content))
            except TimeoutError:
                raise HTTPException(408, "Upload timed out") from None
            except ValueError:
                raise HTTPException(422, "Empty, invalid or unreadable document") from None

    async def retrieve(request: Request, operation):
        task = asyncio.create_task(operation)
        watcher = asyncio.create_task(cancel_on_disconnect(request, task))
        try:
            async with asyncio.timeout(42):
                return await task
        except RateLimited:
            raise HTTPException(429) from None
        except Exception as failure:
            logging.error("Retrieval failed: %s", type(failure).__name__)
            raise HTTPException(503, "Retrieval unavailable") from None
        finally:
            watcher.cancel()
            await asyncio.gather(watcher, return_exceptions=True)

    @app.post("/answer", dependencies=[Depends(authenticate)])
    async def answer(body: AnswerRequest, request: Request):
        return await retrieve(request, service.answer(body.query()))

    @app.post("/search", dependencies=[Depends(authenticate)])
    async def search(body: SearchRequest, request: Request):
        s = body.scope
        matches = documents.search(s.organizationId, s.userId, s.knowledgeBaseId, s.documentIds, body.query)
        return {"results": await retrieve(request, matches)}

    return app
