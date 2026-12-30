package com.nexamind.retrieval.application.port.in;

import java.util.List;
import java.util.UUID;

public interface SearchDocuments {
    record Result(UUID chunkId, UUID documentId, String documentName, Integer page, String text, double similarity) {}
    record Response(List<Result> results) {}

    Response search(UUID org, UUID base, String query);
}
