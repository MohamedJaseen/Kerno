package com.nexamind.identity.application.port.out;

/** Read claims only from the authenticated request. Never accept a caller-supplied user id. */
public interface IdentityProvider {
    record Identity(String issuer, String subject, String email, boolean emailVerified, String name) {}

    Identity current();
}
