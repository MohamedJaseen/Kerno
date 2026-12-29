import os
from contextlib import closing, contextmanager
from pathlib import Path
from uuid import UUID
import json

import boto3
from botocore.config import Config
import pika

from .database import connect
from .chunking import PageChunks
from .embedding import MiniLM
from .indexing import JobIndex
from .ingestion import Job, Processor
from .parsing import PdfParser, Tesseract, TextParser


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


def consume(channel, processor: Processor, open_job):
    channel.queue_declare(queue="nexamind.ingest", durable=True)
    channel.basic_qos(prefetch_count=1)

    def handle(ch, method, properties, body):
        try:
            event = json.loads(body)
            job = Job(*(UUID(event[k]) for k in ("organizationId", "documentId", "jobId")))
        except (TypeError, ValueError, KeyError, AttributeError):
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
    s3 = boto3.client("s3", endpoint_url=os.environ["S3_ENDPOINT"], region_name="us-east-1",
                      aws_access_key_id=os.environ["S3_ACCESS_KEY"], aws_secret_access_key=os.environ["S3_SECRET_KEY"],
                      config=Config(connect_timeout=5, read_timeout=20, retries={"max_attempts": 2}))
    credentials = pika.PlainCredentials(os.environ["RABBITMQ_USER"], os.environ["RABBITMQ_PASSWORD"])
    params = pika.ConnectionParameters(host=os.environ["RABBITMQ_HOST"], credentials=credentials,
                                       heartbeat=1800, blocked_connection_timeout=30)
    with closing(s3), pika.BlockingConnection(params) as connection:
        processor = Processor(S3Reader(s3, os.environ["S3_BUCKET"]),
                              {"application/pdf": PdfParser(Tesseract()), "text/plain": TextParser()},
                              PageChunks(), MiniLM(Path("models")))
        consume(connection.channel(), processor, lease)
