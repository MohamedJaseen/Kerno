package com.example.platform.document;

/** Private immutable keys. Reads return the original bytes; deleting a missing key succeeds. */
interface ObjectStoragePort {
    void put(String key, byte[] bytes, String mime);
    byte[] get(String key);
    void delete(String key);
}
