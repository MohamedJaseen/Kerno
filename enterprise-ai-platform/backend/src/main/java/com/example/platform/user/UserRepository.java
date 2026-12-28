package com.example.platform.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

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
