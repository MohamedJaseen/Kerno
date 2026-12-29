package com.nexamind.retrieval.infrastructure;

import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.retrieval.domain.RateLimited;
import com.nexamind.shared.DependencyUnavailable;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class FastApiRetrieval implements RetrievalPort {
    private final RestClient client;

    public FastApiRetrieval(RestClient client) { this.client = client; }

    @Override
    public Answer ask(Query query) {
        if (Thread.currentThread().isInterrupted()) throw new DependencyUnavailable(new InterruptedException());
        try {
            Answer result = client.post().uri("/answer").body(query).retrieve().body(Answer.class);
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
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new RateLimited();
        } catch (RestClientException e) {
            throw new DependencyUnavailable(e);
        }
    }
}
