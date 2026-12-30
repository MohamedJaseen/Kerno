from pathlib import Path
from collections.abc import Mapping

import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer


from nexamind_shared.chunking import PageChunks
from nexamind_shared.contracts import EmbeddingProvider, ProviderFailure, checked_vectors

MODEL_TOKENS = 256
MODEL_NAME = "sentence-transformers/all-MiniLM-L6-v2"


def configured_chunks(directory: Path, settings: Mapping[str, str]) -> PageChunks:
    # Use an independent, untruncated tokenizer so dense text fits the embedding model too.
    tokenizer = Tokenizer.from_file(str(directory / "tokenizer.json"))
    tokenizer.no_padding()
    tokenizer.no_truncation()
    budget = MODEL_TOKENS - tokenizer.num_special_tokens_to_add(False)

    def model_limit(text: str) -> int:
        tokens = tokenizer.encode(text, add_special_tokens=False)
        return len(text) if len(tokens.ids) <= budget else tokens.offsets[budget - 1][1]

    return PageChunks(int(settings.get("CHUNK_SIZE_CHARS", "700")),
                      int(settings.get("CHUNK_OVERLAP_PERCENT", "12")), model_limit)


class SentenceTransformers:
    """Native CPU SDK using the same pinned MiniLM snapshot as the ONNX export."""
    def __init__(self, directory: Path):
        from sentence_transformers import SentenceTransformer

        self.model = SentenceTransformer(str(directory.resolve()), device="cpu", local_files_only=True,
                                         trust_remote_code=False, model_kwargs={"use_safetensors": True})
        self.model.max_seq_length = MODEL_TOKENS

    def encode(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []
        if any(not isinstance(text, str) or not text.strip() for text in texts):
            raise ValueError("Nonblank text required")
        try:
            return self.model.encode(texts, normalize_embeddings=True, convert_to_numpy=True,
                                     batch_size=12, show_progress_bar=False).tolist()
        except Exception as exc:
            raise ProviderFailure("Embedding failed") from exc


def configured_encoder(directory: Path, settings: Mapping[str, str]) -> EmbeddingProvider:
    backend = settings.get("EMBEDDING_BACKEND", "onnx")
    if backend not in {"onnx", "sentence-transformers"}:
        raise ValueError("Unknown EMBEDDING_BACKEND")
    encoder = MiniLM(directory) if backend == "onnx" else SentenceTransformers(directory)
    # Exercise real tokenization, pooling and normalization before accepting jobs.
    checked_vectors(encoder.encode(["Embedding dimension check"]), 1)
    return encoder


class MiniLM:
    def __init__(self, directory: Path):
        self.tokenizer = Tokenizer.from_file(str(directory / "tokenizer.json"))
        self.tokenizer.enable_truncation(max_length=MODEL_TOKENS)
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
