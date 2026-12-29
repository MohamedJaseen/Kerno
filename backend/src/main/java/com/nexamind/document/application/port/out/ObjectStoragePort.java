package com.nexamind.document.application.port.out;

import com.nexamind.ingestion.application.port.out.OriginalDeletion;

/** Caller supplies fresh private keys. Exact bytes, idempotent deletion, bounded calls.
 * Failures including missing reads and interrupted calls raise DependencyUnavailable.
 */
public interface ObjectStoragePort extends OriginalReader, OriginalDeletion {
    void put(String key, byte[] bytes, String mime);
}
