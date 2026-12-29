package com.nexamind.organization.presentation;

import com.nexamind.organization.application.port.in.Organizations;
import com.nexamind.organization.domain.OrganizationView;
import com.nexamind.shared.Results;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations")
class OrganizationController {
    record Registration(@NotBlank @Size(max = 200) @Pattern(regexp = "\\P{Cc}*") String name,
                        @NotBlank @Pattern(regexp = "[a-z0-9](?:[a-z0-9]|-(?=[a-z0-9])){0,99}") String slug) {}

    record Rename(@NotBlank @Size(max = 200) @Pattern(regexp = "\\P{Cc}*") String name) {}

    private final Organizations organizations;

    OrganizationController(Organizations organizations) {
        this.organizations = organizations;
    }

    @PostMapping
    ResponseEntity<OrganizationView> create(@Valid @RequestBody Registration request) {
        OrganizationView created = organizations.create(request.name(), request.slug());
        return ResponseEntity.created(URI.create("/api/v1/organizations/" + created.id())).body(created);
    }

    @GetMapping
    Results<OrganizationView> list(@RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return organizations.list(PageRequest.of(page, size));
    }

    @GetMapping("/{id}")
    OrganizationView get(@PathVariable UUID id) {
        return organizations.get(id);
    }

    @PatchMapping("/{id}")
    OrganizationView rename(@PathVariable UUID id, @Valid @RequestBody Rename request) {
        return organizations.rename(id, request.name());
    }
}
