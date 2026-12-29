package com.nexamind.identity.application.port.in;

import java.util.Optional;
import java.util.UUID;

/** Resolve only the authenticated principal. Registration participates in the caller's transaction. */
public interface CurrentUser {
    Optional<UUID> findId();
    UUID requireId();
    String verifiedEmail();
    UUID registerInvitee(String verifiedEmail);
    UUID registerIfNeeded();
}
