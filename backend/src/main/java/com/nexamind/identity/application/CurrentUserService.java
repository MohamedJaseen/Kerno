package com.nexamind.identity.application;

import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.identity.application.port.out.IdentityProvider;
import com.nexamind.identity.application.port.out.UserRepository;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.PermissionDenied;
import com.nexamind.shared.ResourceUnavailable;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class CurrentUserService implements CurrentUser {
    private record Profile(@NotBlank @Email @Size(max = 320) String email,
                           @NotBlank @Size(max = 200) String name) {}

    private final UserRepository users;
    private final Validator validator;
    private final IdentityProvider identities;

    CurrentUserService(UserRepository users, Validator validator, IdentityProvider identities) {
        this.users = users;
        this.validator = validator;
        this.identities = identities;
    }

    @Override
    public Optional<UUID> findId() {
        var identity = identities.current();
        return users.resolve(identity.issuer(), identity.subject());
    }

    @Override
    public UUID requireId() {
        return findId().orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public String verifiedEmail() {
        var identity = identities.current();
        String email = identity.email();
        if (!identity.emailVerified() || !validator.validateValue(Profile.class, "email", email).isEmpty()) {
            throw new PermissionDenied("Verified email required");
        }
        String normalized = email.toLowerCase(Locale.ROOT);
        // A returning identity and its verified mailbox must still name the same account.
        if (!users.matchesMailbox(identity.issuer(), identity.subject(), normalized)) {
            throw new PermissionDenied("Account email mismatch");
        }
        return normalized;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public UUID registerInvitee(String verifiedEmail) {
        UUID id = registerIfNeeded();
        // An initial registration in another organization may have won the race.
        if (!users.existsByIdAndEmail(id, verifiedEmail)) {
            throw new PermissionDenied("Account email mismatch");
        }
        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public UUID registerIfNeeded() {
        return findId().orElseGet(() -> {
            var identity = identities.current();
            Profile profile = new Profile(identity.email(), identity.name());
            if (!identity.emailVerified() || !validator.validate(profile).isEmpty()) {
                throw new PermissionDenied("Verified email and name required");
            }
            users.provision(identity.issuer(), identity.subject(),
                profile.email().toLowerCase(Locale.ROOT), profile.name().strip());
            // Concurrent registrations may share a subject. Never link identities by email.
            return findId().orElseThrow(() -> new Conflict("Account could not be registered"));
        });
    }
}
