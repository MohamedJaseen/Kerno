from pathlib import Path

import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer


from nexamind_shared.contracts import ProviderFailure


class MiniLM:
    def __init__(self, directory: Path):
        self.tokenizer = Tokenizer.from_file(str(directory / "tokenizer.json"))
        self.tokenizer.enable_truncation(max_length=256)
        self.tokenizer.enable_padding()
        options = ort.SessionOptions()
        options.intra_op_num_threads = 2
        self.model = ort.InferenceSession(str(directory / "model.onnx"), options,
                                          providers=["CPUExecutionProvider"])

    def encode(self, texts: list[str]) -> list[list[float]]:
        if any(not isinstance(text, str) or not text.strip() for text in texts):
            raise ValueError("Nonblank text required")
        try:
            return self._encode(texts)
        except Exception as exc:
            raise ProviderFailure("Embedding failed") from exc

    def _encode(self, texts):
        vectors = []
        for start in range(0, len(texts), 12):
            tokens = self.tokenizer.encode_batch(texts[start:start + 12])
            feed = {key: np.array([getattr(t, attr) for t in tokens], dtype=np.int64)
                    for key, attr in [("input_ids", "ids"), ("attention_mask", "attention_mask"),
                                      ("token_type_ids", "type_ids")]}
            hidden = self.model.run(None, {k.name: feed[k.name] for k in self.model.get_inputs()})[0]
            mask = feed["attention_mask"][:, :, None]
            pooled = (hidden * mask).sum(axis=1) / mask.sum(axis=1)
            norms = np.linalg.norm(pooled, axis=1, keepdims=True)
            if pooled.shape != (len(tokens), 384) or not np.isfinite(norms).all() or (norms == 0).any():
                raise ProviderFailure("Invalid embedding")
            vectors.extend((pooled / norms).tolist())
        return vectors
