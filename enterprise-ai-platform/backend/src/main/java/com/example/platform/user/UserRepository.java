package com.example.platform.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByIdentityIssuerAndIdentityProviderId(String issuer, String subject);

    Optional<User> findByEmail(String email);

    @Modifying
    @Query(value = """
        INSERT INTO users (identity_issuer, identity_provider_id, email, name)
        VALUES (:issuer, :subject, :email, :name) ON CONFLICT DO NOTHING
        """, nativeQuery = true)
    void provision(String issuer, String subject, String email, String name);
}
