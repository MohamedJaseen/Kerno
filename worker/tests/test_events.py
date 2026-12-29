import json
from pathlib import Path
import unittest
from unittest.mock import Mock
from uuid import UUID, uuid4

from ingestion.worker import consume, parse_job
from ingestion.application.processor import Job


class IngestionEventTest(unittest.TestCase):
    def setUp(self):
        schema = json.loads(Path("contracts/ingestion.schema.json").read_text())
        self.event = {key: str(uuid4()) for key in schema["required"]}

    def test_maps_identifiers_by_name_in_any_order(self):
        event = dict(reversed(list(self.event.items())))
        self.assertEqual(parse_job(json.dumps(event).encode()), Job(**{k: UUID(v) for k, v in event.items()}))

    def test_malformed_deliveries_do_not_open_a_database_lease(self):
        channel, processor, open_job = Mock(), Mock(), Mock()
        consume(channel, processor, open_job)
        handle = channel.basic_consume.call_args.args[1]
        for body in [b"{}", b"[]", b"\xff", b" " * 1025, json.dumps({**self.event, "jobId": 1}).encode(),
                     json.dumps({**self.event, "documentId": "invalid"}).encode(),
                     json.dumps({**self.event, "objectKey": "injected"}).encode()]:
            with self.assertLogs(level="WARNING"):
                handle(channel, Mock(delivery_tag=5), None, body)
            channel.basic_reject.assert_called_once_with(5, requeue=False)
            channel.reset_mock()
        open_job.assert_not_called()
        processor.process.assert_not_called()
