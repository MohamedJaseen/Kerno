package com.nexamind.authorization.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record InvitationView(UUID id, UUID organizationId, String organizationName,
                      String email, String role, OffsetDateTime expiresAt) {}
