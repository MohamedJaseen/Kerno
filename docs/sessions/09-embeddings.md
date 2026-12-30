# Session 9 — Embeddings and vector storage

## What is stored?

A **vector** is an ordered list of numbers. For example, `[0.6, 0.8]` is a two-dimensional vector. An **embedding** is a vector a trained model produces to represent the meaning of an input. MiniLM produces 384 numbers per passage. Two passages with similar meanings often point in similar directions, even when the words differ.

We keep the passage text as well. The vector helps us find it, and the text lets a person read and verify the result.

## How text becomes numbers

1. The worker splits each page into chunks. The tokenizer breaks the text into words or word pieces and assigns each piece an integer ID.
2. The transformer reads the IDs together. Each piece gets a numerical representation that depends on the surrounding words.
3. Mean pooling averages those representations, ignoring padding. Normalization scales the resulting vector to length one. The native Sentence Transformers library performs these steps; the existing ONNX adapter implements the same pooling and normalization.
4. Before writing, the worker checks that every chunk has exactly one vector in the same order. Each vector must contain 384 finite numbers and have unit length within a small tolerance.
5. The worker saves the text, page, metadata and embedding together. It marks the document ready in that same transaction.

Both runtimes use `sentence-transformers/all-MiniLM-L6-v2`. The [shared encoder](../../packages/python-shared/nexamind_shared/embedding.py) runs a real sample through the selected model at startup. In the original deployment, five sample texts produced an array of shape `(5, 384)`. The database already had `vector(384)`, and all 24 existing rows had that width. No vector column conversion was necessary. See [backend selection](../DEMO.md#embeddings-and-semantic-search).

## Why pgvector?

The pgvector extension lets PostgreSQL store numerical vectors and compare them directly. The application can apply organization, document and knowledge-base rules while scoring passages. The file record and its search data also share database transactions and deletion rules.

| Flyway migration | Responsibility |
| --- | --- |
| [V1](../../backend/src/main/resources/db/migration/V1__create_core_tables.sql) | Enables the `vector` extension. |
| [V3](../../backend/src/main/resources/db/migration/V3__create_rag_tables.sql) | Creates `document_chunks` with `content`, `embedding vector(384)`, page, position, metadata, and a foreign key to the document and its organization. |
| [V5](../../backend/src/main/resources/db/migration/V5__add_retrieval_indexes.sql) | Provides an HNSW index for approximate cosine queries. Session 10 computes exact scores within the allowed document set. |
| [V12](../../backend/src/main/resources/db/migration/V12__embedding_guards_and_search_scope.sql) | Rejects missing or non-unit embeddings on new writes and restricts retrieval's document reads. `NOT VALID` avoids scanning older data during the upgrade. |

New chunk metadata records `embeddingModel` alongside the filename, version, OCR flag and page offsets. To check a specific synthetic upload in an authorized database session, bind both IDs and inspect dimensions without printing private text:

```sql
SELECT chunk_index, page_number, vector_dims(embedding) AS dimensions,
       vector_norm(embedding) AS length, metadata->>'embeddingModel' AS model
FROM document_chunks
WHERE organization_id = :org AND document_id = :document
ORDER BY chunk_index;
```

## Interview questions

**How do you avoid duplicates?** The worker locks the job and skips completed deliveries. When indexing a version, it replaces that version's chunks in one transaction. A unique constraint on `(document_id, chunk_index)` prevents a second row at the same position. A new upload gets a different version ID.

**What if embedding fails halfway?** The worker validates the complete batch before replacing anything. A failed write rolls back. Temporary provider failures have up to three attempts; a terminal failure marks the document `FAILED`. An administrator can retry after correcting the problem.

**Why check the actual dimension?** A model name alone cannot guarantee the shape of the deployed output. A mismatch would break writes or comparisons. A different model may require re-embedding every passage even when its output width is also 384.

**Can we recover the original text by reading a vector?** It is a learned representation, so the application keeps the original passage separately. Treat both the text and its embedding as sensitive data.
