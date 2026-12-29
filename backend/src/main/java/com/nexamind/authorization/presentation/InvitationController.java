package com.nexamind.authorization.presentation;

import com.nexamind.authorization.application.port.in.Invitations;
import com.nexamind.authorization.domain.InvitationView;
import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.Results;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class InvitationController {
    private static final String INVITATIONS = "/organizations/{org}/invitations";

    record Invite(@NotBlank @Email @Size(max = 320) String email,
                  @NotBlank @Pattern(regexp = "ORG_ADMIN|MEMBER") String role) {}

    private final Invitations service;

    InvitationController(Invitations service) {
        this.service = service;
    }

    @PostMapping("/organizations/{org}/members")
    @ResponseStatus(HttpStatus.CREATED)
    InvitationView invite(@PathVariable UUID org, @Valid @RequestBody Invite invite) {
        return service.invite(org, invite.email(), Role.valueOf(invite.role()));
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
