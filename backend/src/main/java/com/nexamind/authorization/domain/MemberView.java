package com.nexamind.authorization.domain;

import java.util.UUID;

public record MemberView(UUID id, UUID userId, String name, String email, Role role, MembershipStatus status) {
    public MembershipState state() {
        return new MembershipState(role, status);
    }
}
