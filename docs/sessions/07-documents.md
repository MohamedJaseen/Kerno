# Session 7 — Document upload and management

## Try it

Start the [local demo](../DEMO.md) and open a knowledge base as an administrator. Upload a PDF or a UTF-8 text file. Expand **Document details** to see its upload time, type, exact size and checksum. Download the file and compare it with your original. Share it, open a reader session, then restrict it again. The reader's next download should fail.

## How an upload works

1. The browser posts a multipart `file` to Spring. The organization header selects the workspace. Spring checks the signed identity, active membership and administrator role.
2. `Upload.validate` rejects unsafe names, empty files, binary text, invalid UTF-8 and incomplete PDF structures. The multipart parser enforces `DOCUMENT_MAX_BYTES` before the application reads the file. The default and ceiling are 8 MiB. Markdown remains supported as plain text.
3. Spring generates an ID and builds a private MinIO key from the organization, knowledge base and document IDs. A name such as `guide.pdf` is only a display name. Two files with that name receive different keys and version numbers.
4. Spring saves the metadata, a processing job, a delivery event and an audit record together. It returns `202 Accepted`. If the database transaction rolls back, Spring requests cleanup of the staged object.
5. A worker verifies the original against its SHA-256 checksum and processes it. Refreshing the list shows the current status. A PDF can pass the initial checks yet fail later if its pages are unreadable.

| Status | Meaning |
| --- | --- |
| `UPLOADED` | The file was stored and queued. |
| `PROCESSING` | A worker is reading and indexing it. |
| `COMPLETED` | The version can be searched by authorized users. |
| `FAILED` | Processing stopped. An administrator can retry a temporary failure or upload a corrected file. |

An active member can list, inspect and download shared versions. Administrators can manage all versions in their organization. Removing a grant blocks later requests. Deletion removes the database records and queues removal of the private object. It cannot remove copies a user downloaded earlier.

## Database and code

No new tables or migration were needed. `documents` holds metadata; MinIO holds the file bytes. `document_permissions` controls sharing, `ingestion_jobs` tracks work, and `document_outbox` stores pending delivery or deletion requests. The existing database value `READY` is returned as `COMPLETED` by the metadata query. Older API clients need to update that comparison.

Start with [Upload.java](../../backend/src/main/java/com/nexamind/document/domain/Upload.java), then [DocumentLibrary.java](../../backend/src/main/java/com/nexamind/document/application/DocumentLibrary.java) and [DocumentQueries.java](../../backend/src/main/java/com/nexamind/document/application/DocumentQueries.java). The [API table](../DEMO.md#api-and-behavior) lists the routes.

## Interview questions

**Why validate the content if the filename ends in `.pdf`?** Anyone can rename a file. Spring checks its basic structure, and the worker opens the pages with a PDF parser.

**What is path traversal?** A name such as `../other/file.txt` tries to move outside the intended directory. Spring rejects path separators and generates the storage key itself.

**Does a UUID grant access?** No. It identifies a version. Spring checks membership and PostgreSQL applies row-level access rules on every read.

**Why return `202`?** Uploading can finish quickly while reading pages and building search data takes longer. The client can check progress without keeping the upload request open.

**Why use a checksum?** Computing SHA-256 again after download helps the worker detect whether the bytes changed. It does not scan the file for malware.
