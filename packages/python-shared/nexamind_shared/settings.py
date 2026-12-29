"""Validate service settings before opening connections or consuming work."""
from collections.abc import Mapping
from urllib.parse import urlsplit


def require(settings: Mapping[str, str], *names: str) -> None:
    missing = [name for name in names if not settings.get(name, "").strip()]
    if missing:
        raise ValueError("Missing required configuration: " + ", ".join(missing))


def validate_database(settings: Mapping[str, str], role: str) -> None:
    require(settings, "DB_HOST", "DB_NAME", "DB_USER", "DB_PASSWORD")
    if settings["DB_USER"] != role:
        raise ValueError(f"Expected the restricted {role} database role")


def validate_endpoint(value: str, *, allow_http: bool = False) -> None:
    try:
        url = urlsplit(value)
        valid = (url.hostname and url.username is None and url.password is None
                 and url.port != 0 and not url.query and not url.fragment
                 and not any(c.isspace() or c == "\\" for c in value)
                 and (url.scheme == "https" or (allow_http and url.scheme == "http")))
    except ValueError:
        valid = False
    if not valid:
        raise ValueError("Invalid service endpoint or disallowed transport")
