package com.nexamind.retrieval.infrastructure;

import com.nexamind.retrieval.application.port.out.RetrievalPort;
import java.net.SocketTimeoutException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FastApiRetrievalTest implements RetrievalContract {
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
