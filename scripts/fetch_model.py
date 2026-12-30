"""Fetch verified all-MiniLM-L6-v2 files for the configured CPU runtime."""
import argparse
from hashlib import sha256
from pathlib import Path
from urllib.request import urlopen

BASE = "https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/1110a243fdf4706b3f48f1d95db1a4f5529b4d41/"
DEST = Path(__file__).resolve().parents[1] / "models"
EXPECTED = {
    "tokenizer.json": "be50c3628f2bf5bb5e3a7f17b1f74611b2561a3a27eeab05e5aa30f411572037",
    "model.onnx": "b941bf19f1f1283680f449fa6a7336bb5600bdcd5f84d10ddc5cd72218a0fd21",
}
SDK_FILES = {
    "1_Pooling/config.json": "4be450dde3b0273bb9787637cfbd28fe04a7ba6ab9d36ac48e92b11e350ffc23",
    "config.json": "953f9c0d463486b10a6871cc2fd59f223b2c70184f49815e7efbcab5d8908b41",
    "config_sentence_transformers.json": "061ca9d39661d6c6d6de5ba27f79a1cd5770ea247f8d46412a68a498dc5ac9f3",
    "modules.json": "84e40c8e006c9b1d6c122e02cba9b02458120b5fb0c87b746c41e0207cf642cf",
    "sentence_bert_config.json": "fc1993fde0a95c24ec6c022539d41cf6e2f7c9721e5415d6fb6897472a9cd4b7",
    "special_tokens_map.json": "303df45a03609e4ead04bc3dc1536d0ab19b5358db685b6f3da123d05ec200e3",
    "tokenizer_config.json": "acb92769e8195aabd29b7b2137a9e6d6e25c476a4f15aa4355c233426c61576b",
    "vocab.txt": "07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3",
    "model.safetensors": "53aa51172d142c89d9012cce15ae4d6cc0ca6895895114379cacb4fab128d9db",
}

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--sentence-transformers", action="store_true", help="Also fetch the native SDK files")
    files = EXPECTED.copy()
    if parser.parse_args().sentence_transformers:
        files.update(SDK_FILES)
    for name, digest in files.items():
        target = DEST / name
        if target.exists() and sha256(target.read_bytes()).hexdigest() == digest:
            continue
        remote = "onnx/model_quint8_avx2.onnx" if name == "model.onnx" else name
        with urlopen(BASE + remote, timeout=120) as response:
            content = response.read()
        if sha256(content).hexdigest() != digest:
            raise ValueError(f"Unexpected content for {name}")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
