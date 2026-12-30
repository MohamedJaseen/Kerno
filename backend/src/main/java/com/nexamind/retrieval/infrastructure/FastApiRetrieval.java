package com.nexamind.retrieval.infrastructure;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.retrieval.application.port.out.SemanticRanking;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.retrieval.domain.RateLimited;
import com.nexamind.shared.DependencyUnavailable;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class FastApiRetrieval implements RetrievalPort, SemanticRanking {
    private record SearchRequest(Scope scope, String query) {}
    private record Rankings(List<Match> results) {}
    private final RestClient client;

    public FastApiRetrieval(RestClient client) { this.client = client; }

    @Override
    public List<Match> rank(Scope scope, String query) {
        var response = post("/search", new SearchRequest(scope, query), Rankings.class);
        if (response == null || response.results() == null || response.results().size() > 5) {
            throw new DependencyUnavailable(new IllegalStateException("Invalid search response"));
        }
        var seen = new HashSet<UUID>();
        double previous = 1;
        for (var match : response.results()) {
            if (match == null || match.documentId() == null || match.chunkId() == null || !seen.add(match.chunkId())
                || match.similarity() == null || !Double.isFinite(match.similarity())
                || match.similarity() <= 0 || match.similarity() > previous) {
                throw new DependencyUnavailable(new IllegalStateException("Invalid match"));
            }
            previous = match.similarity();
        }
        return List.copyOf(response.results());
    }

    private <T> T post(String path, Object body, Class<T> type) {
        if (Thread.currentThread().isInterrupted()) throw new DependencyUnavailable(new InterruptedException());
        try {
            return client.post().uri(path).body(body).retrieve().body(type);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new RateLimited();
        } catch (RestClientException e) {
            throw new DependencyUnavailable(e);
        }
    }

    @Override
    public Answer ask(Query query) {
        Answer result = post("/answer", query, Answer.class);
        if (result == null || result.answer() == null || result.answer().isBlank()
                || result.citations().size() > 4 || result.answer().length() > 16000
                || result.citations().stream().map(Answer.Citation::chunkId).distinct().count() != result.citations().size()
                || result.model() == null || result.model().isBlank() || result.inputTokens() < 0
                || result.outputTokens() < 0 || result.citations().stream().anyMatch(c ->
                    c.documentId() == null || c.chunkId() == null || c.page() < 1 || c.quote() == null
                    || c.quote().isBlank() || c.quote().codePointCount(0, c.quote().length()) > 760
                    || !Double.isFinite(c.score()))) {
            throw new DependencyUnavailable(new IllegalStateException("Invalid answer"));
        }
        return result;
    }
}
