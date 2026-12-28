package com.example.platform.membership;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.platform.api.Results;

@RestController
@RequestMapping("/api/v1")
class MembershipController {
    private static final String ROLES = "ORG_ADMIN|MEMBER";
    private static final String MEMBERS = "/organizations/{org}/members";
    private static final String INVITATIONS = "/organizations/{org}/invitations";

    record Invite(@NotBlank @Email @Size(max = 320) String email, @NotBlank @Pattern(regexp = ROLES) String role) {}

    record Change(@Pattern(regexp = ROLES) String role, @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {
        @AssertTrue
        public boolean isValidChange() {
            return role != null || status != null;
        }
    }

    private final MembershipService service;

    MembershipController(MembershipService service) {
        this.service = service;
    }

    @PostMapping(MEMBERS)
    @ResponseStatus(HttpStatus.CREATED)
    InvitationView invite(@PathVariable UUID org, @Valid @RequestBody Invite invite) {
        return service.invite(org, invite.email(), invite.role());
    }

    @GetMapping(MEMBERS)
    Results<MemberView> list(@PathVariable UUID org,
                             @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(org, PageRequest.of(page, size));
    }

    @PatchMapping(MEMBERS + "/{id}")
    MemberView change(@PathVariable UUID org, @PathVariable UUID id, @Valid @RequestBody Change change) {
        return service.update(org, id, change.role(), change.status());
    }

    @DeleteMapping(MEMBERS + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID org, @PathVariable UUID id) {
        service.remove(org, id);
    }

    @GetMapping(INVITATIONS)
    Results<InvitationView> outstanding(@PathVariable UUID org,
                                       @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.outstanding(org, PageRequest.of(page, size));
    }

    @DeleteMapping(INVITATIONS + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID org, @PathVariable UUID id) {
        service.revoke(org, id);
    }

    @GetMapping("/invitations")
    Results<InvitationView> inbox(@RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.inbox(PageRequest.of(page, size));
    }

    @PostMapping("/invitations/{id}/accept")
    @ResponseStatus(HttpStatus.CREATED)
    MemberView accept(@PathVariable UUID id) {
        return service.accept(id);
    }
}
