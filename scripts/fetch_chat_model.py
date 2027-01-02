"""Download the optional local Qwen2.5 model, checking the pinned file before use."""
from hashlib import file_digest
from pathlib import Path
from urllib.request import urlopen
from shutil import copyfileobj

NAME = "qwen2.5-1.5b-instruct-q4_k_m.gguf"
URL = ("https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/"
       "91cad51170dc346986eccefdc2dd33a9da36ead9/" + NAME)
SHA256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e"


def verified(path):
    if not path.is_file():
        return False
    with path.open("rb") as stream:
        return file_digest(stream, "sha256").hexdigest() == SHA256


if __name__ == "__main__":
    target = Path(__file__).resolve().parents[1] / "models" / NAME
    if not verified(target):
        target.parent.mkdir(exist_ok=True)
        temporary = target.with_suffix(".part")
        try:
            with urlopen(URL, timeout=120) as response, temporary.open("wb") as output:
                copyfileobj(response, output, length=1024 * 1024)
            if not verified(temporary):
                raise ValueError("Unexpected chat model checksum")
            temporary.replace(target)
        finally:
            temporary.unlink(missing_ok=True)
    print("Verified", NAME)
