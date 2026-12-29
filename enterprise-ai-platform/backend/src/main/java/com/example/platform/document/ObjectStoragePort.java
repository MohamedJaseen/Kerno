package com.example.platform.document;

interface OriginalReader {
    byte[] get(String key);
}

interface OriginalDeletion {
    void delete(String key);
}

/** Caller supplies fresh private keys. Exact bytes, idempotent deletion, bounded calls.
 * Failures including missing reads and interrupted calls raise DependencyUnavailable.
 */
interface ObjectStoragePort extends OriginalReader, OriginalDeletion {
    void put(String key, byte[] bytes, String mime);
}
