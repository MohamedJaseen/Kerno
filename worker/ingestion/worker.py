import os
from contextlib import closing, contextmanager
from pathlib import Path
from uuid import UUID
import json
import logging

import boto3
from botocore.config import Config
import pika

from nexamind_shared.database import connect
from nexamind_shared.embedding import configured_chunks, configured_encoder
from nexamind_shared.settings import require, validate_database, validate_endpoint
from ingestion.infrastructure.indexing import JobIndex
from ingestion.application.processor import Job, Processor
from ingestion.infrastructure.ocr import Tesseract
from nexamind_shared.parsing import PdfParser, TextParser


class S3Reader:
    def __init__(self, client, bucket: str):
        self.client = client
        self.bucket = bucket

    def read(self, key: str) -> bytes:
        response = self.client.get_object(Bucket=self.bucket, Key=key)
        with response["Body"] as body:
            return body.read(8 * 1024 * 1024 + 1)


@contextmanager
def lease(job: Job):
    with connect() as db:
        yield JobIndex(db, job)


def parse_job(body: bytes) -> Job:
    if len(body) > 1024:
        raise ValueError("Oversized ingestion event")
    event = json.loads(body.decode("utf-8"))
    fields = ("organizationId", "documentId", "jobId")
    if not isinstance(event, dict) or event.keys() != set(fields):
        raise ValueError("Invalid ingestion event fields")
    if any(not isinstance(value, str) or str(UUID(value)) != value.lower() for value in event.values()):
        raise ValueError("Invalid ingestion identifier")
    return Job(*(UUID(event[key]) for key in fields))


def consume(channel, processor: Processor, open_job):
    channel.queue_declare(queue="nexamind.ingest", durable=True)
    channel.basic_qos(prefetch_count=1)

    def handle(ch, method, properties, body):
        try:
            job = parse_job(body)
        except ValueError:
            logging.warning("Rejected malformed ingestion event")
            ch.basic_reject(method.delivery_tag, requeue=False)
            return
        with open_job(job) as index:
            done = processor.process(index)
        if done:
            ch.basic_ack(method.delivery_tag)
        else:
            ch.basic_nack(method.delivery_tag, requeue=True)

    channel.basic_consume("nexamind.ingest", handle)
    channel.start_consuming()


if __name__ == "__main__":
    validate_database(os.environ, "nexamind_worker")
    require(os.environ, "S3_ENDPOINT", "S3_ACCESS_KEY", "S3_SECRET_KEY", "S3_BUCKET",
            "RABBITMQ_HOST", "RABBITMQ_USER", "RABBITMQ_PASSWORD")
    validate_endpoint(os.environ["S3_ENDPOINT"], allow_http=os.getenv("ALLOW_LOCAL_STORAGE_HTTP") == "true")
    chunks = configured_chunks(Path("models"), os.environ)
    encoder = configured_encoder(Path("models"), os.environ)
    s3 = boto3.client("s3", endpoint_url=os.environ["S3_ENDPOINT"], region_name="us-east-1",
                      aws_access_key_id=os.environ["S3_ACCESS_KEY"], aws_secret_access_key=os.environ["S3_SECRET_KEY"],
                      config=Config(connect_timeout=5, read_timeout=20, retries={"max_attempts": 2}))
    credentials = pika.PlainCredentials(os.environ["RABBITMQ_USER"], os.environ["RABBITMQ_PASSWORD"])
    params = pika.ConnectionParameters(host=os.environ["RABBITMQ_HOST"], credentials=credentials,
                                       connection_attempts=5, retry_delay=3, socket_timeout=5,
                                       heartbeat=1800, blocked_connection_timeout=30)
    with closing(s3), pika.BlockingConnection(params) as connection:
        processor = Processor(S3Reader(s3, os.environ["S3_BUCKET"]),
                              {"application/pdf": PdfParser(Tesseract()), "text/plain": TextParser()},
                              chunks, encoder)
        consume(connection.channel(), processor, lease)
