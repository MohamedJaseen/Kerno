package com.nexamind.knowledgebase.presentation;

import com.nexamind.knowledgebase.application.port.in.KnowledgeBases;
import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import com.nexamind.shared.Results;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge-bases")
class KnowledgeBaseController {
    private static final String TENANT = "X-Organization-Id";

    record Create(@NotBlank @Size(max = 200) @Pattern(regexp = "\\P{Cc}*") String name,
                  @Size(max = 4000) @Pattern(regexp = "[^\\x00]*") String description) {}

    record Update(@Size(max = 200) @Pattern(regexp = "\\P{Cc}*") String name,
                  @Size(max = 4000) @Pattern(regexp = "[^\\x00]*") String description) {
        @AssertTrue
        public boolean isValidChange() {
            return name == null ? description != null : !name.isBlank();
        }
    }

    private final KnowledgeBases bases;

    KnowledgeBaseController(KnowledgeBases bases) {
        this.bases = bases;
    }

    @PostMapping
    ResponseEntity<KnowledgeBaseView> create(@RequestHeader(TENANT) UUID org, @Valid @RequestBody Create request) {
        KnowledgeBaseView created = bases.create(org, request.name(), request.description());
        return ResponseEntity.created(URI.create("/api/v1/knowledge-bases/" + created.id())).body(created);
    }

    @GetMapping
    Results<KnowledgeBaseView> list(@RequestHeader(TENANT) UUID org,
                                    @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return bases.list(org, PageRequest.of(page, size));
    }

    @GetMapping("/{id}")
    KnowledgeBaseView get(@RequestHeader(TENANT) UUID org, @PathVariable UUID id) {
        return bases.get(org, id);
    }

    @PatchMapping("/{id}")
    KnowledgeBaseView update(@RequestHeader(TENANT) UUID org, @PathVariable UUID id, @Valid @RequestBody Update request) {
        return bases.update(org, id, request.name(), request.description());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestHeader(TENANT) UUID org, @PathVariable UUID id) {
        bases.delete(org, id);
    }
}
