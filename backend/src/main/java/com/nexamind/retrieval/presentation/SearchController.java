package com.nexamind.retrieval.presentation;

import com.nexamind.retrieval.application.port.in.SearchDocuments;
import com.nexamind.retrieval.domain.RateLimited;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class SearchController {
    record Request(@NotBlank @Size(max = 512) String query) {}
    private final SearchDocuments documents;

    SearchController(SearchDocuments documents) { this.documents = documents; }

    @PostMapping("/api/v1/knowledge-bases/{base}/search")
    SearchDocuments.Response search(@RequestHeader("X-Organization-Id") UUID org, @PathVariable UUID base,
                                     @Valid @RequestBody Request request) {
        return documents.search(org, base, request.query());
    }

    @ExceptionHandler(RateLimited.class)
    ProblemDetail limited() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Search limit reached. Try again later.");
    }
}
