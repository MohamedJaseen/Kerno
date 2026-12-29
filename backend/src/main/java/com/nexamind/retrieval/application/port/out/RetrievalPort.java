package com.nexamind.retrieval.application.port.out;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.retrieval.domain.Answer;

public interface RetrievalPort {
    record Query(Scope scope, String question) {}

    Answer ask(Query query);
}
