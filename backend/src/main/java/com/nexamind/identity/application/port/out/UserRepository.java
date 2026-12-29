package com.nexamind.identity.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository {
    Optional<UUID> resolve(String issuer, String subject);
    boolean matchesMailbox(String issuer, String subject, String email);
    boolean existsByIdAndEmail(UUID id, String email);
    void provision(String issuer, String subject, String email, String name);
}
