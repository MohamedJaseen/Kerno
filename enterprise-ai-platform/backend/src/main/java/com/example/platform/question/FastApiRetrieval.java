package com.example.platform.question;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.HttpClientErrorException;
import com.example.platform.shared.DependencyUnavailable;

@Component
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class FastApiRetrieval implements RetrievalPort {
    private final RestClient client;

    FastApiRetrieval(@Value("${RAG_URL}") String url, @Value("${RAG_TOKEN}") String token) {
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(45));
        client = RestClient.builder().baseUrl(url).requestFactory(factory)
            .defaultHeader("Authorization", "Bearer " + token).build();
    }

    @Override
    public Answer ask(Query query) {
        try {
            Answer result = client.post().uri("/answer").body(query).retrieve().body(Answer.class);
            if (result == null || result.answer() == null || result.citations() == null) {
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
