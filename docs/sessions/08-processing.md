# Session 8 — Text extraction and chunking

## From a file to a search result

**Text extraction** reads words from the file. For TXT we decode UTF-8. For a PDF we read the text layer one page at a time. A scan may contain only an image of the words. Optical character recognition (OCR) converts that image into text.

**Chunking** divides a page into smaller passages. Searching a handbook then becomes a search for a few relevant passages. We keep each chunk on one page so the answer can point back to the correct page.

1. The worker obtains a job for one organization and document. It reads the private original and verifies the checksum.
2. The [parsers](../../packages/python-shared/nexamind_shared/parsing.py) keep the original page numbers, starting at 1. Blank pages produce no chunks. For TXT, a form feed starts a new page.
3. The [splitter](../../packages/python-shared/nexamind_shared/chunking.py) replaces runs of whitespace with one space and prefers cuts near word boundaries.
4. The [MiniLM tokenizer](../../packages/python-shared/nexamind_shared/embedding.py) checks that dense passages fit the model's 256-token input, including two special tokens. A token is a word or part of a word, so character count alone is an estimate.
5. The worker embeds each chunk and saves the passages and vectors in one database transaction. The document becomes searchable when that transaction succeeds.

FastAPI also provides an authenticated [internal `/process` endpoint](../../contracts/README.md#internal-document-processing) to inspect supplied bytes without storing them. The worker uses the same Python functions locally. FastAPI reports image-only pages in `ocrPages`; the worker retains the existing English OCR adapter. Empty or invalid documents fail without creating a partial search index.

## Why overlap matters

Imagine the sentence “Employees receive 27 days of annual leave” crosses a boundary. One chunk might contain the subject and the next only the number. Repeating a small part of the first chunk increases the chance that a search returns the full sentence.

With 700 characters and 12% overlap, a full first chunk covers positions `[0, 700)` and the next starts at `616`. The repeated 84 characters provide context. Word and token boundaries may shorten the chunks. Each new page starts at zero. [Configuration and limits](../DEMO.md#document-settings) apply to new jobs.

## Database example

No migration was needed. `document_chunks` already stores `organization_id`, `document_id`, `chunk_index`, `page_number`, `content`, `embedding` and JSON metadata. New chunks add `start` and `end` to that JSON. They refer to the cleaned page text, with `end` excluded. Earlier rows remain searchable without these fields.

```json
{"filename":"Guide.txt","version":1,"ocr":false,"start":0,"end":10}
```

For `Hello   team`, the cleaned text is `Hello team`, which has 10 characters. The first chunk index is 0. The page number is 1.

## Interview questions

**How does chunk size affect retrieval-augmented generation (RAG)?** Tiny chunks can lose important context. Large chunks can mix unrelated topics or exceed the embedding model's input. Start with the current defaults and check whether real questions retrieve the right evidence.

**Why avoid very large overlap?** It repeats more content, increases storage and processing time, and can return several nearly identical results.

**How do you know a scan needs OCR?** A page with images and no extractable text is a likely scan. This is a heuristic. A page containing both text and images may still have words inside an image.

**Why keep page numbers and offsets?** A user can verify the source page, and a developer can locate the exact passage in that page's cleaned text.

**What happens when indexing fails?** A failed database transaction rolls back. Invalid content fails the job; a temporary service failure can be retried up to the existing three-attempt limit.
