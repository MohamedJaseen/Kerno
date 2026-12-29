package com.example.platform.question;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import com.example.platform.question.domain.TokenPricing;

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
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(45));
        return new FastApiRetrieval(RestClient.builder().baseUrl(url).requestFactory(factory)
            .defaultHeader("Authorization", "Bearer " + token).build());
    }
}
