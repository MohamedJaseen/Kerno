package com.nexamind.document.application;

import com.nexamind.document.application.port.out.ObjectStoragePort;
import com.nexamind.document.domain.Upload;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class OriginalUpload {
    private final ObjectStoragePort storage;

    OriginalUpload(ObjectStoragePort storage) { this.storage = storage; }

    void stage(String key, Upload file) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) storage.delete(key);
            }
        });
        storage.put(key, file.content(), file.mediaType());
    }
}
