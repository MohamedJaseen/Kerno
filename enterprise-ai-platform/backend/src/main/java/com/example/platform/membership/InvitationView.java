package com.example.platform.membership;

import java.time.OffsetDateTime;
import java.util.UUID;

record InvitationView(UUID id, UUID organizationId, String organizationName,
                      String email, String role, OffsetDateTime expiresAt) {}
