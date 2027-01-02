import unittest
from unittest.mock import patch

from app.bootstrap import create_app
from app.security.internal import internal_authentication
from nexamind_shared.settings import validate_database, validate_endpoint


class SettingsTest(unittest.TestCase):
    def test_partial_model_settings_fail_before_startup(self):
        settings = dict(DB_HOST="db", DB_NAME="test", DB_USER="nexamind_rag", DB_PASSWORD="fixture",
                        REDIS_HOST="cache", REDIS_PASSWORD="fixture", RAG_TOKEN="x" * 32, LLM_MODEL="test")
        with patch.dict("os.environ", settings, clear=True), self.assertRaisesRegex(ValueError, "LLM_BASE_URL"):
            create_app()

    def test_database_roles_cannot_be_swapped(self):
        settings = dict(DB_HOST="db", DB_NAME="test", DB_USER="nexamind_worker", DB_PASSWORD="fixture")
        with self.assertRaises(ValueError):
            validate_database(settings, "nexamind_rag")

    def test_chat_settings_reject_plaintext_hosts_and_invalid_credentials(self):
        settings = dict(DB_HOST="db", DB_NAME="test", DB_USER="nexamind_rag", DB_PASSWORD="fixture",
                        REDIS_HOST="cache", REDIS_PASSWORD="fixture", RAG_TOKEN="x" * 32, LLM_MODEL="test",
                        LLM_BASE_URL="https://provider.test/v1/", LLM_API_KEY="example")
        for invalid in [{"LLM_BASE_URL": "http://provider.test/v1/"},
                        {"LLM_BASE_URL": "http://local-llm:8080/v1/other"},
                        {"LLM_API_KEY": "example\nheader"}]:
            with patch.dict("os.environ", settings | invalid, clear=True), self.assertRaises(ValueError):
                create_app()

    def test_rejects_unsafe_urls(self):
        for url in ["http://provider.test", "https://user@provider.test", "https://host:65537", "https://a?key=b"]:
            with self.assertRaises(ValueError):
                validate_endpoint(url)
        validate_endpoint("https://provider.test/v1/")

    def test_blank_or_malformed_credentials_are_rejected(self):
        for token in ("", " " * 50, "x" * 32 + "\n"):
            with self.assertRaises(ValueError):
                internal_authentication(token)
