from collections.abc import Callable
import json

import httpx

from nexamind_shared.contracts import ProviderFailure
from app.generation.providers import Generation, TextGenerator
from app.retrieval.strategies import Passage

Prompt = Callable[[str, tuple[Passage, ...]], list[dict[str, str]]]


def _evidence(items: list, passages: tuple[Passage, ...]) -> list[tuple[int, str]]:
    evidence = []
    for item in items:
        if isinstance(item, str):
            # Some models return a bare quote. Never guess between matching passages.
            matches = [i for i, passage in enumerate(passages) if item in passage.text]
            if not item.strip() or len(matches) != 1:
                return []
            evidence.append((matches[0], item))
        else:
            evidence.append((item["source"], item["quote"]))
    return evidence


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
            if not isinstance(payload["evidence"], list) or len(payload["evidence"]) > 4:
                raise ProviderFailure("Invalid evidence")
            evidence = _evidence(payload["evidence"], passages)
            # Quote-only responses avoid inventing a second, unsupported version of the answer.
            answer = payload.get("answer", "\n".join(quote for _, quote in evidence)) if evidence else "unknown"
            return Generation(answer, evidence, self.model, usage["prompt_tokens"], usage["completion_tokens"])
        except (httpx.HTTPError, ValueError, KeyError, IndexError, TypeError) as exc:
            raise ProviderFailure("Chat provider unavailable or invalid response") from exc
