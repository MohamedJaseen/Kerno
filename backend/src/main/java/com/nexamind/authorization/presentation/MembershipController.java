package com.nexamind.authorization.presentation;

import com.nexamind.authorization.application.port.in.ManageMembers;
import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.MembershipStatus;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.Results;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class MembershipController {
    private static final String ROLES = "ORG_ADMIN|MEMBER";
    private static final String MEMBERS = "/organizations/{org}/members";

    record Change(@Pattern(regexp = ROLES) String role, @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {
        @AssertTrue
        public boolean isValidChange() {
            return role != null || status != null;
        }
    }

    private final ManageMembers service;

    MembershipController(ManageMembers service) {
        this.service = service;
    }

    @GetMapping(MEMBERS)
    Results<MemberView> list(@PathVariable UUID org,
                             @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(org, PageRequest.of(page, size));
    }

    @PatchMapping(MEMBERS + "/{id}")
    MemberView change(@PathVariable UUID org, @PathVariable UUID id, @Valid @RequestBody Change change) {
        return service.update(org, id, change.role() == null ? null : Role.valueOf(change.role()),
            change.status() == null ? null : MembershipStatus.valueOf(change.status()));
    }

    @DeleteMapping(MEMBERS + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID org, @PathVariable UUID id) {
        service.remove(org, id);
    }
}
