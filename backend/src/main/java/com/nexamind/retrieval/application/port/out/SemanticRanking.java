package com.nexamind.retrieval.application.port.out;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import java.util.List;
import java.util.UUID;

public interface SemanticRanking {
    record Match(UUID chunkId, UUID documentId, Double similarity) {}

    List<Match> rank(Scope scope, String query);
}
