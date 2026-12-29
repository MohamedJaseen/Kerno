package com.nexamind.document.application.port.in;

import com.nexamind.document.domain.Entry;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface ReadDocuments {
    record Download(Entry entry, byte[] bytes) {
        public Download { bytes = bytes.clone(); }
        @Override public byte[] bytes() { return bytes.clone(); }
    }
    Results<Entry> list(UUID org, UUID base, Pageable page);
    Entry get(UUID org, UUID id);
    Download download(UUID org, UUID id);
}
