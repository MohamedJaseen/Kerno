package com.example.platform.question;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
@RequestMapping("/api/v1/knowledge-bases/{base}")
class QuestionController {
    record Ask(@NotBlank @Size(max = 1500) String question) {}
    record Feedback(@NotNull Boolean helpful) {}
    private static final String ORG = "X-Organization-Id";
    private final QuestionService service;

    QuestionController(QuestionService service) { this.service = service; }

    @PostMapping("/questions")
    QuestionService.Reply ask(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @Valid @RequestBody Ask ask) {
        return service.ask(org, base, ask.question());
    }

    @GetMapping("/messages")
    List<ConversationStore.Message> history(@RequestHeader(ORG) UUID org, @PathVariable UUID base) {
        return service.history(org, base);
    }

    @PostMapping("/messages/{id}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rate(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @PathVariable UUID id,
              @Valid @RequestBody Feedback feedback) {
        service.rate(org, base, id, feedback.helpful());
    }

    @GetMapping("/usage")
    ConversationStore.Usage usage(@RequestHeader(ORG) UUID org, @PathVariable UUID base) {
        return service.usage(org, base);
    }

    @ExceptionHandler(RetrievalPort.RateLimited.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    void limited() {}
}
