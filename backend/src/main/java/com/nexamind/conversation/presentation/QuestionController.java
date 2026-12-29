package com.nexamind.conversation.presentation;

import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.application.port.in.Questions;
import com.nexamind.conversation.domain.Message;
import com.nexamind.retrieval.domain.RateLimited;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
@RequestMapping("/api/v1/knowledge-bases/{base}")
class QuestionController {
    record Ask(@NotBlank @Size(max = 1500) String question) {}
    record Feedback(@NotNull Boolean helpful) {}
    private static final String ORG = "X-Organization-Id";
    private final Questions service;

    QuestionController(Questions service) { this.service = service; }

    @PostMapping("/questions")
    Questions.Reply ask(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @Valid @RequestBody Ask ask) {
        return service.ask(org, base, ask.question());
    }

    @GetMapping("/messages")
    List<Message> history(@RequestHeader(ORG) UUID org, @PathVariable UUID base) {
        return service.history(org, base);
    }

    @PostMapping("/messages/{id}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rate(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @PathVariable UUID id,
              @Valid @RequestBody Feedback feedback) {
        service.rate(org, base, id, feedback.helpful());
    }

    @GetMapping("/usage")
    Usage usage(@RequestHeader(ORG) UUID org, @PathVariable UUID base) {
        return service.usage(org, base);
    }

    @ExceptionHandler(RateLimited.class)
    ProblemDetail limited(RateLimited error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, error.getMessage());
    }
}
