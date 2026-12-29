package com.example.platform.question;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.HttpClientErrorException;
import com.example.platform.shared.DependencyUnavailable;

class FastApiRetrieval implements RetrievalPort {
    private final RestClient client;

    FastApiRetrieval(RestClient client) { this.client = client; }

    @Override
    public Answer ask(Query query) {
        if (Thread.currentThread().isInterrupted()) throw new DependencyUnavailable(new InterruptedException());
        try {
            Answer result = client.post().uri("/answer").body(query).retrieve().body(Answer.class);
            if (result == null || result.answer() == null || result.answer().isBlank() || result.citations() == null
                || result.model() == null || result.model().isBlank() || result.inputTokens() < 0
                || result.outputTokens() < 0 || result.citations().stream().anyMatch(c -> c == null
                    || c.documentId() == null || c.chunkId() == null || c.page() < 1 || c.quote() == null
                    || c.quote().isBlank() || !Double.isFinite(c.score()))) {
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
