package com.nexamind.conversation.infrastructure;

import com.nexamind.analytics.domain.TokenPricing;
import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.retrieval.infrastructure.FastApiRetrieval;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class QuestionConfiguration {
    @Bean
    TokenPricing pricing(@Value("${INPUT_USD_PER_MILLION:0}") BigDecimal input,
                         @Value("${OUTPUT_USD_PER_MILLION:0}") BigDecimal output) {
        return new TokenPricing(input, output);
    }

    @Bean
    @ConditionalOnProperty(name = "nexamind.retrieval", havingValue = "fastapi", matchIfMissing = true)
    RetrievalPort retrieval(@Value("${RAG_URL}") String url, @Value("${RAG_TOKEN}") String token) {
        var endpoint = java.net.URI.create(url);
        if (endpoint.getHost() == null || endpoint.getUserInfo() != null || endpoint.getQuery() != null
            || endpoint.getFragment() != null || !java.util.Set.of("http", "https").contains(endpoint.getScheme())
            || token.isBlank() || token.length() < 32 || token.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Invalid RAG endpoint or service credential");
        }
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(45));
        return new FastApiRetrieval(RestClient.builder().baseUrl(url).requestFactory(factory)
            .defaultHeader("Authorization", "Bearer " + token).build());
    }
}
