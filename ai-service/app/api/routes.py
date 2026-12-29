import asyncio
import logging
from uuid import UUID

from fastapi import Depends, FastAPI, HTTPException, Request
from pydantic import BaseModel, Field, field_validator

from app.application.answering import Answerer, Query, RateLimited
from app.security.internal import internal_authentication


class Scope(BaseModel, extra="forbid", frozen=True):
    organizationId: UUID
    userId: UUID
    knowledgeBaseId: UUID
    documentIds: tuple[UUID, ...] = Field(min_length=1, max_length=10000)


class AnswerRequest(BaseModel, extra="forbid", frozen=True):
    scope: Scope
    question: str = Field(min_length=1, max_length=1500)

    @field_validator("question")
    @classmethod
    def nonblank(cls, value):
        if not value.strip():
            raise ValueError("Question required")
        return value

    def query(self) -> Query:
        s = self.scope
        return Query(s.organizationId, s.userId, s.knowledgeBaseId, s.documentIds, self.question)


async def cancel_on_disconnect(request: Request, task: asyncio.Task):
    while True:
        if (await request.receive())["type"] == "http.disconnect":
            task.cancel()
            return


def application(service: Answerer, token: str, lifespan=None):
    authenticate = internal_authentication(token)
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)

    @app.post("/answer", dependencies=[Depends(authenticate)])
    async def answer(body: AnswerRequest, request: Request):
        task = asyncio.create_task(service.answer(body.query()))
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

    return app
