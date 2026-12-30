package com.nexamind.retrieval.application.port.out;

import com.nexamind.retrieval.application.port.in.SearchDocuments.Result;
import com.nexamind.retrieval.application.port.out.SemanticRanking.Match;
import java.util.List;
import java.util.UUID;

public interface PassageReader {
    List<Result> resolve(UUID org, UUID base, List<Match> matches);
}
