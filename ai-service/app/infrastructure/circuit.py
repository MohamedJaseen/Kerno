from time import monotonic

from app.generation.providers import TextGenerator
from nexamind_shared.contracts import ProviderFailure


class HostedCircuit:
    """One circuit per hosted client on the application's event loop."""

    def __init__(self, provider: TextGenerator, clock=monotonic):
        self._provider = provider
        self._clock = clock
        self._failures = 0
        self._retry_at = None
        self._probing = False
        self._epoch = 0

    async def generate(self, question, passages, *, timeout=30):
        # No await before reserving the single recovery probe.
        probe = self._retry_at is not None
        if probe:
            if self._probing or self._clock() < self._retry_at:
                raise ProviderFailure("Chat provider temporarily unavailable")
            self._probing = True
        epoch = self._epoch
        try:
            result = await self._provider.generate(question, passages, timeout=timeout)
        except ProviderFailure:
            if epoch == self._epoch:
                self._failures += 1
                if self._failures >= 3:
                    self._retry_at = self._clock() + 30
                    self._epoch += 1
            raise
        else:
            # An older request can finish after another request opened the circuit.
            if epoch == self._epoch:
                self._failures = 0
                self._retry_at = None
            return result
        finally:
            if probe:
                self._probing = False
