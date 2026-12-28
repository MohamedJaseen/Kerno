package com.example.platform.user;

/** Read claims only from the authenticated request. Never accept a caller-supplied user id. */
interface IdentityProvider {
    record Identity(String issuer, String subject, String email, boolean emailVerified, String name) {}

    Identity current();
}
