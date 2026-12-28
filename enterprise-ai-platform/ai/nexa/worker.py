import hashlib
import logging
import os
from pathlib import Path
from typing import Protocol
from uuid import UUID
import json

import boto3
from botocore.config import Config
import pika

from .database import connect
from .embedding import EmbeddingProvider, MiniLM
from .indexing import Job, JobIndex
from .parsing import ChunkingStrategy, DocumentParser, PageChunks, PdfParser, Tesseract, TextParser


class OriginalReader(Protocol):
    def read(self, key: str) -> bytes: ...


class S3Reader:
    def __init__(self, client, bucket: str):
        self.client = client
        self.bucket = bucket

    def read(self, key: str) -> bytes:
        response = self.client.get_object(Bucket=self.bucket, Key=key)
        with response["Body"] as body:
            return body.read(8 * 1024 * 1024 + 1)


class Processor:
    def __init__(self, originals: OriginalReader, parsers: dict[str, DocumentParser],
                 chunks: ChunkingStrategy, encoder: EmbeddingProvider):
        self.originals = originals
        self.parsers = parsers
        self.chunks = chunks
        self.encoder = encoder

    def process(self, index: JobIndex) -> bool:
        record = index.claim()
        if not record:
            return True
        try:
            if record["attempt_count"] >= 3:
                raise ValueError("Attempt limit")
            raw = self.originals.read(record["object_key"])
            if hashlib.sha256(raw).hexdigest() != record["checksum"]:
                raise ValueError("Object integrity check failed")
            pages = self.parsers[record["mime_type"]].pages(raw)
            chunks = self.chunks.split(pages)
            index.finish(record, chunks, self.encoder.encode([c.text for c in chunks]))
            return True
        except Exception as error:
            logging.error("job=%s failure=%s", index.job.jobId, type(error).__name__)
            retry = record["attempt_count"] < 2 and not isinstance(error, ValueError)
            index.fail(retry)
            return not retry


def consume(processor: Processor):
    credentials = pika.PlainCredentials(os.environ["RABBITMQ_USER"], os.environ["RABBITMQ_PASSWORD"])
    connection = pika.BlockingConnection(pika.ConnectionParameters(host="rabbitmq", credentials=credentials,
                                        heartbeat=1800, blocked_connection_timeout=30))
    channel = connection.channel()
    channel.queue_declare(queue="nexamind.ingest", durable=True)
    channel.basic_qos(prefetch_count=1)

    def handle(ch, method, properties, body):
        try:
            event = json.loads(body)
            job = Job(*(UUID(event[k]) for k in ("organizationId", "documentId", "jobId")))
        except (TypeError, ValueError, KeyError, AttributeError):
            ch.basic_reject(method.delivery_tag, requeue=False)
            return
        with connect() as db:
            done = processor.process(JobIndex(db, job))
        if done:
            ch.basic_ack(method.delivery_tag)
        else:
            ch.basic_nack(method.delivery_tag, requeue=True)

    channel.basic_consume("nexamind.ingest", handle)
    channel.start_consuming()


if __name__ == "__main__":
    s3 = boto3.client("s3", endpoint_url=os.environ["S3_ENDPOINT"], region_name="us-east-1",
                      aws_access_key_id=os.environ["S3_ACCESS_KEY"], aws_secret_access_key=os.environ["S3_SECRET_KEY"],
                      config=Config(connect_timeout=5, read_timeout=20, retries={"max_attempts": 2}))
    consume(Processor(S3Reader(s3, os.environ["S3_BUCKET"]),
                      {"application/pdf": PdfParser(Tesseract()), "text/plain": TextParser()},
                      PageChunks(), MiniLM(Path("models"))))
