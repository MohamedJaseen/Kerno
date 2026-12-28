package com.example.platform.membership;

import java.util.UUID;

record MemberView(UUID id, UUID userId, String name, String email, String role, MembershipStatus status) {
    boolean activeAdmin() {
        return "ORG_ADMIN".equals(role) && status == MembershipStatus.ACTIVE;
    }
}
