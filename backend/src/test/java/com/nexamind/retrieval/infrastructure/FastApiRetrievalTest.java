package com.nexamind.retrieval.infrastructure;

import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.shared.DependencyUnavailable;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FastApiRetrievalTest implements RetrievalContract {
    @Test
    void searchRejectsDuplicateChunksAndInvalidScores() {
        UUID doc = UUID.randomUUID();
        var scope = new Scope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), List.of(doc));
        String hit = """
            {"chunkId":"%s","documentId":"%s","similarity":0.9}
            """.formatted(UUID.randomUUID(), doc);
        for (String invalid : List.of(hit + "," + hit, hit.replace("0.9", "1.2"), hit.replace("0.9", "null"))) {
            var builder = RestClient.builder().baseUrl("http://rag.test");
            var server = MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://rag.test/search"))
                .andRespond(withSuccess("{\"results\":[" + invalid + "]}", MediaType.APPLICATION_JSON));
            var provider = new FastApiRetrieval(builder.build());
            assertThatThrownBy(() -> provider.rank(scope, "leave")).isInstanceOf(DependencyUnavailable.class);
            server.verify();
        }
    }

    @Override
    public RetrievalPort provider(Outcome outcome, RetrievalPort.Query query) {
        var builder = RestClient.builder().baseUrl("http://rag.test");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://rag.test/answer")).andRespond(switch (outcome) {
            case THROTTLED -> withStatus(HttpStatus.TOO_MANY_REQUESTS);
            case TIMEOUT -> withException(new SocketTimeoutException());
            case UNSUPPORTED -> withSuccess("""
                {"answer":"August","model":"fixture","citations":[],"inputTokens":15,"outputTokens":2}
                """, MediaType.APPLICATION_JSON);
            case MISSING_CITATIONS -> withSuccess("""
                {"answer":"August","model":"fixture","inputTokens":15,"outputTokens":2}
                """, MediaType.APPLICATION_JSON);
            case INVALID -> withSuccess("""
                {"answer":"August","model":"fixture","citations":[],"inputTokens":-1,"outputTokens":2}
                """, MediaType.APPLICATION_JSON);
            case SUCCESS -> withSuccess("""
                {"answer":"August","model":"fixture","inputTokens":15,"outputTokens":2,
                 "citations":[{"documentId":"%s","chunkId":"%s","page":3,"quote":"August","score":0.9}]}
                """.formatted(query.scope().documentIds().getFirst(), UUID.randomUUID()), MediaType.APPLICATION_JSON);
        });
        return new FastApiRetrieval(builder.build());
    }
}
