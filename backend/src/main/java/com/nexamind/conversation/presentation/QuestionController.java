package com.nexamind.conversation.presentation;

import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.application.port.in.Questions;
import com.nexamind.conversation.domain.Message;
import com.nexamind.conversation.domain.Conversation;
import com.nexamind.shared.Results;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import org.springframework.data.domain.PageRequest;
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
    record Ask(@NotBlank @Size(max = 1500) @Pattern(regexp = "[^\\x00]*") String question) {}
    record Create(@Size(max = 120) @Pattern(regexp = "\\P{Cc}*") String title) {}
    record Feedback(@NotNull Boolean helpful) {}
    private static final String ORG = "X-Organization-Id";
    private final Questions service;

    QuestionController(Questions service) { this.service = service; }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    Conversation create(@RequestHeader(ORG) UUID org, @PathVariable UUID base,
                        @Valid @RequestBody(required = false) Create body) {
        return service.create(org, base, body == null ? null : body.title());
    }

    @GetMapping("/conversations")
    Results<Conversation> list(@RequestHeader(ORG) UUID org, @PathVariable UUID base,
                               @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(org, base, PageRequest.of(page, size));
    }

    @DeleteMapping("/conversations/{thread}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @PathVariable UUID thread) {
        service.delete(org, base, thread);
    }

    @GetMapping("/conversations/{thread}/messages")
    Results<Message> messages(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @PathVariable UUID thread,
                              @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                              @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return service.messages(org, base, thread, PageRequest.of(page, size));
    }

    @PostMapping("/conversations/{thread}/questions")
    Questions.Reply askInConversation(@RequestHeader(ORG) UUID org, @PathVariable UUID base,
                                      @PathVariable UUID thread, @Valid @RequestBody Ask ask) {
        return service.ask(org, base, thread, ask.question());
    }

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
