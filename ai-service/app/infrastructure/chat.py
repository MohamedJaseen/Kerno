from collections.abc import Callable
import json

import httpx

from nexamind_shared.contracts import ProviderFailure
from app.generation.providers import Generation, TextGenerator
from app.retrieval.strategies import Passage

Prompt = Callable[[str, tuple[Passage, ...]], list[dict[str, str]]]


class ChatCompletions(TextGenerator):
    def __init__(self, client: httpx.AsyncClient, model: str, prompt: Prompt):
        self.client = client
        self.model = model
        self.prompt = prompt

    async def _generate(self, question, passages):
        try:
            response = await self.client.post("chat/completions", json={
                "model": self.model, "messages": self.prompt(question, passages), "temperature": 0,
                "max_tokens": 900, "response_format": {"type": "json_object"},
            })
            response.raise_for_status()
            result = response.json()
            payload = json.loads(result["choices"][0]["message"]["content"])
            usage = result["usage"]
            if not isinstance(payload["evidence"], list):
                raise ProviderFailure("Invalid evidence")
            return Generation(payload["answer"], [(x["source"], x["quote"]) for x in payload["evidence"]],
                              self.model, usage["prompt_tokens"], usage["completion_tokens"])
        except (httpx.HTTPError, ValueError, KeyError, IndexError, TypeError) as exc:
            raise ProviderFailure("Chat provider unavailable or invalid response") from exc
