package com.example.platform.user;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CurrentUser {
    private record Profile(@NotBlank @Email @Size(max = 320) String email,
                           @NotBlank @Size(max = 200) String name) {}

    private final UserRepository users;
    private final Validator validator;

    CurrentUser(UserRepository users, Validator validator) {
        this.users = users;
        this.validator = validator;
    }

    public Optional<UUID> findId() {
        Jwt jwt = principal();
        return users.findByIdentityIssuerAndIdentityProviderId(jwt.getClaimAsString("iss"), jwt.getSubject())
            .map(User::getId);
    }

    public UUID requireId() {
        return findId().orElseThrow(() -> new AccessDeniedException("Account not registered"));
    }

    public String verifiedEmail() {
        Jwt jwt = principal();
        String email = jwt.getClaimAsString("email");
        if (!Boolean.TRUE.equals(jwt.getClaim("email_verified")) ||
                !validator.validateValue(Profile.class, "email", email).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified email required");
        }
        String normalized = email.toLowerCase(Locale.ROOT);
        // A returning identity and its verified mailbox must still name the same account.
        if (!users.matchesMailbox(jwt.getClaimAsString("iss"), jwt.getSubject(), normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account email mismatch");
        }
        return normalized;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID registerInvitee(String verifiedEmail) {
        UUID id = registerIfNeeded();
        // An initial registration in another organization may have won the race.
        if (!users.existsByIdAndEmail(id, verifiedEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account email mismatch");
        }
        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID registerIfNeeded() {
        return findId().orElseGet(() -> {
            Jwt jwt = principal();
            Profile profile = new Profile(jwt.getClaimAsString("email"), jwt.getClaimAsString("name"));
            if (!Boolean.TRUE.equals(jwt.getClaim("email_verified")) || !validator.validate(profile).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified email and name required");
            }
            users.provision(jwt.getClaimAsString("iss"), jwt.getSubject(),
                profile.email().toLowerCase(Locale.ROOT), profile.name().strip());
            // Concurrent registrations may share a subject. Never link identities by email.
            return findId().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Account could not be registered"));
        });
    }

    private Jwt principal() {
        return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}
