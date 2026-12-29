"""Fetch a pinned, CPU-quantized MiniLM model for the worker and retrieval service."""
from hashlib import sha256
from pathlib import Path
from urllib.request import urlopen

BASE = "https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/1110a243fdf4706b3f48f1d95db1a4f5529b4d41/"
DEST = Path(__file__).resolve().parents[1] / "models"
EXPECTED = {
    "tokenizer.json": "be50c3628f2bf5bb5e3a7f17b1f74611b2561a3a27eeab05e5aa30f411572037",
    "model.onnx": "b941bf19f1f1283680f449fa6a7336bb5600bdcd5f84d10ddc5cd72218a0fd21",
}

if __name__ == "__main__":
    DEST.mkdir(exist_ok=True)
    for remote, name in [("tokenizer.json", "tokenizer.json"), ("onnx/model_quint8_avx2.onnx", "model.onnx")]:
        with urlopen(BASE + remote, timeout=120) as response:
            content = response.read()
        if sha256(content).hexdigest() != EXPECTED[name]:
            raise ValueError(f"Unexpected content for {name}")
        (DEST / name).write_bytes(content)
