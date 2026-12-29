from dataclasses import asdict
import hashlib
import json

from redis.asyncio import Redis

from app.application.answering import Query


class RedisAnswerCache:
    def __init__(self, client: Redis, namespace: str):
        self.client = client
        self.namespace = namespace

    def key(self, request: Query) -> str:
        scope = json.dumps([self.namespace, asdict(request)], default=str, sort_keys=True)
        return "answers:" + hashlib.sha256(scope.encode()).hexdigest()

    async def get(self, request):
        raw = await self.client.get(self.key(request))
        return json.loads(raw) if raw else None

    async def put(self, request, result):
        await self.client.setex(self.key(request), 120, json.dumps(result))


class RedisRateLimiter:
    def __init__(self, client: Redis):
        self.client = client

    async def allow(self, organization, user):
        key = f"rate:{organization}:{user}"
        async with self.client.pipeline() as pipe:
            count, _ = await pipe.incr(key).expire(key, 60, nx=True).execute()
        return count <= 30
