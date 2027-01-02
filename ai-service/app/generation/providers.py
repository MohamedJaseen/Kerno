import asyncio
from abc import ABC, abstractmethod
from dataclasses import dataclass
import re

from nexamind_shared.contracts import ProviderFailure
from app.retrieval.strategies import Passage, terms


@dataclass(frozen=True)
class Generation:
    answer: str
    # Index into the authorized passage list and an exact excerpt.
    evidence: list[tuple[int, str]]
    model: str
    input_tokens: int = 0
    output_tokens: int = 0


class TextGenerator(ABC):
    """Non-streaming contract. Cancellation propagates; invalid input never reaches a provider."""

    async def generate(self, question: str, passages: tuple[Passage, ...], *, timeout: float = 30) -> Generation:
        if not question.strip() or len(question) > 1500 or not passages or any(not p.text.strip() for p in passages):
            raise ValueError("A question and nonempty passages are required")
        try:
            async with asyncio.timeout(timeout):
                # Give cancellation and an already expired deadline priority even for CPU-only providers.
                await asyncio.sleep(0)
                value = await self._generate(question, passages)
                if (not isinstance(value.answer, str) or not value.answer.strip() or len(value.answer) > 4000
                        or not isinstance(value.model, str) or not value.model.strip()
                        or any(type(t) is not int or t < 0 for t in (value.input_tokens, value.output_tokens))
                        or not isinstance(value.evidence, list)
                        or any(type(i) is not int or not isinstance(q, str) for i, q in value.evidence)):
                    raise ProviderFailure("Invalid generation")
                return value
        except TimeoutError as exc:
            raise ProviderFailure("Generation timed out") from exc

    @abstractmethod
    async def _generate(self, question: str, passages: tuple[Passage, ...]) -> Generation: ...


class Extractive(TextGenerator):
    async def _generate(self, question, passages):
        words = terms(question)
        sentences = re.split(r"(?<=[.!?])\s+", passages[0].text)
        quote = max((s for s in sentences if s.strip()), key=lambda text: len(words & terms(text)))
        return Generation(quote, [(0, quote)], "extractive")
