package com.nexamind.identity.infrastructure;

import com.nexamind.identity.application.port.out.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaUsers extends Repository<User, UUID>, UserRepository {
    default Optional<UUID> resolve(String issuer, String subject) {
        return findByIdentityIssuerAndIdentityProviderId(issuer, subject).map(User::getId);
    }

    Optional<User> findByIdentityIssuerAndIdentityProviderId(String issuer, String subject);

    // Compare in a single snapshot. A new user has neither mapping yet.
    @Query(value = """
        SELECT (SELECT id FROM users WHERE identity_issuer = :issuer AND identity_provider_id = :subject)
            IS NOT DISTINCT FROM (SELECT id FROM users WHERE email = :email)
        """, nativeQuery = true)
    boolean matchesMailbox(String issuer, String subject, String email);

    boolean existsByIdAndEmail(UUID id, String email);

    @Modifying
    @Query(value = """
        INSERT INTO users (identity_issuer, identity_provider_id, email, name)
        VALUES (:issuer, :subject, :email, :name) ON CONFLICT DO NOTHING
        """, nativeQuery = true)
    void provision(String issuer, String subject, String email, String name);
}
